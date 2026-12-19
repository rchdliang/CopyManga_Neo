package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.data.backup.UserDataRestore
import com.rchdliang.copymanga_neo.data.logging.AppErrorLog
import com.rchdliang.copymanga_neo.data.remote.portable.NetworkTrace
import com.rchdliang.copymanga_neo.data.repository.portable.ProtectedStringStorage
import com.rchdliang.copymanga_neo.domain.repository.WebDavSettings
import com.rchdliang.copymanga_neo.domain.repository.WebDavSyncRepository
import com.rchdliang.copymanga_neo.domain.repository.WebDavSyncState
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlin.time.Clock
import kotlin.uuid.Uuid

@Serializable
private data class WebDavConnection(val settings: WebDavSettings, val password: String)

private fun WebDavSettings.syncTarget() = copy(directory = webDavSyncDirectory(directory))

@Serializable
private data class WebDavDeviceState(
    val sessionSettings: WebDavSettings = WebDavSettings(),
    val lastDirectory: String = "",
    val lastUsername: String = "",
    val lastSuccessAt: Long = 0
)

@Serializable
private data class WebDavPeerMeta(val etag: String? = null, val revision: String = "")

@Serializable
private data class WebDavCheckpoint(
    val directory: String = "",
    val username: String = "",
    val pendingBase: JsonObject? = null,
    val writer: String = "",
    val baseSlot: Int = 0,
    val protocolVersion: Int = 0,
    val selfEtag: String? = null,
    val selfRevision: String? = null,
    val uploadingRevision: String? = null,
    val peers: Map<String, WebDavPeerMeta> = emptyMap(),
    val v1ImportedRevision: String? = null,
    val v1CheckedEtag: String? = null
)

internal const val WEB_DAV_CHECKPOINT = "webdav-checkpoint.json"
internal val webDavBaseSlots = listOf("webdav-base-0.json", "webdav-base-1.json")

// The restore runs before the sync repository opens. Markers survive interruption and
// let the synchronizer trim an unfinished local replay without losing its remote ancestor.
internal const val WEB_DAV_RESTORED_GROUPS = "webdav-restored-groups.json"

internal enum class WebDavSyncTrigger {
    IMMEDIATE,
    CHAPTER_SWITCH
}

internal const val WEB_DAV_IMMEDIATE_DEBOUNCE_MILLIS = 1_000L
internal const val WEB_DAV_CHAPTER_SWITCH_DEBOUNCE_MILLIS = 5 * 60_000L

