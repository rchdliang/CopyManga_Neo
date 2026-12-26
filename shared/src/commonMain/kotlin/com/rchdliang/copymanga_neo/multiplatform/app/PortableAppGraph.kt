package com.rchdliang.copymanga_neo.multiplatform.app

import com.rchdliang.copymanga_neo.util.bestEffort

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.disk.DiskCache
import com.rchdliang.copymanga_neo.data.local.portable.*
import com.rchdliang.copymanga_neo.data.remote.portable.*
import com.rchdliang.copymanga_neo.data.repository.portable.*
import com.rchdliang.copymanga_neo.data.novel.portable.*
import com.rchdliang.copymanga_neo.data.novel.portable.cache.VerifiedPortableNovelCache
import com.rchdliang.copymanga_neo.data.download.portable.*
import com.rchdliang.copymanga_neo.data.export.portable.*
import com.rchdliang.copymanga_neo.data.image.portable.*
import com.rchdliang.copymanga_neo.data.storage.CacheStorage
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.repository.AppSettingsRepository
import com.rchdliang.copymanga_neo.domain.repository.StorageRepository
import com.rchdliang.copymanga_neo.domain.repository.enabledConverters
import com.rchdliang.copymanga_neo.domain.text.TraditionalChineseConverter
import io.ktor.client.HttpClient
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex

/** Only platform capabilities vary. Repositories, state, download/export ownership and restoration do not. */
data class AppDownloadServices(
    val runtime: DownloadRuntime,
    val networkPolicy: DownloadNetworkPolicy,
    val clientProvider: DownloadClientProvider,
    val close: () -> Unit = {}
)
data class PortableAppServices(
    val dataDirectory: String,
    val documents: DocumentStorage = AppDocumentStorage(dataDirectory),
    val cache: CacheStorage,
    val secureCredentials: SecureCredentialStorage,
    val deviceName: String,
    val deviceModel: String,
    val createHttpClient: (NetworkSettings, Int) -> HttpClient,
    val proxyPolicy: PortableProxyPolicy,
    val downloadServices: (CoroutineScope, AppSettingsRepository, () -> HttpClient, () -> List<String>, () -> NetworkSettings) -> AppDownloadServices,
    val comicExportIo: ComicExportIo,
    val readerImageIo: ReaderImageIo,
    val imageContext: PlatformContext,
    val imageDiskCache: DiskCache? = null,
    val directories: com.rchdliang.copymanga_neo.domain.repository.StorageDirectories? = null,
    val tapString: String = "",
    val startupWarnings: List<String> = emptyList(),
    val debugBuild: Boolean = false,
    val beforeExport: suspend () -> Unit = {},
    val webApiUserAgent: String = CopyMangaNetworkConfig.WEB_API_USER_AGENT,
    val startupTrace: StartupTrace = StartupTrace.None,
    val onAppSettingsReady: (AppSettings) -> Unit = {}
)

/** Thread-safe closeable resource pool. */
private class AppResourcePool<K, V : Any>(private val dispose: (V) -> Unit) {
    private val values = MutableStateFlow<Map<K, V>?>(emptyMap())
    fun get(key: K, create: () -> V): V {
        var candidate: V? = null
        while (true) {
            val snapshot = values.value ?: run { candidate?.let(dispose); error("Application is closed") }
            snapshot[key]?.let { existing -> candidate?.let(dispose); return existing }
            val next = candidate ?: create().also { candidate = it }
            if (values.compareAndSet(snapshot, snapshot + (key to next))) return next
        }
    }
    fun retire(predicate: (K) -> Boolean) {
        while (true) {
            val snapshot = values.value ?: return
            val removed = snapshot.filterKeys(predicate)
            if (removed.isEmpty()) return
            if (values.compareAndSet(snapshot, snapshot - removed.keys)) {
                removed.values.forEach(dispose); return
            }
        }
    }
    fun forEach(action: (V) -> Unit) { values.value?.values?.forEach(action) }
    fun close() { values.getAndUpdate { null }?.values?.forEach(dispose) }
}

