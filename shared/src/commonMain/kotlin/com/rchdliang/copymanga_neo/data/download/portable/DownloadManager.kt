package com.rchdliang.copymanga_neo.data.download.portable

import com.rchdliang.copymanga_neo.data.remote.portable.ShortThrottleObserver
import com.rchdliang.copymanga_neo.domain.model.BookDownloadTask
import com.rchdliang.copymanga_neo.domain.model.ChapterContent
import com.rchdliang.copymanga_neo.domain.model.ChapterDownloadItem
import com.rchdliang.copymanga_neo.domain.model.ChapterDownloadStatus
import com.rchdliang.copymanga_neo.domain.model.ChapterInfo
import com.rchdliang.copymanga_neo.domain.model.ComicDownloadTask
import com.rchdliang.copymanga_neo.domain.model.DownloadKind
import com.rchdliang.copymanga_neo.domain.model.DownloadProgressInfo
import com.rchdliang.copymanga_neo.domain.model.DownloadTaskStatus
import com.rchdliang.copymanga_neo.domain.model.NovelCacheProgress
import com.rchdliang.copymanga_neo.domain.model.NovelCacheStage
import com.rchdliang.copymanga_neo.domain.model.NovelDownloadTask
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import com.rchdliang.copymanga_neo.domain.model.comicDownloadKey
import com.rchdliang.copymanga_neo.domain.model.matches
import com.rchdliang.copymanga_neo.domain.model.mergeRequest
import com.rchdliang.copymanga_neo.domain.model.novelDownloadKey
import com.rchdliang.copymanga_neo.domain.repository.CommentRepository
import com.rchdliang.copymanga_neo.domain.repository.MangaRepository
import com.rchdliang.copymanga_neo.domain.repository.NovelRepository
import com.rchdliang.copymanga_neo.domain.repository.ReadingSessionRepository
import com.rchdliang.copymanga_neo.data.storage.CacheStorage
import com.rchdliang.copymanga_neo.domain.repository.NetworkSettingsRepository
import com.rchdliang.copymanga_neo.domain.platform.PlatformIOException as IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.Channel.Factory.UNLIMITED
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.rchdliang.copymanga_neo.domain.repository.RiskControlException as SiteRiskControlException

class RiskControlException(message: String) : IOException(message)
private class DownloadNetworkUnavailableException : IOException("等待网络连接")