internal class PortableWebDavSync(
    private val storage: DocumentStorage,
    private val secureStorage: ProtectedStringStorage?,
    private val documents: WebDavDocuments,
    private val transport: WebDavTransport,
    private val restorePending: suspend () -> Boolean,
    private val mutex: Mutex,
    private val syncEvents: Flow<WebDavSyncTrigger>,
    private val immediateDebounceMillis: Long = WEB_DAV_IMMEDIATE_DEBOUNCE_MILLIS,
    private val chapterSwitchDebounceMillis: Long = WEB_DAV_CHAPTER_SWITCH_DEBOUNCE_MILLIS
) : WebDavSyncRepository {
    private val device = DocumentStore(storage, "webdav-settings.json", WebDavDeviceState.serializer(), WebDavDeviceState())
    private val checkpoint = DocumentStore(
        storage,
        WEB_DAV_CHECKPOINT,
        WebDavCheckpoint.serializer(),
        WebDavCheckpoint(),
        maximumBytes = 3 * UserDataRestore.MAX_ARCHIVE_BYTES + 16 * 1024,
        schemaVersion = 2,
        migrations = mapOf(1 to ::migrateWebDavCheckpointV1ToV2)
    )
    private val activeSync = MutableStateFlow<NetworkTrace?>(null)
    private val configurationVersion = MutableStateFlow(0L)
    private val mutable = MutableStateFlow(WebDavSyncState())
    override val state = mutable.asStateFlow()
    override val persistentPassword get() = secureStorage != null
    private var password: String? = null
    private var cachedState: Pair<Int, WebDavLocalState>? = null
    private var restoreChecked = false

    private suspend fun loadLocked() {
        if (state.value.ready) return
        device.ensureLoaded().getOrThrow()
        val local = device.state.value
        val connection = secureStorage?.readEnvelope()?.let { webDavJson.decodeFromString<WebDavConnection>(it) }
        val settings = connection?.settings ?: if (persistentPassword) WebDavSettings() else local.sessionSettings
        password = connection?.password
        mutable.value = WebDavSyncState(settings, ready = true,
            lastSuccessAt = local.lastSuccessAt.takeIf { local.lastDirectory == settings.directory && local.lastUsername == settings.username } ?: 0)
        configurationVersion.update { it + 1 }
    }

    override suspend fun load() = action("load", "无法读取 WebDAV 配置，请检查系统凭据存储后重试") { loadLocked() }

    override suspend fun configure(directory: String, username: String, password: String?, automatic: Boolean) =
        action("configure", "WebDAV 配置保存失败，请检查系统凭据存储") {
            loadLocked()
            val url = webDavDirectory(directory)
            val user = username.trim()
            if (user.length > 512 || user.any { it == ':' || it.isISOControl() }) throw WebDavFailure("WebDAV 用户名格式无效")
            val previous = state.value.settings
            val same = url == previous.directory && user == previous.username
            val secret = password ?: this.password.takeIf { same }
            if (user.isNotEmpty() && secret.isNullOrEmpty()) throw WebDavFailure("请输入该 WebDAV 账号的密码或应用密码")
            if (user.isEmpty() && !secret.isNullOrEmpty()) throw WebDavFailure("使用密码时请填写 WebDAV 用户名")
            if (secret.orEmpty().length > 4096) throw WebDavFailure("WebDAV 密码过长")
            save(WebDavSettings(url, user, automatic, !secret.isNullOrEmpty()), secret)
        }

    override suspend fun setAutomatic(enabled: Boolean) = action("set_automatic", "无法保存自动同步设置") {
        loadLocked()
        val settings = state.value.settings
        if (settings.directory.isEmpty()) throw WebDavFailure("请先配置 WebDAV 目录")
        save(settings.copy(automatic = enabled), password)
    }

    override suspend fun disconnect() = action("disconnect", "无法清除 WebDAV 配置，请重试") {
        loadLocked()
        save(WebDavSettings(), null)
        storage.remove(WEB_DAV_CHECKPOINT)
        checkpoint.load().getOrThrow()
        webDavBaseSlots.forEach { storage.remove(it) }
        cachedState = null
        device.update { WebDavDeviceState() }.getOrThrow()
    }

    private suspend fun save(settings: WebDavSettings, secret: String?) = withContext(NonCancellable) {
        if (secureStorage != null) {
            secureStorage.writeEnvelope(webDavJson.encodeToString(WebDavConnection(settings, secret.orEmpty())))
        } else {
            // Without a keyring, only the public connection details survive a restart.
            device.update { it.copy(sessionSettings = settings) }.getOrThrow()
        }
        val old = state.value
        password = secret
        mutable.value = old.copy(settings = settings, error = null, lastSuccessAt = old.lastSuccessAt.takeIf {
            old.settings.directory == settings.directory && old.settings.username == settings.username
        } ?: 0)
        configurationVersion.update { it + 1 }
    }

    override suspend fun sync() = sync(expected = null)

    private suspend fun sync(expected: Long?) = action(
        if (expected == null) "manual" else "automatic", "同步未完成，请检查本地数据和可用空间后重试"
    ) {
        loadLocked()
        val settings = state.value.settings
        if (expected != null && expected != configurationVersion.value) return@action
        if (settings.directory.isEmpty()) throw WebDavFailure("请先配置 WebDAV 目录")
        if (restorePending()) throw WebDavFailure("有待恢复的本地备份，请先重启完成恢复或取消恢复")
        activeSync.value = currentCoroutineContext()[NetworkTrace]
        mutable.update { it.copy(syncing = true, error = null) }
        try {
            val target = settings.syncTarget()
            finishPending(target)
            if (settings.hasPassword && password.isNullOrEmpty()) throw WebDavFailure("请在连接设置中重新输入本次使用的 WebDAV 密码")
            val remote = WebDavRemote(target, password.orEmpty(), transport, documents)
            initializeCheckpoint(target)
            reconcile(target, remote)
            val now = Clock.System.now().toEpochMilliseconds()
            device.update { it.copy(lastDirectory = settings.directory, lastUsername = settings.username, lastSuccessAt = now) }.getOrThrow()
            mutable.update { it.copy(lastSuccessAt = now, error = null) }
        } finally {
            activeSync.value = null
            mutable.update { it.copy(syncing = false) }
        }
    }

    private suspend fun finishPending(settings: WebDavSettings) {
        checkpoint.ensureLoaded().getOrThrow()
        if (!restoreChecked) {
            finishRestore()
            restoreChecked = true
        }
        val saved = checkpoint.state.value
        val before = saved.pendingBase ?: return
        if (saved.directory != settings.directory || saved.username != settings.username || saved.protocolVersion != WEB_DAV_VERSION) return
        withContext(NonCancellable) {
            val current = localState(saved).local
            documents.apply(WebDavRows.apply(current, before), current)
            checkpoint.update { saved.copy(pendingBase = null) }.getOrThrow()
        }
    }

    private suspend fun finishRestore() {
        val raw = storage.read(WEB_DAV_RESTORED_GROUPS) ?: return
        val replaced = webDavJson.decodeFromString<Set<String>>(raw)
        fun retained(patch: JsonObject?) = WebDavRows.pendingOutsideRestore(patch, replaced)
        checkpoint.update { old ->
            old.copy(pendingBase = retained(old.pendingBase))
        }.getOrThrow()
        storage.remove(WEB_DAV_RESTORED_GROUPS)
    }

    private suspend fun localState(saved: WebDavCheckpoint): WebDavLocalState {
        cachedState?.takeIf { it.first == saved.baseSlot }?.let { return it.second }
        val raw = storage.read(webDavBaseSlots[saved.baseSlot]) ?: return WebDavLocalState().also {
            cachedState = saved.baseSlot to it
        }
        val decoded = WebDavLocalState.decode(raw, documents)
        cachedState = saved.baseSlot to decoded
        return decoded
    }

    /** Write an inactive state slot first. The single checkpoint write publishes it and the replayable local delta together. */
    private suspend fun accept(
        settings: WebDavSettings,
        writer: String,
        state: WebDavLocalState,
        before: JsonObject?,
        selfEtag: String?,
        selfRevision: String?,
        uploadingRevision: String?,
        peers: Map<String, WebDavPeerMeta>,
        v1ImportedRevision: String?,
        v1CheckedEtag: String?
    ) = withContext(NonCancellable) {
        val previous = checkpoint.state.value
        val slot = 1 - previous.baseSlot
        storage.write(webDavBaseSlots[slot], state.encode(documents))
        checkpoint.update {
            WebDavCheckpoint(
                directory = settings.directory,
                username = settings.username,
                pendingBase = before,
                writer = writer,
                baseSlot = slot,
                protocolVersion = WEB_DAV_VERSION,
                selfEtag = selfEtag,
                selfRevision = selfRevision,
                uploadingRevision = uploadingRevision,
                peers = peers,
                v1ImportedRevision = v1ImportedRevision,
                v1CheckedEtag = v1CheckedEtag
            )
        }.getOrThrow()
        cachedState = slot to state
        if (before != null) finishPending(settings)
    }

    private suspend fun initializeCheckpoint(target: WebDavSettings) {
        val saved = checkpoint.state.value
        if (saved.directory == target.directory && saved.username == target.username &&
            saved.protocolVersion == WEB_DAV_VERSION && saved.writer.isNotEmpty()
        ) {
            return
        }
        val writer = saved.writer.takeIf { it.isNotEmpty() } ?: Uuid.random().toHexString()
        accept(target, writer, WebDavLocalState(), null, null, null, null, emptyMap(), null, null)
    }

    private suspend fun reconcile(settings: WebDavSettings, remote: WebDavRemote) {
        val saved = checkpoint.state.value
        val writer = saved.writer
        val knownState = localState(saved)
        val captured = documents.snapshot()

        val listed = remote.listDirectory()
        val entries = if (listed == null) {
            remote.ensureCollection()
            emptyList()
        } else {
            listed
        }

        val selfFilename = webDavDeviceFilename(writer)
        val selfEntry = entries.find { it.name == selfFilename }
        val peerEntries = entries
            .mapNotNull { entry -> parseWebDavDeviceWriter(entry.name)?.takeIf { it != writer }?.let { it to entry } }
            .sortedBy { it.first }
        val legacyEntry = entries.find { it.name == WebDavFile.LEGACY_INDEX.filename }

        var merged = captured
        val nextPeers = knownState.peers.toMutableMap()
        val nextPeerMeta = saved.peers.toMutableMap()
        var peerStateChanged = false

        val activePeerIds = peerEntries.mapTo(mutableSetOf()) { it.first }
        if (nextPeers.keys.retainAll(activePeerIds) or nextPeerMeta.keys.retainAll(activePeerIds)) {
            peerStateChanged = true
        }

        for ((peerId, entry) in peerEntries) {
            val knownMeta = saved.peers[peerId]
            if (entry.etag != null && knownMeta?.etag == entry.etag) continue
            val fetched = remote.readDevice(peerId, knownMeta?.etag) ?: continue
            val (deviceFile, etag) = fetched
            val resolvedEtag = etag ?: entry.etag
            if (knownMeta?.revision == deviceFile.revision) {
                if (knownMeta.etag != resolvedEtag) {
                    nextPeerMeta[peerId] = WebDavPeerMeta(resolvedEtag, deviceFile.revision)
                    peerStateChanged = true
                }
                continue
            }
            val peerBase = when {
                saved.uploadingRevision != null && deviceFile.seen[writer] == saved.uploadingRevision && knownState.uploading != null -> knownState.uploading
                saved.selfRevision != null && deviceFile.seen[writer] == saved.selfRevision -> knownState.local
                else -> knownState.peers[peerId] ?: WebDavRows.empty
            }
            merged = documents.merge(peerBase, merged, deviceFile.data)
            nextPeers[peerId] = deviceFile.data
            nextPeerMeta[peerId] = WebDavPeerMeta(resolvedEtag, deviceFile.revision)
            peerStateChanged = true
        }

        var nextV1Imported = saved.v1ImportedRevision
        var nextV1Checked = saved.v1CheckedEtag
        if (legacyEntry != null && nextV1Imported == null) {
            if (peerEntries.isNotEmpty() || selfEntry != null) {
                nextV1Imported = "skipped"
                peerStateChanged = true
            } else if (legacyEntry.etag == null || legacyEntry.etag != saved.v1CheckedEtag) {
                val legacy = remote.readLegacyV1()
                if (legacy != null) {
                    merged = documents.merge(knownState.local, merged, legacy.data)
                    nextV1Imported = legacy.revision
                    nextV1Checked = legacy.etag ?: legacyEntry.etag
                } else if (legacyEntry.etag != null) {
                    nextV1Checked = legacyEntry.etag
                }
                peerStateChanged = true
            }
        }

        documents.validate(merged)
        val before = WebDavRows.diff(merged, captured).takeIf { it.isNotEmpty() }
        val shouldPublish = selfEntry == null || merged != knownState.local || saved.selfRevision == null || saved.uploadingRevision != null

        var nextSelfEtag = selfEntry?.etag ?: saved.selfEtag
        var nextSelfRevision = saved.selfRevision
        if (shouldPublish) {
            val revision = Uuid.random().toHexString()
            val seen = nextPeerMeta.mapValues { (_, meta) -> meta.revision }.filterValues { it.isNotEmpty() }
            val deviceFile = WebDavDeviceFile.create(writer, revision, Clock.System.now().toEpochMilliseconds(), merged, seen)
            accept(
                settings = settings,
                writer = writer,
                state = WebDavLocalState(local = knownState.local, peers = knownState.peers, uploading = merged),
                before = null,
                selfEtag = saved.selfEtag,
                selfRevision = saved.selfRevision,
                uploadingRevision = revision,
                peers = saved.peers,
                v1ImportedRevision = saved.v1ImportedRevision,
                v1CheckedEtag = saved.v1CheckedEtag
            )
            nextSelfEtag = remote.publishDevice(deviceFile)
            nextSelfRevision = revision
        }

        if (shouldPublish || peerStateChanged || before != null) {
            accept(
                settings = settings,
                writer = writer,
                state = WebDavLocalState(local = merged, peers = nextPeers, uploading = null),
                before = before,
                selfEtag = nextSelfEtag,
                selfRevision = nextSelfRevision,
                uploadingRevision = null,
                peers = nextPeerMeta,
                v1ImportedRevision = nextV1Imported,
                v1CheckedEtag = nextV1Checked
            )
        }
    }

    override suspend fun runWhileForeground(): Unit = coroutineScope {
        load()
        // Observe pause independently: a protected publication may still be finishing in the child.
        if (state.value.settings.directory.isNotEmpty()) transport.lifecycle("foreground_enter", activeSync.value)
        launch { observeConfiguration() }
        try {
            awaitCancellation()
        } finally {
            if (state.value.settings.directory.isNotEmpty()) transport.lifecycle("foreground_exit", activeSync.value)
        }
    }

    @OptIn(FlowPreview::class)
    private suspend fun observeConfiguration() {
        configurationVersion.collectLatest { version ->
            val settings = state.value.settings
            if (settings.directory.isEmpty()) return@collectLatest
            if (!settings.automatic) {
                action("resume_pending", "上次同步尚未写入完成，请检查本地存储后重试") {
                    if (version == configurationVersion.value && !restorePending()) finishPending(settings.syncTarget())
                }
                return@collectLatest
            }
            coroutineScope {
                val changes = Channel<Unit>(Channel.CONFLATED)
                launch(start = CoroutineStart.UNDISPATCHED) {
                    syncEvents.debounce { trigger ->
                        when (trigger) {
                            WebDavSyncTrigger.IMMEDIATE -> immediateDebounceMillis
                            WebDavSyncTrigger.CHAPTER_SWITCH -> chapterSwitchDebounceMillis
                        }
                    }.collect { changes.trySend(Unit) }
                }
                var consecutiveFailures = 0
                while (isActive) {
                    val result = sync(version)
                    if (result.isFailure) {
                        consecutiveFailures += 1
                        delay(webDavRetryDelayMillis(result.exceptionOrNull(), consecutiveFailures))
                    } else {
                        consecutiveFailures = 0
                        withTimeoutOrNull(15 * 60_000L) { changes.receive() }
                    }
                }
            }
        }
    }

    private suspend fun action(trigger: String, message: String, block: suspend () -> Unit): Result<Unit> {
        val trace = NetworkTrace("webdav", trigger)
        return withContext(Dispatchers.Default + trace) {
            mutex.withLock {
                try {
                    block()
                    Result.success(Unit)
                } catch (cancel: CancellationException) {
                    transport.lifecycle("action_cancelled", trace)
                    throw cancel
                } catch (cause: Exception) {
                    val failure = cause as? WebDavFailure ?: WebDavFailure(message)
                    // 原异常、堆栈和序列化错误可能带有完整 URL、凭据或阅读内容。
                    AppErrorLog.record("E", "WebDAV", "operationId=${trace.operationId} trigger=$trigger " +
                        "reason=${failure.reason ?: cause::class.simpleName} ${failure.message}")
                    mutable.update { it.copy(error = failure.message) }
                    Result.failure(failure)
                }
            }
        }
    }
}