class PortableAppGraph private constructor(
    val repositories: AppRepositories,
    val downloadManager: DownloadManager,
    val metadataConverters: Flow<TraditionalChineseConverter?>,
    val imageLoader: (Int) -> ImageLoader,
    val warnings: StateFlow<List<String>>,
    private val closeResources: () -> Unit,
    private val shutdownResources: suspend () -> Unit
) : AutoCloseable {
    val startupWarnings: List<String> get() = warnings.value
    override fun close() = closeResources()
    /** Await transfer cancellation and export rollback before closing their IO dependencies. */
    suspend fun shutdown() = shutdownResources()
    companion object {
        /** The caller owns its UI scope; this graph owns and cancels its child work on close. */
        suspend fun create(services: PortableAppServices, parentScope: CoroutineScope): PortableAppGraph {
            val probe = services.startupTrace
            val started = kotlin.time.TimeSource.Monotonic.markNow()
            fun trace(phase: String) {
                if (services.debugBuild) com.rchdliang.copymanga_neo.multiplatform.ui.components.UiLog.d(
                    "Startup", "$phase=${started.elapsedNow().inWholeMilliseconds}ms")
            }
            val lifetime = SupervisorJob(parentScope.coroutineContext[Job])
            val appScope = CoroutineScope(parentScope.coroutineContext + Dispatchers.Default + lifetime)
            val cleanup = mutableListOf<() -> Unit>()
            var completed = false
            fun closeAll() {
                lifetime.cancel()
                cleanup.asReversed().forEach { bestEffort { it() } }
                cleanup.clear()
            }
            try {
                val documents = services.documents; val cache = services.cache
                val warnings = MutableStateFlow(services.startupWarnings)
                fun warn(message: String) { warnings.update { (it + message).distinct() } }
                // 必须先恢复个人数据，再创建任何持久化状态和后台消费者。
                val userData = PortableUserDataBackup(documents)
                val novelCache = VerifiedPortableNovelCache(cache)
                val access = LocalDownloadAccess()
                val scopedRestore = ScopedRestore(documents, cache, BackupPersonalData(documents, userData),
                    BackupDownloadData(documents, cache, novelCache, access), services.secureCredentials, userData)
                probe.measure("data_recovery") { withContext(Dispatchers.Default) {
                    try {
                        cleanExpiredDocumentTemps(services.dataDirectory)
                    } catch (error: okio.IOException) {
                        warn("过期文档临时文件未能清理，将在下次启动重试")
                    }
                    userData.recover()?.let(::warn)
                    scopedRestore.recover()?.let(::warn)
                } }
                services.imageDiskCache?.let { cleanup += { it.shutdown() } }
                val appSettings = PortableAppSettings(documents)
                // 只读一次应用设置，并尽早交给宿主；加载页不必等所有仓库就绪才能使用正确主题。
                probe.measure("app_settings") { appSettings.initialize().getOrThrow() }
                val initialSettings = appSettings.settings.first()
                val latestSettings = MutableStateFlow(initialSettings)
                services.onAppSettingsReady(initialSettings)
                val readerPreferences = PortableReaderPreferences(documents)
                val readerTools = PortableReaderTools(documents)
                val syncEvents = MutableSharedFlow<WebDavSyncTrigger>(extraBufferCapacity = 2, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
                val localReading = PortableLocalReading(
                    documents, appScope, initializeImmediately = false,
                    onSyncBoundary = { syncEvents.tryEmit(WebDavSyncTrigger.IMMEDIATE) },
                    onChapterSwitch = { syncEvents.tryEmit(WebDavSyncTrigger.CHAPTER_SWITCH) }
                )
                val novelPreferences = PortableNovelPreferences(documents)
                val annotations = PortableNovelAnnotations(documents) { syncEvents.tryEmit(WebDavSyncTrigger.IMMEDIATE) }
                val blacklist = PortableThemeBlacklist(documents) { syncEvents.tryEmit(WebDavSyncTrigger.IMMEDIATE) }
                val logs = PortableNetworkLog(documents, appScope, services.dataDirectory)
                val reads: List<suspend () -> Unit> = listOf(
                    { probe.measure("blacklist") { blacklist.initialize().getOrThrow() } },
                    { probe.measure("reading_library") { localReading.awaitReady().onFailure { warn("本地阅读数据无法读取，原文件已保留，请在本地书库重试：${it.message.orEmpty()}") } } }
                )
                coroutineScope {
                    val slots = kotlinx.coroutines.sync.Semaphore(4)
                    reads.map { read -> async(Dispatchers.Default) { slots.acquire(); try { read() } finally { slots.release() } } }.awaitAll()
                }
                val identity = withContext(Dispatchers.Default) {
                    probe.measure("device_identity") { PersistedOfficialIdentity.create(documents, services.deviceName, services.deviceModel, services.tapString) }
                }
                val state = PortableNetworkState(); val risk = PortableRiskControlGate()
                val cleanClients = AppResourcePool<Triple<Long, NetworkSettings, Int>, HttpClient> { it.close() }
                cleanup += cleanClients::close
                fun engine(settings: NetworkSettings? = null, timeout: Int = 30): HttpClient {
                    val snapshot = state.snapshot
                    val selected = settings ?: snapshot.settings
                    return cleanClients.get(Triple(snapshot.generation, selected, timeout)) { services.createHttpClient(selected, timeout) }
                }
                val client = CopyMangaClient(engine(), state, risk, identity, services.proxyPolicy, diagnostics = logs::record,
                    engineProvider = { services.createHttpClient(it, 30) }, webApiUserAgent = services.webApiUserAgent)
                cleanup += client::close
                lateinit var network: PortableNetworkSettings
                val users = PortableUserRepository(client, services.secureCredentials,
                    persistImportedConfiguration = { settings, generation -> network.persistImportedConfiguration(settings, generation) })
                network = PortableNetworkSettings(documents, state, identity, KtorNetworkDiagnostics({ engine(it) }, risk, logs::record) { identity.tapString.isNotEmpty() }, risk,
                    clearAppSession = { generation, commit -> users.clearModeSecureSession(RequestMode.OFFICIAL_APP, generation, commit) })
                withContext(Dispatchers.Default) {
                    probe.measure("network_settings") { network.initialize().getOrThrow() }
                    probe.measure("secure_sessions") { users.restoreSecureSessions() }
                }
                val session = PortableReadingSession(state)
                val downloadServices = services.downloadServices(appScope, appSettings, { engine() },
                    { state.snapshot.settings.apiHosts().map { "https://$it/" } }, { state.snapshot.settings })
                cleanup += downloadServices.close
                suspend fun requireDownloadNetwork(): DownloadNetworkState {
                    downloadServices.networkPolicy.ready.await()
                    return downloadServices.networkPolicy.state.value.also { policy ->
                        check(policy.allowed) { policy.unavailableReason ?: "当前网络不允许下载" }
                    }
                }
                val boundClients = AppResourcePool<Pair<Long, HttpClient>, CopyMangaClient> { it.close() }
                cleanup += boundClients::close
                suspend fun boundClient(): CopyMangaClient {
                    val generation = state.snapshot.generation
                    val selected = downloadServices.clientProvider.client(requireDownloadNetwork())
                    state.requireCurrent(generation)
                    return boundClients.get(generation to selected) { client.withEngineClient(selected, services.proxyPolicy, generation) }
                }
                val themes = PersistentThemeCatalogs(documents)
                withContext(Dispatchers.Default) {
                    probe.measure("theme_catalogs") { themes.initialize().onFailure { warn("题材缓存无法读取，将暂用内存资料：${it.message}") } }
                }
                val metadata = PortableComicMetadataRepository(client, PortableComicCardCache(documents), themes, appScope, blacklist = blacklist)
                val manga = PortableMangaRepository(client, themeCache = themes, downloadClient = { boundClient() }, metadata = metadata)
                val discovery = PortableComicDiscoveryRepository(client, themeCatalog = themes)
                val debugStore = com.rchdliang.copymanga_neo.domain.reading.NovelImagePositionDebugStore()
                val novels = PortableNovelRepository(client, novelCache,
                    requireDownloadNetwork = { requireDownloadNetwork() }, downloadClient = { boundClient() },
                    imagePositionDebug = debugStore, imagePositionDebugEnabled = { services.debugBuild }, themeCatalog = themes,
                    onDetail = metadata::rememberNovel, inspectImage = services.readerImageIo::inspect)
                val novelShelf = PortableNovelShelfRepository(client)
                val progress = PortableReadingProgress(documents, state, manga, appScope)
                val shelfReading = PortableShelfReading(documents, session, localReading, appScope, progress) { key ->
                    loadShelfReadingCatalog(key, manga, novels)
                }
                val cloudReading = PortableCloudReadingSync(state, manga, progress, localReading, shelfReading, appScope)
                val backupMutex = Mutex()
                val webDav = PortableWebDavSync(documents, services.secureCredentials.webDav,
                    WebDavDocuments(listOf(localReading.webDav, annotations.webDav, progress.webDav, shelfReading.webDav, blacklist.webDav)),
                    WebDavTransport(logs::record) { engine() }, scopedRestore::blocksSync, backupMutex, syncEvents)
                val records = DownloadRecords(documents, cache)
                val comments = PortableCommentRepository(client, DownloadedCommentStore(records)) { latestSettings.value.commentsEnabled }
                val manager = DownloadManager(manga, records, cache, KtorDownloadImageTransport(downloadServices.clientProvider, networkState = state),
                    downloadServices.runtime, DownloadQueueStore(documents), downloadServices.networkPolicy, network, comments, access, novels, session, appScope, deferRestoration = true, commentsEnabled = { latestSettings.value.commentsEnabled }, sourceGeneration = { state.snapshot.generation })
                val downloads = PortableDownloadRepository(records, manager, access, risk)
                val dictionary = portableChineseDictionary(documents, client)
                val metadataConverters = dictionary.enabledConverters(appSettings)
                val export = PortableComicExportRepository(downloads, services.comicExportIo, documents, access, appScope,
                    beforeStart = services.beforeExport, metadataConverter = { metadataConverters.first() })
                // 首帧之后预热；通知/下载命令可以直接 await，不依赖界面或帧时钟。
                val background = appScope.launch(start = CoroutineStart.LAZY) {
                    probe.mark("background_start")
                    cloudReading.start()
                    supervisorScope {
                        // 非首屏数据在主页绘制后预热。首次使用仍会自行 ensureLoaded，不能依赖这次预热。
                        val slots = kotlinx.coroutines.sync.Semaphore(2)
                        val optionalReads: List<Triple<String, String, suspend () -> Result<Unit>>> = listOf(
                            Triple("reader_preferences", "漫画阅读设置", { readerPreferences.initialize() }),
                            Triple("reader_tools", "阅读工具设置", { readerTools.initialize() }),
                            Triple("novel_preferences", "小说阅读设置", { novelPreferences.initialize() }),
                            Triple("annotations", "小说标注", { annotations.initialize() }),
                            Triple("network_log", "网络诊断日志", { logs.initialize() })
                        )
                        optionalReads.forEach { (phase, label, read) -> launch {
                            slots.acquire()
                            try {
                                probe.measure(phase) { read() }.onFailure {
                                    warn("${label}无法读取，原数据已保留，请在对应功能重试")
                                }
                            } finally { slots.release() }
                        } }
                        launch {
                            try { manager.awaitRestoration() }
                            catch (cancel: CancellationException) { throw cancel }
                            catch (error: Exception) { warn(error.message ?: "下载队列无法恢复，原记录已保留") }
                        }
                        launch { export.awaitRestoration().onFailure { warn(it.message ?: "导出任务无法读取，原数据已保留") } }
                    }
                    probe.mark("background_ready")
                }
                // 系统通知可在首帧前提交下载命令，首次参数不能依赖异步 collect 的调度顺序。
                manager.setImageConcurrency(initialSettings.comicImageConcurrency)
                manager.setBandwidthLimit(initialSettings.comicDownloadLimitKiB)
                appScope.launch {
                    appSettings.settings.collect {
                        latestSettings.value = it
                        manager.setImageConcurrency(it.comicImageConcurrency)
                        manager.setBandwidthLimit(it.comicDownloadLimitKiB)
                    }
                }
                val loaders = AppResourcePool<Int, ImageLoader> { it.shutdown() }
                cleanup += loaders::close
                // UI remembers loader instances. Keep them stable across login/settings generations;
                // the fetcher reads the current client state per request. Timeout keys are bounded.
                fun imageLoader(timeout: Int): ImageLoader {
                    val seconds = timeout.coerceIn(5, 60)
                    return loaders.get(seconds) {
                        ImageLoader.Builder(services.imageContext).diskCache(services.imageDiskCache)
                            .components {
                                add(copyMangaImageFetcherFactory(client) { seconds })
                            }.build()
                    }
                }
                appScope.launch {
                    state.snapshots.map { it.generation }.distinctUntilChanged().collectLatest { generation ->
                        state.awaitRetiredRequests(generation)
                        manager.awaitActiveImageRequests()
                        currentCoroutineContext().ensureActive()
                        boundClients.retire { it.first < generation }
                        cleanClients.retire { it.first < generation }
                    }
                }
                val imageActions = PortableReaderImageRepository(KtorReaderImageTransport(client), services.readerImageIo)
                val novelIllustrations = PortableNovelIllustrationExportRepository(imageActions, services.readerImageIo,
                    services.comicExportIo, cache, documents, metadataConverter = { metadataConverters.first() }) { state.snapshot.generation }
                val homeCache = com.rchdliang.copymanga_neo.data.local.portable.HomePageCache(cache, state)
                val storageBase = PortableStorageRepository(cache, novelCache)
                suspend fun storageAction(block: suspend () -> Unit): Result<Unit> = try {
                    block(); Result.success(Unit)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) { Result.failure(failure) }
                val storage = object : StorageRepository by storageBase {
                    override val directories = services.directories
                    override suspend fun getUsage(): Result<StorageUsage> = storageBase.getUsage().map { usage ->
                        usage.copy(imageCacheBytes = services.imageDiskCache?.size ?: usage.imageCacheBytes)
                    }
                    override suspend fun clearImageCache(): Result<Unit> = storageAction {
                        loaders.forEach { it.memoryCache?.clear() }
                        services.imageDiskCache?.clear() ?: storageBase.clearImageCache().getOrThrow()
                        homeCache.clear()
                    }
                    override suspend fun clearNovelCache(): Result<Unit> = novels.clearCache()
                }
                val repositories = AppRepositories(manga, discovery, novels, novelShelf, users, session, downloads, comments,
                    PortableShareLinkRepository(client, network::persistShareHosts), localReading, progress, appSettings, readerPreferences, readerTools,
                    novelPreferences, annotations, blacklist, network, risk, storage,
                    PortableSettingsBackup(appSettings, readerPreferences, localReading, readerTools, userData, backupMutex,
                         PortableScopedBackup(scopedRestore, users, { localReading.flush().getOrThrow() }, backupMutex)), logs, imageActions, export, debugStore,
                    startBackground = { if (background.start()) trace("shell_frame") }, comicMetadata = metadata,
                    novelIllustrations = novelIllustrations, chineseDictionary = dictionary, startupTrace = probe,
                    shelfReading = shelfReading, webDav = webDav, homeCache = homeCache,
                    retryCloudReadingSync = { cloudReading.retry("app_resume") },
                    appInfo = object : com.rchdliang.copymanga_neo.domain.repository.AppInfoRepository {
                        override suspend fun latestRelease() = try { Result.success(GitHubMetadata(client).latestApp()) }
                        catch (cancel: CancellationException) { throw cancel }
                        catch (error: Exception) { Result.failure(error) }
                    })
                trace("core_ready")
                probe.mark("core_ready")
                completed = true
                return PortableAppGraph(repositories, manager, metadataConverters, ::imageLoader, warnings, ::closeAll, { drainGraphLifetime(lifetime, ::closeAll) })
            } finally { if (!completed) drainGraphLifetime(lifetime, ::closeAll) }
        }
    }
}