class DownloadManager(
    private val mangaRepository: MangaRepository,
    private val records: DownloadRecords,
    private val storage: CacheStorage,
    private val imageTransport: DownloadImageTransport,
    private val runtime: DownloadRuntime,
    private val queueStore: DownloadQueueStore,
    private val networkPolicy: DownloadNetworkPolicy,
    networkSettings: NetworkSettingsRepository,
    private val commentsRepository: CommentRepository,
    private val localAccess: LocalDownloadAccess,
    private val novels: NovelRepository,
    private val sessions: ReadingSessionRepository,
    parentScope: CoroutineScope,
    deferRestoration: Boolean = false,
    private val commentsEnabled: () -> Boolean = { true },
    private val sourceGeneration: () -> Long = { 0L }
) {
    companion object {
        private const val TAG = "DownloadManager"
    }

    private val scope =
        CoroutineScope(parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]) + CoroutineExceptionHandler { _, error ->
            DownloadLog.e(TAG, "下载任务处理失败", error)
        })
    private val queue = Channel<BookDownloadTask>(UNLIMITED)
    private val imageConcurrency = MutableStateFlow(3)
    private val bandwidth = DownloadBandwidthLimiter()
    fun setBandwidthLimit(limitKiB: Int) { bandwidth.limitKiB = limitKiB }

    private val _downloadProgress = MutableStateFlow<Map<String, DownloadProgressInfo>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, DownloadProgressInfo>> =
        _downloadProgress.asStateFlow()

    private val _activeTask = MutableStateFlow<BookDownloadTask?>(null)
    val activeTask: StateFlow<BookDownloadTask?> = _activeTask.asStateFlow()

    private val mutableTasks = MutableStateFlow<List<BookDownloadTask>>(emptyList())
    val tasks: StateFlow<List<BookDownloadTask>> = mutableTasks.asStateFlow()

    // Copy-on-write 快照：所有写操作经 stateMutex 串行化；读操作读取 StateFlow 的原子快照，得到的可能稍旧但安全。
    private val taskSnapshot = MutableStateFlow<Map<String, BookDownloadTask>>(emptyMap())
    private var currentTasks: Map<String, BookDownloadTask>
        get() = taskSnapshot.value
        set(value) {
            taskSnapshot.value = value; mutableTasks.value = value.values.toList()
        }

    private val pausedSnapshot = MutableStateFlow<Set<String>>(emptySet())
    private var pausedTasks: Set<String>
        get() = pausedSnapshot.value
        set(value) { pausedSnapshot.value = value }

    /** 网络等待不等同于手动暂停，连接恢复时只继续此集合中的任务。 */
    private val waitingSnapshot = MutableStateFlow<Set<String>>(emptySet())
    private var networkWaiting: Set<String>
        get() = waitingSnapshot.value
        set(value) { waitingSnapshot.value = value }

    /** 对 currentTasks / pausedTasks 写操作的串行化锁。读不持锁，见上注释。 */
    private val stateMutex = Mutex()
    private val queueChanges = Mutex()
    private val pauseRevisions = mutableMapOf<String, Long>()
    private val cacheRemovals = mutableSetOf<String>()

    /** 当前作品任务与漫画章节的完成信号，用于让取消/删除操作等待后台 I/O 真正退出。 */
    private val activeTaskCompletions = mutableMapOf<String, CompletableDeferred<Unit>>()
    private val activeChapterCompletions = mutableMapOf<String, CompletableDeferred<Unit>>()

    /** 当前图片请求；取消漫画或章节时会主动终止对应的 HTTP 协程请求。 */
    private val activeCalls = JobRegistry()
    private val activeRequests = JobRegistry()

    // Cancellation may remove the task-key registry before HTTP finally blocks finish.
    // Keep a separate lifetime registry until each request has actually completed.
    private val activeNetworkJobs = MutableStateFlow<Set<Job>>(emptySet())
    private fun trackNetworkRequest(job: Job) {
        activeNetworkJobs.update { it + job }
        job.invokeOnCompletion { activeNetworkJobs.update { it - job } }
    }

    /** Call after switching the provider generation, before closing retired HTTP engines. */
    suspend fun awaitActiveImageRequests() {
        activeNetworkJobs.value.toList().joinAll()
    }

    private val restorationGate = CompletableDeferred<Unit>().also { if (!deferRestoration) it.complete(Unit) }
    private val restoration = scope.async { restorationGate.await(); restoreQueue() }

    init {
        scope.launch {
            networkSettings.settings.map {
                it.copy(
                    themeFetchConcurrency = com.rchdliang.copymanga_neo.domain.model.ThemeLoadingPolicy.DEFAULT_CONCURRENCY,
                    themeFetchIntervalMillis = com.rchdliang.copymanga_neo.domain.model.ThemeLoadingPolicy.DEFAULT_INTERVAL_MILLIS
                )
            }.distinctUntilChanged().drop(1).collect { pauseNovelTasks("连接设置已变化，请确认后继续") }
        }
        sessions.let { sessionRepository ->
            scope.launch {
                sessionRepository.awaitReady()
                var previous = sessionRepository.getReadingSessionSync()
                sessionRepository.sessionChanges.collect {
                    val next = sessionRepository.getReadingSessionSync()
                    if (next != previous) pauseNovelTasks("账号或请求模式已变化，请确认后继续")
                    previous = next
                }
            }
        }
    }

    private fun novelSessionAllowed(task: NovelDownloadTask): Boolean =
        task.matches(sessions.getReadingSessionSync())

    private suspend fun pauseNovelTasks(reason: String) {
        if (!restoredForBackgroundWork()) return
        currentTasks.values.filterIsInstance<NovelDownloadTask>().forEach { task ->
            pauseDownload(task.taskKey).join()
            stateMutex.withLock {
                updateProgress(
                    task.taskKey,
                    status = DownloadTaskStatus.PAUSED,
                    statusText = reason
                )
            }
        }
    }

    init {
        scope.launch { if (restoredForBackgroundWork()) processQueue() }
        networkPolicy.let { policy ->
            scope.launch {
                if (!restoredForBackgroundWork()) return@launch
                policy.ready.await()
                var previous = policy.state.value
                policy.state.collect { next ->
                    // 切换 Wi-Fi 绑定或限制开关时，先撤销旧传输，再按新策略恢复。
                    if (next.bindingId != previous.bindingId || next.wifiOnly != previous.wifiOnly) {
                        applyNetworkPolicy(false)
                    }
                    previous = next
                    applyNetworkPolicy(next.allowed)
                }
            }
        }
    }

    /** 恢复为暂停状态，由用户点击继续；已完成章节只认完整的本地文件。 */
    suspend fun awaitRestoration() {
        restorationGate.complete(Unit)
        try { restoration.await() }
        catch (cancel: CancellationException) { throw cancel }
        catch (error: Exception) {
            throw IOException("下载队列无法恢复，原记录已保留，下载操作已停用；修复存储后请重新启动", error)
        }
    }

    /** Failed durable state must block queue work without crashing unrelated app coroutines. */
    private suspend fun restoredForBackgroundWork(): Boolean = try {
        restorationGate.await()
        awaitRestoration()
        true
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        DownloadLog.e(TAG, "下载队列无法恢复，原记录已保留，停止队列操作", error)
        false
    }

    private suspend fun restoreQueue() {
        records.awaitReady()
        val saved = queueStore.load()
        try {
            queueStore.cleanPreviousPartialPages(saved) { cleanPreviousPartialPages(saved) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            DownloadLog.w(TAG, "旧下载残留清理未完成，将在下次启动时重试", error)
        }
        stateMutex.withLock {
            saved.forEach { task ->
                val complete = when (task) {
                    is ComicDownloadTask -> task.items.mapNotNull { item ->
                        records.getChapter(item.id)?.takeIf {
                            it.comicPathWord == task.pathWord && records.hasCompleteFiles(it)
                        }?.uuid
                    }.toSet()

                    is NovelDownloadTask -> novels.completedDownloadVolumes(task.pathWord, task.items.map { it.id })
                }
                val restored = task.withItems(task.items.map {
                    val done =
                        it.id in complete && (it !is ChapterDownloadItem || !it.includeComments || !commentsEnabled() ||
                                commentsRepository.getDownloadedChapterComments(it.id)
                                .getOrNull()?.complete == true)
                    it.withState(
                        status = if (done) ChapterDownloadStatus.DOWNLOADED else ChapterDownloadStatus.WAITING,
                        progress = if (done) 1f else 0f, errorMessage = null
                    )
                })
                if (restored.items.all { it.status == ChapterDownloadStatus.DOWNLOADED }) {
                    queueStore.remove(restored.taskKey)
                } else {
                    currentTasks = currentTasks + (restored.taskKey to restored)
                    pausedTasks = pausedTasks + restored.taskKey
                    updateProgressForTask(restored)
                    updateProgress(
                        restored.taskKey, status = DownloadTaskStatus.PAUSED,
                        statusText = "队列已恢复，点击继续下载", speedBytesPerSecond = 0L
                    )
                }
            }
        }
    }

    private suspend fun cleanPreviousPartialPages(saved: List<BookDownloadTask>) {
        val knownBooks = records.getAllComics().first().mapTo(mutableSetOf()) { downloadComicPrefix(it.pathWord).trimEnd('/') }
        if (knownBooks.isEmpty()) return
        val retainedDirectories = records.getAllChapters().first().flatMapTo(mutableSetOf()) { chapter ->
            chapter.imagePaths.map { it.substringBeforeLast('/') } +
                downloadChapterPrefix(chapter.comicPathWord, chapter.uuid).trimEnd('/')
        }
        saved.filterIsInstance<ComicDownloadTask>().forEach { task ->
            task.items.forEach { retainedDirectories += downloadChapterPrefix(task.pathWord, it.id).trimEnd('/') }
        }
        val files = storage.list("downloads").toHashSet()
        for (receipt in files) {
            if (!receipt.endsWith(".complete") || !comicDownloadAssetPattern.matches(receipt)) continue
            val page = receipt.removeSuffix(".complete")
            val directory = page.substringBeforeLast('/')
            if (directory in retainedDirectories || directory.substringBeforeLast('/') !in knownBooks) continue
            if (page !in files || (storage.sizeOrNull(receipt) ?: 0L) !in 1L..256L) continue
            val bytes = storage.read(receipt, 256) ?: continue
            val size = storage.sizeOrNull(page) ?: continue
            if (receiptMatchesSize(bytes, size)) {
                storage.remove(page)
                storage.remove(receipt)
            }
        }
    }

    /** 入队与修改章节时先落盘；保存失败时暂停，避免产生无法恢复的任务。 */
    private suspend fun persistTask(task: BookDownloadTask): Boolean = try {
        queueStore.save(task)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        DownloadLog.e(TAG, "保存下载队列失败", e)
        pausedTasks = pausedTasks + task.taskKey
        activeCalls[task.taskKey]?.cancel()
        activeRequests[task.taskKey]?.cancel()
        updateProgress(
            task.taskKey,
            status = DownloadTaskStatus.PAUSED,
            statusText = "队列保存失败，请重试",
            errorMessage = "无法保存下载队列",
            speedBytesPerSecond = 0L
        )
        false
    }

    private fun networkAllowed() = networkPolicy.state.value.allowed

    private fun waitingForNetwork() = networkPolicy.state.value.unavailableReason
        ?: if (networkPolicy.state.value.wifiOnly)
            "等待 Wi-Fi 连接，连接后自动继续" else "等待网络连接，连接后自动继续"


    private suspend fun applyNetworkPolicy(allowed: Boolean) {
        if (!allowed) {
            val calls = stateMutex.withLock {
                currentTasks.values.filter { task ->
                    task.taskKey !in pausedTasks && task.items.any {
                        it.status == ChapterDownloadStatus.WAITING || it.status == ChapterDownloadStatus.DOWNLOADING
                    }
                }.forEach { task ->
                    networkWaiting = networkWaiting + task.taskKey
                    updateProgress(
                        task.taskKey, status = DownloadTaskStatus.WAITING_FOR_WIFI,
                        statusText = waitingForNetwork(), speedBytesPerSecond = 0L
                    )
                }
                activeCalls.filterKeys { it in networkWaiting }.values.toList()
            }
            calls.forEach { it.cancel() }
            activeRequests.filterKeys { it in networkWaiting }.values.forEach { it.cancel() }
        } else {
            networkWaiting.toList().forEach { pathWord ->
                scope.launch {
                    val stopping = stateMutex.withLock { activeTaskCompletions[pathWord] }
                    stopping?.await()
                    stateMutex.withLock {
                        val task = currentTasks[pathWord] ?: return@withLock
                        if (!networkAllowed() || pathWord !in networkWaiting || pathWord in pausedTasks) return@withLock
                        networkWaiting = networkWaiting - pathWord
                        val ready = task.withItems(task.items.map {
                            if (it.status == ChapterDownloadStatus.DOWNLOADING) it.withState(
                                status = ChapterDownloadStatus.WAITING,
                                progress = 0f
                            )
                            else it
                        })
                        currentTasks = currentTasks + (pathWord to ready)
                        updateProgressForTask(ready)
                        queue.trySend(ready)
                    }
                }
            }
        }
    }

    fun setImageConcurrency(count: Int) {
        imageConcurrency.value = count.coerceIn(1, 10)
    }

    fun enqueue(task: BookDownloadTask) {
        scope.launch {
            if (!restoredForBackgroundWork()) return@launch
            networkPolicy.ready.await()
            queueChanges.withLock { enqueueRestored(task) }
        }
    }

    private suspend fun enqueueRestored(task: BookDownloadTask) {
        val stoppingDownloads = stateMutex.withLock {
            val existing = currentTasks[task.taskKey]
            if (existing == null) {
                listOfNotNull(activeTaskCompletions[task.taskKey])
            } else {
                val existingUuids = existing.items.map { it.id }.toSet()
                task.items.filter { it.id !in existingUuids }
                    .mapNotNull { activeChapterCompletions[it.id] }
            }
        }
        stoppingDownloads.forEach { it.await() }
        stateMutex.withLock {
            val existing = currentTasks[task.taskKey]
            if (existing != null) {
                // 合并：将新章节追加到已有任务中，避免覆盖正在下载的任务
                val existingUuids = existing.items.map { it.id }.toSet()
                val newChapters = task.items.filter { it.id !in existingUuids }
                val mergedTask = existing.mergeRequest(task)
                if (mergedTask.items != existing.items) {
                    currentTasks = currentTasks + (task.taskKey to mergedTask)
                    if (!persistTask(mergedTask)) return@withLock
                    updateProgressForTask(mergedTask)
                    if (ensureForeground(mergedTask)) queue.trySend(mergedTask)
                    DownloadLog.d(
                        TAG,
                        "enqueue (merged): ${task.name}, added ${newChapters.size} items, total ${mergedTask.items.size}"
                    )
                } else {
                    DownloadLog.d(TAG, "enqueue: ${task.name} - all chapters already in queue, skipped")
                }
            } else {
                currentTasks = currentTasks + (task.taskKey to task)
                if (!persistTask(task)) return@withLock
                DownloadLog.d(TAG, "enqueue: ${task.name} (${task.totalChapters} chapters)")
                updateProgressForTask(task)
                if (ensureForeground(task)) queue.trySend(task)
            }
        }
    }

    suspend fun cancelDownload(pathWord: String) = queueChanges.withLock { cancelRestored(pathWord) }

    private suspend fun cancelRestored(key: String) = removeItemsLocked(key, ids = null) { task ->
        if (task is ComicDownloadTask) discardPartialChapters(task, task.items.map { it.id }.toSet())
    }

    fun pauseDownload(pathWord: String, recordIntent: Boolean = true) = scope.launch {
        if (!restoredForBackgroundWork()) return@launch
        val call = stateMutex.withLock {
            if (pathWord !in currentTasks) return@launch
            if (recordIntent) pauseRevisions[pathWord] = (pauseRevisions[pathWord] ?: 0L) + 1L
            networkWaiting = networkWaiting - pathWord
            pausedTasks = pausedTasks + pathWord
            DownloadLog.d(TAG, "pauseComic: $pathWord")
            updateProgress(
                comicPathWord = pathWord,
                status = DownloadTaskStatus.PAUSED,
                statusText = "已暂停",
                speedBytesPerSecond = 0L
            )
            activeCalls[pathWord]
        }
        call?.cancel()
        activeRequests[pathWord]?.cancel()
    }

    fun resumeDownload(
        pathWord: String,
        expectedTaskId: String? = null,
        expectedPauseRevision: Long? = null
    ) = scope.launch {
        if (!restoredForBackgroundWork()) return@launch
        networkPolicy.ready.await()
        // 暂停会取消当前 Call；先等旧 I/O 退出，再清除暂停标记，防止取消被误判为错误。
        val stoppingTask = stateMutex.withLock { activeTaskCompletions[pathWord] }
        stoppingTask?.await()
        stateMutex.withLock {
            if (expectedTaskId != null && (currentTasks[pathWord]?.taskId != expectedTaskId ||
                        (pauseRevisions[pathWord] ?: 0L) != expectedPauseRevision)
            ) return@withLock
            if (pathWord in cacheRemovals) return@withLock
            pausedTasks = pausedTasks - pathWord
            networkWaiting = networkWaiting - pathWord
            DownloadLog.d(TAG, "resumeComic: $pathWord")
            updateProgress(
                comicPathWord = pathWord,
                status = DownloadTaskStatus.WAITING,
                statusText = "等待继续下载",
                errorMessage = null,
                speedBytesPerSecond = 0L
            )
            currentTasks[pathWord]?.let { task ->
                val resetChapters = task.items.map { chapter ->
                    if (chapter.status == ChapterDownloadStatus.ERROR || chapter.status == ChapterDownloadStatus.DOWNLOADING) {
                        chapter.withState(
                            status = ChapterDownloadStatus.WAITING,
                            progress = 0f,
                            errorMessage = null
                        )
                    } else {
                        chapter
                    }
                }
                val resetTask = task.withItems(resetChapters)
                currentTasks = currentTasks + (pathWord to resetTask)
                if (!persistTask(resetTask)) return@withLock
                updateProgressForTask(resetTask)
                if (ensureForeground(resetTask)) launch { queue.send(resetTask) }
            }
        }
    }

    /** 通知按钮和服务超时共用同一条暂停路径，不清除已完成的章节。 */
    fun pauseAll(reason: String = "已暂停") = scope.launch {
        if (!restoredForBackgroundWork()) return@launch
        val calls = stateMutex.withLock {
            pausedTasks = pausedTasks + currentTasks.keys
            networkWaiting = emptySet()
            currentTasks.keys.forEach { pathWord ->
                pauseRevisions[pathWord] = (pauseRevisions[pathWord] ?: 0L) + 1L
                updateProgress(
                    pathWord,
                    status = DownloadTaskStatus.PAUSED,
                    statusText = reason,
                    errorMessage = if (reason == "已暂停") null else reason,
                    speedBytesPerSecond = 0L
                )
            }
            activeCalls.values.toList()
        }
        calls.forEach { it.cancel() }
        activeRequests.values.forEach { it.cancel() }
    }

    suspend fun resumeAll() {
        awaitRestoration()
        currentTasks.keys.toList().forEach { resumeDownload(it).join() }
    }

    /** 必须先发布任务，再启动前台服务，最后将任务交给下载循环。 */
    private suspend fun ensureForeground(task: BookDownloadTask): Boolean {
        if (task.taskKey in cacheRemovals) {
            pausedTasks = pausedTasks + task.taskKey
            updateProgress(
                task.taskKey,
                status = DownloadTaskStatus.PAUSED,
                statusText = "正在清理所选缓存"
            )
            return false
        }
        if (task is NovelDownloadTask && !novelSessionAllowed(task)) {
            pausedTasks = pausedTasks + task.taskKey
            updateProgress(
                task.taskKey, status = DownloadTaskStatus.PAUSED,
                statusText = "请等待账号会话就绪后继续"
            )
            return false
        }
        return try {
        runtime.awaitReady()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        DownloadLog.e(TAG, "无法启动下载前台服务", e)
            pausedTasks = pausedTasks + task.taskKey
        updateProgress(
            task.taskKey, status = DownloadTaskStatus.PAUSED,
            statusText = "后台下载暂不可用，请返回应用后继续",
            errorMessage = "系统未允许启动后台下载", speedBytesPerSecond = 0L
        )
        false
        }
    }

    fun isPaused(pathWord: String): Boolean = comicDownloadKey(pathWord) in pausedTasks

    suspend fun removeChaptersFromTask(comicPathWord: String, chapterUuids: Set<String>) {
        removeItems(comicDownloadKey(comicPathWord), chapterUuids) { task ->
            if (task is ComicDownloadTask) discardPartialChapters(task, chapterUuids)
        }
    }

    private data class RemovalState(val taskId: String?, val shouldResume: Boolean, val pauseRevision: Long)

    /** Hold the job until cache deletion succeeds. The durable queue remains retryable on I/O failure. */
    private suspend fun removeItems(
        key: String,
        ids: Set<String>?,
        removeFiles: suspend (BookDownloadTask?) -> Unit
    ) = queueChanges.withLock { removeItemsLocked(key, ids, removeFiles) }

    private suspend fun removeItemsLocked(
        key: String,
        ids: Set<String>?,
        removeFiles: suspend (BookDownloadTask?) -> Unit
    ) {
        awaitRestoration()
        val (task, original) = stateMutex.withLock {
            cacheRemovals += key
            val task = currentTasks[key]
            task to RemovalState(task?.taskId, key !in pausedTasks, pauseRevisions[key] ?: 0L)
        }
        var succeeded = false
        try {
            pauseDownload(key, recordIntent = false).join()
            stateMutex.withLock { activeTaskCompletions[key] }?.await()
            removeFiles(task)
            stateMutex.withLock {
                val stopped = currentTasks[key]
                val remaining = if (ids == null) emptyList() else stopped?.items.orEmpty()
                    .filterNot { it.id in ids }.map {
                        if (it.status == ChapterDownloadStatus.DOWNLOADING)
                            it.withState(ChapterDownloadStatus.WAITING, progress = 0f)
                        else it
                    }
                if (remaining.isEmpty()) {
                    queueStore.remove(key)
                    currentTasks = currentTasks - key
                    pausedTasks = pausedTasks - key
                    networkWaiting = networkWaiting - key
                    _downloadProgress.value = _downloadProgress.value - key
                } else {
                    val changed = requireNotNull(stopped).withItems(remaining)
                    check(persistTask(changed)) { "下载队列保存失败，已保留暂停" }
                    currentTasks = currentTasks + (key to changed)
                    updateProgressForTask(changed)
                }
                succeeded = true
            }
        } finally {
            withContext(NonCancellable) {
                stateMutex.withLock {
                    cacheRemovals -= key
                    val remaining = currentTasks[key]
                    if (!succeeded && remaining != null) {
                        pausedTasks = pausedTasks + key
                        val retry = remaining.withItems(remaining.items.map {
                            if (ids == null || it.id in ids) it.withState(ChapterDownloadStatus.WAITING, 0f)
                            else it
                        })
                        currentTasks = currentTasks + (key to retry)
                        updateProgressForTask(retry)
                        updateProgress(key, status = DownloadTaskStatus.PAUSED,
                            statusText = "清理未完成，下载已暂停，可重试")
                    }
                }
            }
        }
        if (succeeded && original.shouldResume && original.taskId != null && key in currentTasks) {
            resumeDownload(key, original.taskId, original.pauseRevision).join()
        }
    }

    suspend fun cancelNovelVolumes(mode: RequestMode, owner: String, path: String, ids: Set<String>): Result<Unit> =
        novelCacheAction("取消下载失败") {
            if (ids.isNotEmpty()) removeItems(novelDownloadKey(mode, owner, path), ids) {}
        }

    suspend fun removeNovelVolumes(mode: RequestMode, owner: String, path: String, ids: Set<String>): Result<Unit> =
        novelCacheAction("缓存删除失败") {
            if (ids.isNotEmpty()) removeItems(novelDownloadKey(mode, owner, path), ids) {
                for (id in ids) novels.removeVolume(mode, owner, path, id).getOrThrow()
            }
        }

    suspend fun removeNovelBook(mode: RequestMode, owner: String, path: String): Result<Unit> =
        novelCacheAction("缓存删除失败") {
            removeItems(novelDownloadKey(mode, owner, path), ids = null) {
                novels.removeBook(mode, owner, path).getOrThrow()
            }
        }

    private suspend fun novelCacheAction(message: String, action: suspend () -> Unit): Result<Unit> = try {
        action()
        Result.success(Unit)
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        Result.failure(IOException("$message：${error.message ?: "请重试"}", error))
    }

    suspend fun cancelAllNovels() {
        awaitRestoration()
        (currentTasks.values.filterIsInstance<NovelDownloadTask>().map { it.taskKey } +
                _downloadProgress.value.values.filter { it.kind == DownloadKind.NOVEL }
                    .map { it.taskKey })
            .distinct().forEach { cancelDownload(it) }
    }

    suspend fun deleteChapterFiles(comicPathWord: String, chapterUuid: String) {
        localAccess.mutate("$comicPathWord/$chapterUuid").use {
            storage.list(downloadChapterPrefix(comicPathWord, chapterUuid).trimEnd('/')).forEach { storage.remove(it) }
        }
    }

    private suspend fun discardPartialChapters(task: ComicDownloadTask, ids: Set<String>) {
        val committed = records.getChapterUuids(task.pathWord).toSet()
        for (chapter in task.items) {
            if (chapter.id !in ids || chapter.id in committed) continue
            localAccess.mutate("${task.pathWord}/${chapter.id}").use {
                val prefix = downloadChapterPrefix(task.pathWord, chapter.id).trimEnd('/')
                storage.list(prefix).filter(comicDownloadAssetPattern::matches).forEach { storage.remove(it) }
            }
        }
    }

    suspend fun deleteComicFiles(comicPathWord: String) {
        localAccess.mutate("$comicPathWord/").use {
            storage.list(downloadComicPrefix(comicPathWord).trimEnd('/')).forEach { storage.remove(it) }
        }
    }

    suspend fun cancelAll() = queueChanges.withLock {
        awaitRestoration()
        pauseAll().join()
        (currentTasks.keys + _downloadProgress.value.keys).forEach { cancelRestored(it) }
    }

    fun getTask(pathWord: String): ComicDownloadTask? =
        currentTasks[comicDownloadKey(pathWord)] as? ComicDownloadTask

    suspend fun cancelComic(pathWord: String) = cancelDownload(comicDownloadKey(pathWord))
    fun pauseComic(pathWord: String) = pauseDownload(comicDownloadKey(pathWord))
    fun resumeComic(pathWord: String) = resumeDownload(comicDownloadKey(pathWord))

    private suspend fun processQueue() {
        for (task in queue) {
            val completion = CompletableDeferred<Unit>()
            val shouldProcess = stateMutex.withLock {
                if (task.taskKey in cacheRemovals) pausedTasks = pausedTasks + task.taskKey
                if (task is NovelDownloadTask && !novelSessionAllowed(task)) {
                    pausedTasks = pausedTasks + task.taskKey
                    updateProgress(
                        task.taskKey, status = DownloadTaskStatus.PAUSED,
                        statusText = "请等待账号会话就绪后继续"
                    )
                }
                !(currentTasks[task.taskKey]?.taskId != task.taskId || task.taskKey in pausedTasks) && if (!networkAllowed() || task.taskKey in networkWaiting) {
                    networkWaiting = networkWaiting + task.taskKey
                    updateProgress(
                        task.taskKey, status = DownloadTaskStatus.WAITING_FOR_WIFI,
                        statusText = waitingForNetwork(), speedBytesPerSecond = 0L
                    )
                    false
                } else {
                    activeTaskCompletions[task.taskKey] = completion
                    true
                }
            }
            if (!shouldProcess) {
                if (networkAllowed() && networkWaiting.isNotEmpty()) applyNetworkPolicy(true)
                continue
            }

            _activeTask.value = task
            try {
                when (task) {
                    is ComicDownloadTask -> processComicTask(task)
                    is NovelDownloadTask -> processNovelTask(task)
                }
            } catch (error: Exception) {
                if (error is CancellationException) currentCoroutineContext().ensureActive()
                stateMutex.withLock {
                    updateProgress(
                        task.taskKey, status = DownloadTaskStatus.ERROR,
                        statusText = "下载任务失败，可重试", errorMessage = error.message
                    )
                }
                DownloadLog.e(TAG, "处理下载任务失败", error)
            } finally {
                stateMutex.withLock {
                    if (activeTaskCompletions[task.taskKey] === completion) activeTaskCompletions.remove(task.taskKey)
                }
                completion.complete(Unit)
            }
            if (task.taskKey in pausedTasks) {
                val updatedTask = currentTasks[task.taskKey]
                if (updatedTask != null) {
                    scope.launch { queue.send(updatedTask) }
                }
            } else {
                stateMutex.withLock {
                    val remaining = currentTasks[task.taskKey]
                    if (remaining?.taskId == task.taskId && remaining.items.all {
                            it.status == ChapterDownloadStatus.DOWNLOADED
                        }) {
                        currentTasks = currentTasks - task.taskKey
                        networkWaiting = networkWaiting - task.taskKey
                        try {
                            queueStore.remove(task.taskKey)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // 下次恢复时仍会按完整章节核对并清除此记录。
                            DownloadLog.e(TAG, "清理已完成队列失败", e)
                        }
                    }
                }
            }
            _activeTask.value = null
            // Wi-Fi 可能在旧请求退出前已恢复，补发恢复事件以免漏掉快速切换。
            if (networkAllowed() && networkWaiting.isNotEmpty()) applyNetworkPolicy(true)
        }
    }


    private fun comicTask(path: String): ComicDownloadTask? =
        currentTasks[comicDownloadKey(path)] as? ComicDownloadTask

    /** 仅正文/插图请求因内容种类而异，队列、暂停、网络策略与服务生命周期均共用。 */
    private suspend fun processNovelTask(request: NovelDownloadTask) {
        val currentSession = sessions.getReadingSessionSync() ?: return
        val task = request.copy(mode = currentSession.mode, owner = currentSession.owner ?: return)
        val repository = novels
        val expectedSession = currentSession
        val key = task.taskKey
        fun sessionValid() = sessions.getReadingSessionSync() == expectedSession && novelSessionAllowed(task)
        while (true) {
            if (!sessionValid()) {
                stateMutex.withLock {
                    if (key in currentTasks) {
                        pausedTasks = pausedTasks + key
                        updateProgress(
                            key, status = DownloadTaskStatus.PAUSED,
                            statusText = "账号或请求模式已变化，请确认后继续"
                        )
                    }
                }
                return
            }
            val item = stateMutex.withLock {
                val current =
                    (currentTasks[key] as? NovelDownloadTask)?.takeIf { it.taskId == task.taskId }
                        ?: return@withLock null
                if (key in pausedTasks || key in cacheRemovals || !networkAllowed() || key in networkWaiting) return@withLock null
                val next =
                    current.volumes.firstOrNull { it.status == ChapterDownloadStatus.WAITING }
                        ?: return@withLock null
                val changed = current.copy(volumes = current.volumes.map {
                    if (it.id == next.id) it.copy(status = ChapterDownloadStatus.DOWNLOADING) else it
                })
                currentTasks = currentTasks + (key to changed)
                updateProgressForTask(changed)
                next
            } ?: return
            try {
                val volume = supervisorScope {
                    val updates = Channel<NovelCacheProgress>(Channel.CONFLATED)
                    val publisher = launch {
                        for (progress in updates) {
                            stateMutex.withLock {
                                val current = currentTasks[key]
                                if (sessionValid() && key !in pausedTasks && key !in networkWaiting &&
                                    key !in cacheRemovals && current?.taskId == task.taskId &&
                                    current.items.any { it.id == item.id && it.status == ChapterDownloadStatus.DOWNLOADING }
                                ) {
                                    val portion = if (progress.stage == NovelCacheStage.TEXT) 0f
                                    else (1f + progress.completedImages) / (1f + progress.totalImages)
                                    updateProgress(
                                        key,
                                        status = DownloadTaskStatus.DOWNLOADING,
                                        statusText = if (progress.stage == NovelCacheStage.TEXT) "正在下载正文"
                                        else "正在下载插图 ${progress.completedImages}/${progress.totalImages}",
                                        currentChapterName = item.name,
                                        currentChapterProgress = portion,
                                        downloadedImages = progress.completedImages,
                                        totalImages = progress.totalImages
                                    )
                                }
                            }
                        }
                    }
                    val request = async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                        if (!sessionValid() || key in pausedTasks || !networkAllowed() ||
                            currentTasks[key]?.items?.none { it.id == item.id } != false
                        ) throw IOException("下载已暂停")
                        repository.readVolume(
                            task.mode, task.owner, task.book.path, item.id,
                            allImages = true, forDownload = true, onProgress = { progress ->
                                updates.trySend(progress)
                            }).fold(onSuccess = { it }, onFailure = { throw it })
                    }
                    activeRequests[key] = request
                    trackNetworkRequest(request)
                    request.start()
                    try {
                        if (!sessionValid() || key in pausedTasks || !networkAllowed() ||
                            currentTasks[key]?.items?.none { it.id == item.id } != false
                        ) request.cancel()
                        request.await()
                    } finally {
                        activeRequests.remove(key, request)
                        request.cancel()
                        updates.close()
                        publisher.cancel()
                    }
                }
                currentCoroutineContext().ensureActive()
                check(volume.offlineReady) { "本卷插图未完整下载" }
                if (!sessionValid()) continue
                stateMutex.withLock {
                    val current =
                        (currentTasks[key] as? NovelDownloadTask)?.takeIf { it.taskId == task.taskId }
                            ?: return@withLock
                    val changed = current.copy(volumes = current.volumes.map {
                        if (it.id == item.id) it.copy(
                            status = ChapterDownloadStatus.DOWNLOADED,
                            progress = 1f
                        ) else it
                    })
                    currentTasks = currentTasks + (key to changed)
                    updateProgressForTask(changed)
                }
            } catch (error: Exception) {
                if (error is CancellationException) currentCoroutineContext().ensureActive()
                stateMutex.withLock {
                    val current =
                        (currentTasks[key] as? NovelDownloadTask)?.takeIf { it.taskId == task.taskId }
                            ?: return@withLock
                    val interrupted = error is CancellationException || key in pausedTasks ||
                            !networkAllowed() || key in networkWaiting || !sessionValid()
                    val changed = current.copy(volumes = current.volumes.map {
                        if (it.id == item.id) it.copy(
                            status = if (interrupted) ChapterDownloadStatus.WAITING else ChapterDownloadStatus.ERROR,
                            progress = 0f,
                            errorMessage = if (interrupted) null else error.message
                                ?: "分卷下载失败"
                        ) else it
                    })
                    currentTasks = currentTasks + (key to changed)
                    if (!sessionValid()) pausedTasks = pausedTasks + key
                    if (!networkAllowed() && key !in pausedTasks) networkWaiting =
                        networkWaiting + key
                    updateProgressForTask(changed)
                }
                if (error is CancellationException || key in pausedTasks || key in networkWaiting || !sessionValid()) return
            }
        }
    }

    private suspend fun processComicTask(task: ComicDownloadTask) {
        val comicPathWord = task.pathWord
        var speedBytes = 0L
        var speedTick = kotlin.time.TimeSource.Monotonic.markNow()
        var lastSpeed = 0L
        fun recordSpeedBytes(count: Int): Long? {
            speedBytes += count
            val elapsed = speedTick.elapsedNow().inWholeMilliseconds
            if (elapsed >= 500L) {
                val speed = speedBytes * 1000L / elapsed
                speedBytes = 0L
                speedTick = kotlin.time.TimeSource.Monotonic.markNow()
                lastSpeed = speed
                return speed
            }
            return null
        }
        fun flushSpeedIfInitial(): Long? {
            if (lastSpeed > 0L || speedBytes <= 0L) return null
            val elapsed = speedTick.elapsedNow().inWholeMilliseconds.coerceAtLeast(50L)
            val speed = speedBytes * 1000L / elapsed
            speedBytes = 0L
            speedTick = kotlin.time.TimeSource.Monotonic.markNow()
            lastSpeed = speed
            return speed
        }
        fun throttleObserver(resumeText: String) = ShortThrottleObserver { remaining ->
            val key = comicDownloadKey(comicPathWord)
            if (key in pausedTasks || key in networkWaiting || comicTask(comicPathWord)?.taskId != task.taskId) return@ShortThrottleObserver
            if (remaining > 0L) {
                lastSpeed = 0L
                speedBytes = 0L
                speedTick = kotlin.time.TimeSource.Monotonic.markNow()
                updateProgress(
                    comicPathWord = comicPathWord,
                    statusText = "触发限流，$remaining 秒后自动重试",
                    speedBytesPerSecond = 0L
                )
            } else {
                updateProgress(
                    comicPathWord = comicPathWord,
                    statusText = resumeText
                )
            }
        }

        // 使用 while 循环每次从 currentTasks 重新读取，以支持中途合并进来的新章节
        while (true) {
            if (!currentTasks.containsKey(comicDownloadKey(comicPathWord))) {
                DownloadLog.d(TAG, "Task cancelled for $comicPathWord")
                return
            }
            if (comicDownloadKey(comicPathWord) in pausedTasks) {
                DownloadLog.d(TAG, "Task paused for $comicPathWord")
                return
            }
            if (!networkAllowed() || comicDownloadKey(comicPathWord) in networkWaiting) {
                stateMutex.withLock {
                    networkWaiting = networkWaiting + comicDownloadKey(comicPathWord)
                    updateProgress(
                        comicPathWord, status = DownloadTaskStatus.WAITING_FOR_WIFI,
                        statusText = waitingForNetwork(), speedBytesPerSecond = 0L
                    )
                }
                return
            }

            // 选择章节、登记 I/O 完成信号和状态变更必须原子化，避免取消后旧快照复活任务。
            val pending = stateMutex.withLock {
                val currentTask = comicTask(comicPathWord)
                    ?.takeIf { it.taskId == task.taskId } ?: return@withLock null
                if (comicDownloadKey(comicPathWord) in pausedTasks) return@withLock null
                val chapters = currentTask.chapters
                val idx = chapters.indexOfFirst { it.status == ChapterDownloadStatus.WAITING }
                if (idx < 0) return@withLock null
                val chapterItem = chapters[idx]
                val updatedChapters = chapters.toMutableList()
                updatedChapters[idx] =
                    chapterItem.copy(status = ChapterDownloadStatus.DOWNLOADING, progress = 0f)
                val newTask = currentTask.copy(chapters = updatedChapters)
                currentTasks = currentTasks + (comicDownloadKey(comicPathWord) to newTask)
                val completion = CompletableDeferred<Unit>()
                activeChapterCompletions[chapterItem.chapter.uuid] = completion
                updateProgressForTask(newTask)
                Triple(chapterItem, idx, completion)
            } ?: break
            val (chapterItem, idx, chapterCompletion) = pending

            try {
                val chapterIndex = idx + 1
                val chapterGeneration = sourceGeneration()
                val existing = records.getChapter(chapterItem.chapter.uuid)
                    ?.takeIf { it.comicPathWord == comicPathWord && records.hasCompleteFiles(it) }
                // 评论阶段暂停后继续时，复用已经完整保存的图片。
                if (existing == null) {
                    updateProgress(
                        comicPathWord = comicPathWord,
                        status = DownloadTaskStatus.REQUESTING_PAGE,
                        statusText = "正在请求网页",
                        currentChapterIndex = chapterIndex,
                        currentChapterName = chapterItem.chapter.name,
                        currentChapterProgress = 0f,
                        downloadedImages = 0,
                        totalImages = 0
                    )

                    val chapterContent = withContext(throttleObserver("正在请求网页")) {
                        downloadChapterContent(
                            chapterItem.chapter,
                            comicPathWord
                        )
                    }

                    // 章节内容请求返回前，用户可能已经取消整部漫画或移除了当前章节。
                    // 此时不得继续创建图片文件或回写持久记录。
                    val latestTask = comicTask(comicPathWord) ?: return
                    if (latestTask.chapters.none { it.chapter.uuid == chapterItem.chapter.uuid }) {
                        continue
                    }

                    if (chapterContent != null) {
                        updateProgress(
                            comicPathWord = comicPathWord,
                            status = DownloadTaskStatus.REQUESTING_PAGE,
                            statusText = "正在获取章节图片列表",
                            currentChapterIndex = chapterIndex,
                            currentChapterName = chapterItem.chapter.name
                        )

                        val imageUrls = chapterContent.imageUrls
                        updateProgress(
                            comicPathWord = comicPathWord,
                            status = DownloadTaskStatus.DOWNLOADING,
                            statusText = "开始下载图片",
                            currentChapterIndex = chapterIndex,
                            currentChapterName = chapterItem.chapter.name,
                            currentChapterProgress = 0f,
                            downloadedImages = 0,
                            totalImages = imageUrls.size
                        )

                        val imagePaths = withContext(throttleObserver("正在下载图片")) {
                            downloadChapterImages(
                                comicPathWord,
                                chapterItem.chapter.uuid,
                                imageUrls,
                                chapterIndex,
                                chapterItem.chapter.name,
                                chapterGeneration,
                                ::recordSpeedBytes,
                                ::flushSpeedIfInitial
                            )
                        }

                        if (comicDownloadKey(comicPathWord) in pausedTasks) {
                            DownloadLog.d(
                                TAG,
                                "Chapter $comicPathWord/${chapterItem.chapter.name} paused mid-download"
                            )
                            markChapterWaiting(comicPathWord, chapterItem)
                            return
                        }

                        if (imageUrls.isEmpty() || imagePaths.size != imageUrls.size) {
                            throw IOException("章节图片不完整：${imagePaths.size}/${imageUrls.size}")
                        }

                        val taskBeforeCommit = comicTask(comicPathWord) ?: return
                        if (taskBeforeCommit.chapters.none {
                                it.chapter.uuid == chapterItem.chapter.uuid
                            }) {
                            continue
                        }

                        val entity = DownloadedChapterRecord(
                            uuid = chapterItem.chapter.uuid,
                            comicPathWord = comicPathWord,
                            name = chapterItem.chapter.name,
                            index = chapterItem.chapter.index,
                            imageCount = imageUrls.size,
                            imagePaths = imagePaths,
                            status = "downloaded",
                            downloadAt = kotlin.time.Clock.System.now().toEpochMilliseconds(),
                            groupPathWord = chapterItem.chapter.groupPathWord ?: "default",
                            prevChapter = chapterContent.prevUuid
                                ?: chapterItem.chapter.prevChapter,
                            nextChapter = chapterContent.nextUuid ?: chapterItem.chapter.nextChapter
                        )
                        val committed = stateMutex.withLock {
                            val latest = comicTask(comicPathWord)
                            if (latest?.taskId == task.taskId && sourceGeneration() != chapterGeneration) {
                                throw IOException("请求配置已变化，请重新下载章节")
                            }
                            if (sourceGeneration() == chapterGeneration && comicDownloadKey(comicPathWord) !in pausedTasks && networkAllowed() && latest?.taskId == task.taskId && latest.chapters.any {
                                    it.chapter.uuid == chapterItem.chapter.uuid
                                }) {
                                records.insertChapter(entity)
                                true
                            } else false
                        }
                        if (!committed) continue

                        val roomChapterCount = records.getChapterUuids(comicPathWord).size
                        records.updateChapterCount(comicPathWord, roomChapterCount)

                        updateProgress(
                            comicPathWord = comicPathWord,
                            status = DownloadTaskStatus.DOWNLOADING,
                            statusText = "章节图片已下载",
                            currentChapterIndex = chapterIndex,
                            currentChapterName = chapterItem.chapter.name,
                            currentChapterProgress = 1f,
                            downloadedImages = imageUrls.size,
                            totalImages = imageUrls.size
                        )
                    } else {
                        markChapterError(comicPathWord, chapterItem, "获取章节内容失败")
                        updateProgress(
                            comicPathWord = comicPathWord,
                            status = DownloadTaskStatus.ERROR,
                            statusText = "获取章节内容失败",
                            errorMessage = "获取章节内容失败",
                            speedBytesPerSecond = 0L
                        )
                        continue
                    }
                }

                val latest = comicTask(comicPathWord)
                if (latest?.taskId != task.taskId) return
                if (latest.chapters.none { it.chapter.uuid == chapterItem.chapter.uuid }) continue
                if (!chapterItem.includeComments || !commentsEnabled()) {
                    markChapterCompleted(comicPathWord, chapterItem, null)
                    updateProgressForTask(comicTask(comicPathWord))
                    continue
                }
                updateProgress(
                    comicPathWord,
                    statusText = "正在下载章节评论",
                    speedBytesPerSecond = 0L
                )
                val commentResult = withContext(throttleObserver("正在下载章节评论")) {
                    downloadCommentsForTask(comicPathWord, chapterItem.chapter.uuid)
                }
                if (comicDownloadKey(comicPathWord) in pausedTasks || !networkAllowed() || comicDownloadKey(
                        comicPathWord
                    ) in networkWaiting
                ) {
                    markChapterWaiting(comicPathWord, chapterItem)
                    return
                }
                val warning = if (commentResult.isFailure) "图片已下载，评论下载未完成" else null
                markChapterCompleted(comicPathWord, chapterItem, warning)
                updateProgress(comicPathWord, statusText = warning ?: "章节下载完成")
            } catch (e: SiteRiskControlException) {
                DownloadLog.w(TAG, "下载章节触发站点风控: ${chapterItem.chapter.name}", e)
                handleRiskControl(comicPathWord, chapterItem, e.reason)
            } catch (e: RiskControlException) {
                DownloadLog.w(TAG, "下载章节触发风控: ${chapterItem.chapter.name}", e)
                handleRiskControl(
                    comicPathWord,
                    chapterItem,
                    e.message ?: "触发网站风控，已暂停下载"
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (e is DownloadNetworkUnavailableException || !networkAllowed() || comicDownloadKey(
                        comicPathWord
                    ) in networkWaiting
                ) {
                    markChapterWaiting(comicPathWord, chapterItem)
                    stateMutex.withLock {
                        if (comicDownloadKey(comicPathWord) !in pausedTasks && currentTasks.containsKey(
                                comicDownloadKey(comicPathWord)
                            )
                        ) {
                            networkWaiting = networkWaiting + comicDownloadKey(comicPathWord)
                            updateProgress(
                                comicPathWord,
                                status = DownloadTaskStatus.WAITING_FOR_WIFI,
                                statusText = waitingForNetwork(),
                                speedBytesPerSecond = 0L
                            )
                        }
                    }
                    return
                }
                if (comicDownloadKey(comicPathWord) in pausedTasks) {
                    markChapterWaiting(comicPathWord, chapterItem)
                    return
                }
                DownloadLog.e(TAG, "下载章节失败: ${chapterItem.chapter.name}", e)
                markChapterError(
                    comicPathWord,
                    chapterItem,
                    e.message ?: "未知错误"
                )
                updateProgress(
                    comicPathWord = comicPathWord,
                    status = DownloadTaskStatus.ERROR,
                    statusText = "章节下载失败",
                    errorMessage = e.message ?: "未知错误",
                    speedBytesPerSecond = 0L
                )
            } finally {
                stateMutex.withLock {
                    if (activeChapterCompletions[chapterItem.chapter.uuid] === chapterCompletion) {
                        activeChapterCompletions.remove(chapterItem.chapter.uuid)
                    }
                }
                chapterCompletion.complete(Unit)
            }

            updateProgressForTask(comicTask(comicPathWord))
        }

        stateMutex.withLock {
            val finalTask = comicTask(comicPathWord)
            if (finalTask?.taskId == task.taskId && finalTask.chapters.all {
                    it.status == ChapterDownloadStatus.DOWNLOADED
                }) {
                updateProgress(
                    comicPathWord = comicPathWord,
                    status = DownloadTaskStatus.COMPLETED,
                    statusText = if (finalTask.chapters.any { it.errorMessage != null })
                        "图片下载完成，部分评论未完整下载" else "章节下载完成",
                    currentChapterProgress = 1f,
                    speedBytesPerSecond = 0L,
                    errorMessage = null
                )
            }
        }
    }

    private suspend fun downloadChapterContent(
        chapter: ChapterInfo,
        comicPathWord: String
    ): ChapterContent? {
        if (!networkAllowed()) throw DownloadNetworkUnavailableException()
        return supervisorScope {
            val request = async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                if (!networkAllowed() || comicDownloadKey(comicPathWord) in pausedTasks ||
                    comicTask(comicPathWord)?.chapters?.none { it.id == chapter.uuid } != false
                ) throw IOException("章节内容请求已暂停")
                mangaRepository.getChapterDownloadContent(
                    comicPathWord, chapter.uuid,
                    chapter.groupPathWord ?: "default"
                ).fold(onSuccess = { it }, onFailure = { throw it })
            }
            val requestKey = comicDownloadKey(comicPathWord)
            activeRequests[requestKey] = request
            trackNetworkRequest(request)
            request.start()
            val restricted =
                networkPolicy.let { policy -> async { policy.state.first { !it.allowed } } }
            try {
                if (requestKey in pausedTasks ||
                    comicTask(comicPathWord)?.chapters?.none { it.id == chapter.uuid } != false
                ) request.cancel()
                select {
                    request.onAwait { it }
                    restricted.onAwait { throw DownloadNetworkUnavailableException() }
                }
            } catch (error: CancellationException) {
                currentCoroutineContext().ensureActive()
                throw IOException("章节内容请求已暂停", error)
            } finally {
                activeRequests.remove(requestKey, request)
                request.cancel()
                restricted.cancel()
            }
        }
    }

    /** 评论属于附加下载；中断不回滚已完成图片，但暂停和取消仍终止请求。 */
    private suspend fun downloadCommentsForTask(comic: String, uuid: String): Result<Unit> {
        val repository = commentsRepository
        if (repository.getDownloadedChapterComments(uuid)
                .getOrNull()?.complete == true
        ) return Result.success(Unit)
        return supervisorScope {
            val request = async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                if (!networkAllowed() || comicDownloadKey(comic) in pausedTasks ||
                    comicTask(comic)?.chapters?.none { it.chapter.uuid == uuid } != false
                ) throw IOException("评论下载已暂停")
                repository.downloadChapterComments(uuid).map { }
            }
            activeRequests[comicDownloadKey(comic)] = request
            trackNetworkRequest(request)
            request.start()
            val restricted =
                networkPolicy.let { policy -> async { policy.state.first { !it.allowed } } }
            try {
                if (comicDownloadKey(comic) in pausedTasks || comicTask(comic)?.chapters?.none { it.chapter.uuid == uuid } != false) request.cancel()
                select {
                    request.onAwait { it }
                    restricted.onAwait { Result.failure(IOException("等待网络连接")) }
                }
            } catch (error: CancellationException) {
                currentCoroutineContext().ensureActive()
                Result.failure(IOException("评论下载已暂停", error))
            } finally {
                activeRequests.remove(comicDownloadKey(comic), request)
                request.cancel()
                restricted.cancel()
            }
        }
    }

    private suspend fun downloadChapterImages(
        comicPathWord: String,
        chapterUuid: String,
        imageUrls: List<String>,
        chapterIndex: Int,
        chapterName: String?,
        expectedGeneration: Long,
        onSpeedBytes: (Int) -> Long? = { null },
        onChapterDoneSpeed: () -> Long? = { null }
    ): List<String> = supervisorScope {
        val key = comicDownloadKey(comicPathWord)
        val taskId = comicTask(comicPathWord)?.taskId
        val generation = expectedGeneration
        val revision = stateMutex.withLock { pauseRevisions[key] ?: 0L }
        val selectedPolicy = networkPolicy.state.value
        val total = imageUrls.size
        val receipts = DownloadImageReceipts(storage)
        val paths = MutableList(total) { "" }
        val claims = Mutex()
        var next = 0
        var completed = 0
        fun checkAllowed() {
            if (!networkAllowed() || key in networkWaiting || networkPolicy.state.value != selectedPolicy) throw DownloadNetworkUnavailableException()
            if (key in pausedTasks) throw IOException("下载已暂停")
            if (sourceGeneration() != generation) throw IOException("请求配置已变化，请重新下载章节")
            val task = comicTask(comicPathWord)
            if (task?.taskId != taskId || task?.chapters?.none { it.chapter.uuid == chapterUuid } != false) throw IOException("下载已取消")
        }
        fun checkPublication() {
            checkAllowed()
            if ((pauseRevisions[key] ?: 0L) != revision) throw IOException("下载已暂停")
        }
        fun report(speed: Long? = null) {
            updateProgress(comicPathWord, status = DownloadTaskStatus.DOWNLOADING,
                statusText = "正在下载图片 $completed/$total", currentChapterIndex = chapterIndex,
                currentChapterName = chapterName, currentChapterProgress = completed.toFloat() / total.coerceAtLeast(1),
                downloadedImages = completed, totalImages = total, speedBytesPerSecond = speed)
        }
        // 一个注册的父任务拥有整组 worker，暂停/取消会取消并等待全部子请求。
        val group = async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            coroutineScope {
                List(minOf(imageConcurrency.value, total)) {
                    async {
                        while (true) {
                            val index = claims.withLock { if (next < total) next++ else null } ?: break
                            currentCoroutineContext().ensureActive(); checkAllowed()
                            val url = imageUrls[index]
                            val extension = url.substringBefore('?').substringAfterLast('.', "jpg")
                                .lowercase().takeIf { it.matches(Regex("[a-z0-9]{1,8}")) } ?: "img"
                            val path = downloadChapterPrefix(comicPathWord, chapterUuid) + "${index.toString().padStart(3, '0')}.$extension"
                            localAccess.mutate("$comicPathWord/$chapterUuid").use {
                                if (!receipts.isComplete(path, url)) {
                                    storage.writeStream(path, publish = { publish ->
                                        stateMutex.withLock {
                                            currentCoroutineContext().ensureActive(); checkPublication()
                                            publish()
                                            receipts.record(path, url)
                                        }
                                    }) { write ->
                                        imageTransport.stream(url, selectedPolicy, onBytes = { checkAllowed() }) { chunk ->
                                            var offset = 0
                                            while (offset < chunk.size) {
                                                val count = minOf(8192, chunk.size - offset)
                                                bandwidth.consume(count)
                                                currentCoroutineContext().ensureActive(); checkAllowed()
                                                write(chunk.copyOfRange(offset, offset + count)); offset += count
                                                stateMutex.withLock {
                                                    checkPublication()
                                                    onSpeedBytes(count)?.let { report(it) }
                                                }
                                            }
                                        }
                                        currentCoroutineContext().ensureActive(); checkAllowed()
                                    }
                                }
                            }
                            stateMutex.withLock {
                                currentCoroutineContext().ensureActive(); checkPublication()
                                paths[index] = path; completed++
                                val speed = if (completed >= total) onChapterDoneSpeed() else null
                                report(speed)
                            }
                        }
                    }
                }.awaitAll()
            }
            paths.toList()
        }
        activeCalls[key] = group
        trackNetworkRequest(group)
        try {
            checkAllowed()
            group.await()
        } catch (cancel: CancellationException) {
            currentCoroutineContext().ensureActive()
            throw IOException("图片下载已暂停", cancel)
        } finally {
            group.cancel()
            withContext(NonCancellable) { group.join() }
            activeCalls.remove(key, group)
        }
    }

    private suspend fun handleRiskControl(
        comicPathWord: String,
        chapterItem: ChapterDownloadItem,
        message: String
    ) {
        stateMutex.withLock {
            val task = comicTask(comicPathWord) ?: return
            if (task.chapters.none { it.chapter.uuid == chapterItem.chapter.uuid }) return
            pausedTasks = pausedTasks + comicDownloadKey(comicPathWord)
        }
        markChapterError(comicPathWord, chapterItem, message)
        updateProgress(
            comicPathWord = comicPathWord,
            status = DownloadTaskStatus.PAUSED_BY_RISK,
            statusText = "触发风控，已暂停下载",
            errorMessage = message,
            speedBytesPerSecond = 0L
        )
        DownloadLog.w(TAG, "下载触发风控，已暂停：$comicPathWord, $message")
    }

    private suspend fun markChapterError(
        comicPathWord: String,
        chapterItem: ChapterDownloadItem,
        message: String
    ) {
        stateMutex.withLock {
            val task = comicTask(comicPathWord) ?: return@withLock
            val chapters = task.chapters.toMutableList()
            val idx = chapters.indexOfFirst { it.chapter.uuid == chapterItem.chapter.uuid }
            if (idx >= 0) {
                chapters[idx] = chapterItem.copy(
                    status = ChapterDownloadStatus.ERROR,
                    errorMessage = message
                )
                currentTasks =
                    currentTasks + (comicDownloadKey(comicPathWord) to task.copy(chapters = chapters))
            }
        }
    }

    private suspend fun markChapterCompleted(
        comicPathWord: String,
        chapterItem: ChapterDownloadItem,
        warning: String? = null
    ) {
        stateMutex.withLock {
            val task = comicTask(comicPathWord) ?: return@withLock
            val chapters = task.chapters.toMutableList()
            val idx = chapters.indexOfFirst { it.chapter.uuid == chapterItem.chapter.uuid }
            if (idx >= 0) {
                chapters[idx] = chapterItem.copy(
                    status = ChapterDownloadStatus.DOWNLOADED,
                    progress = 1f,
                    errorMessage = warning
                )
                currentTasks =
                    currentTasks + (comicDownloadKey(comicPathWord) to task.copy(chapters = chapters))
            }
        }
    }

    private suspend fun markChapterWaiting(
        comicPathWord: String,
        chapterItem: ChapterDownloadItem
    ) {
        stateMutex.withLock {
            val task = comicTask(comicPathWord) ?: return@withLock
            val chapters = task.chapters.toMutableList()
            val idx = chapters.indexOfFirst { it.chapter.uuid == chapterItem.chapter.uuid }
            if (idx >= 0) {
                chapters[idx] = chapterItem.copy(
                    status = ChapterDownloadStatus.WAITING,
                    progress = 0f
                )
                currentTasks =
                    currentTasks + (comicDownloadKey(comicPathWord) to task.copy(chapters = chapters))
            }
        }
    }

    private fun updateProgress(
        comicPathWord: String,
        status: DownloadTaskStatus? = null,
        statusText: String? = null,
        errorMessage: String? = null,
        currentChapterIndex: Int? = null,
        currentChapterName: String? = null,
        currentChapterProgress: Float? = null,
        downloadedImages: Int? = null,
        totalImages: Int? = null,
        speedBytesPerSecond: Long? = null
    ) {
        val key =
            if (comicPathWord in currentTasks) comicPathWord else comicDownloadKey(comicPathWord)
        val task = currentTasks[key] ?: return
        val old = _downloadProgress.value[key]

        if (key in networkWaiting && status != null && status !in setOf(
                DownloadTaskStatus.WAITING_FOR_WIFI, DownloadTaskStatus.PAUSED,
                DownloadTaskStatus.PAUSED_BY_RISK, DownloadTaskStatus.COMPLETED
            )
        ) return

        if (key in pausedTasks &&
            status != null &&
            status != DownloadTaskStatus.PAUSED &&
            status != DownloadTaskStatus.PAUSED_BY_RISK
        ) {
            return
        }

        val completedChapters = task.completedChapters
        val totalChapters = task.totalChapters

        val newChapterProgress = currentChapterProgress ?: old?.currentChapterProgress ?: 0f
        val newChapterIndex = currentChapterIndex ?: old?.currentChapterIndex ?: 0
        val nextStatus = status ?: old?.status ?: DownloadTaskStatus.IDLE
        // 网络等待会把活动章节改回 WAITING，但已经完整落盘的图片进度仍然有效。
        val retainPartialProgress = nextStatus in setOf(
            DownloadTaskStatus.WAITING_FOR_WIFI, DownloadTaskStatus.PAUSED, DownloadTaskStatus.PAUSED_BY_RISK
        ) && old?.taskId == task.taskId && old.totalChapters == totalChapters &&
                old.completedChapters == completedChapters

        val overall = if (retainPartialProgress) {
            old.overallProgress
        } else if (totalChapters <= 0) {
            0f
        } else {
            // 已尝试的章节序号包含失败项，只能累加已完成章节和当前下载章节的进度。
            val inFlight =
                if (task.items.any { it.status == ChapterDownloadStatus.DOWNLOADING }) {
                    newChapterProgress
                } else 0f
            ((completedChapters + inFlight) / totalChapters).coerceIn(0f, 1f)
        }

        val info = DownloadProgressInfo(
            comicPathWord = task.pathWord,
            name = task.name,
            cover = task.cover,
            completedChapters = completedChapters,
            totalChapters = totalChapters,
            overallProgress = overall,
            currentChapterIndex = newChapterIndex,
            currentChapterName = currentChapterName
                ?: old?.currentChapterName
                ?: task.currentChapterDisplayName,
            currentChapterProgress = newChapterProgress,
            status = nextStatus,
            statusText = statusText ?: old?.statusText ?: "等待中",
            errorMessage = errorMessage,
            downloadedImages = downloadedImages ?: old?.downloadedImages ?: 0,
            totalImages = totalImages ?: old?.totalImages ?: 0,
            speedBytesPerSecond = speedBytesPerSecond ?: old?.speedBytesPerSecond ?: 0L,
            taskId = task.taskId,
            kind = task.kind, taskKey = task.taskKey,
            owner = (task as? NovelDownloadTask)?.owner, mode = (task as? NovelDownloadTask)?.mode
        )

        val updated = _downloadProgress.value.toMutableMap()
        updated[key] = info
        _downloadProgress.value = updated
        if (_activeTask.value?.taskKey == key) {
            _activeTask.value = task
        }
    }

    private fun updateProgressForTask(task: BookDownloadTask?) {
        if (task == null) return
        val currentChapter = task.items.firstOrNull {
            it.status == ChapterDownloadStatus.DOWNLOADING
        }
        val status = when {
            task.taskKey in pausedTasks -> {
                val oldInfo = _downloadProgress.value[task.taskKey]
                if (oldInfo?.status == DownloadTaskStatus.PAUSED_BY_RISK) {
                    DownloadTaskStatus.PAUSED_BY_RISK
                } else {
                    DownloadTaskStatus.PAUSED
                }
            }

            task.items.all { it.status == ChapterDownloadStatus.DOWNLOADED } -> DownloadTaskStatus.COMPLETED
            task.taskKey in networkWaiting -> DownloadTaskStatus.WAITING_FOR_WIFI
            currentChapter != null -> DownloadTaskStatus.DOWNLOADING
            task.items.any { it.status == ChapterDownloadStatus.WAITING } -> DownloadTaskStatus.WAITING
            task.errorCount > 0 -> DownloadTaskStatus.ERROR
            else -> DownloadTaskStatus.IDLE
        }

        val old = _downloadProgress.value[task.taskKey]
        val statusText = when (status) {
            DownloadTaskStatus.COMPLETED -> if (task.kind == DownloadKind.NOVEL) "正文和插图下载完成"
            else if (task.items.any { it.errorMessage != null })
                "图片下载完成，部分评论未完整下载" else "章节下载完成"

            DownloadTaskStatus.ERROR -> "${task.errorCount} 项下载失败"
            DownloadTaskStatus.PAUSED_BY_RISK -> old?.statusText ?: "触发风控，已暂停下载"
            DownloadTaskStatus.PAUSED -> "已暂停"
            DownloadTaskStatus.WAITING_FOR_WIFI -> waitingForNetwork()
            else -> old?.statusText
        }
        val errorChapter = task.items.firstOrNull { it.status == ChapterDownloadStatus.ERROR }

        val info = DownloadProgressInfo(
            comicPathWord = task.pathWord,
            name = task.name,
            cover = task.cover,
            completedChapters = task.completedChapters,
            totalChapters = task.totalChapters,
            overallProgress = task.overallProgress,
            currentChapterIndex = task.items.indexOfFirst {
                it.status == ChapterDownloadStatus.DOWNLOADING
            }.let { if (it < 0) 0 else it + 1 },
            currentChapterName = currentChapter?.name,
            currentChapterProgress = currentChapter?.progress ?: 0f,
            status = status,
            statusText = statusText ?: "等待中",
            errorMessage = old?.errorMessage ?: errorChapter?.errorMessage,
            downloadedImages = old?.downloadedImages ?: 0,
            totalImages = old?.totalImages ?: 0,
            speedBytesPerSecond = 0L,
            taskId = task.taskId,
            kind = task.kind, taskKey = task.taskKey,
            owner = (task as? NovelDownloadTask)?.owner, mode = (task as? NovelDownloadTask)?.mode
        )
        val updated = _downloadProgress.value.toMutableMap()
        updated[task.taskKey] = info
        _downloadProgress.value = updated
        if (_activeTask.value?.taskKey == task.taskKey) {
            _activeTask.value = task
        }
    }
}