internal fun migrateWebDavCheckpointV1ToV2(payload: kotlinx.serialization.json.JsonElement): kotlinx.serialization.json.JsonElement {
    val old = payload as? JsonObject ?: return JsonObject(emptyMap())
    return kotlinx.serialization.json.buildJsonObject {
        old["directory"]?.let { put("directory", it) }
        old["username"]?.let { put("username", it) }
        old["writer"]?.let { put("writer", it) }
        old["baseSlot"]?.let { put("baseSlot", it) }
    }
}

internal fun webDavRetryDelayMillis(failure: Throwable?, consecutiveFailures: Int): Long {
    val reason = (failure as? WebDavFailure)?.reason
    if (reason != null && isPersistentWebDavFailure(reason)) {
        return 15 * 60_000L
    }
    return when (consecutiveFailures.coerceAtLeast(1)) {
        1 -> 45_000L
        2 -> 90_000L
        3 -> 180_000L
        4 -> 300_000L
        else -> 600_000L
    }
}

private fun isPersistentWebDavFailure(reason: String): Boolean = when {
    reason == "unsafe_move" -> true
    reason == "http_401" || reason == "http_403" -> true
    reason == "empty_file" || reason == "blank_file" || reason == "markup_response" -> true
    reason == "invalid_json_or_fields" || reason == "invalid_format" || reason == "invalid_revision" -> true
    reason == "invalid_base_revision" || reason == "invalid_snapshot" || reason == "invalid_receipts" -> true
    reason == "unsupported_encoding" || reason.startsWith("unsupported_version_") -> true
    else -> false
}
