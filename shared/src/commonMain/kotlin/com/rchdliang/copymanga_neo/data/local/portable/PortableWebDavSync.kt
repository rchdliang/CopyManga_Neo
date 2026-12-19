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
import okio.utf8Size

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
private data class WebDavUpload(val token: String, val delta: JsonObject, val before: JsonObject?)

@Serializable
private data class WebDavCheckpoint(
    val directory: String = "",
    val username: String = "",
    val etag: String? = null,
    val pendingBase: JsonObject? = null,
    val writer: String = "",
    val uploading: WebDavUpload? = null,
    val head: WebDavHead? = null,
    val baseSlot: Int = 0
)

internal const val WEB_DAV_CHECKPOINT = "webdav-checkpoint.json"
internal val webDavBaseSlots = listOf("webdav-base-0.json", "webdav-base-1.json")

// The restore runs before the sync repository opens. Markers survive interruption and
// let the synchronizer trim an unfinished local replay without losing its remote ancestor.
internal const val WEB_DAV_RESTORED_GROUPS = "webdav-restored-groups.json"

internal class PortableWebDavSync(
    private val storage: DocumentStorage,
    private val secureStorage: ProtectedStringStorage?,
    private val documents: WebDavDocuments,
    private val transport: WebDavTransport,
    private val restorePending: suspend () -> Boolean,
    private val mutex: Mutex,
    private val syncEvents: Flow<Unit>
) : WebDavSyncRepository {
    private val device = DocumentStore(storage, "webdav-settings.json", WebDavDeviceState.serializer(), WebDavDeviceState())
    private val checkpoint = DocumentStore(storage, WEB_DAV_CHECKPOINT, WebDavCheckpoint.serializer(), WebDavCheckpoint(),
        maximumBytes = 3 * UserDataRestore.MAX_ARCHIVE_BYTES + 16 * 1024)
    private val activeSync = MutableStateFlow<NetworkTrace?>(null)
    private val configurationVersion = MutableStateFlow(0L)
    private val mutable = MutableStateFlow(WebDavSyncState())
    override val state = mutable.asStateFlow()
    override val persistentPassword get() = secureStorage != null
    private var password: String? = null
    private var cached: WebDavView? = null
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
        cached = null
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
            resolveUpload(target, remote)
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
        if (saved.directory != settings.directory || saved.username != settings.username || saved.head?.version != WEB_DAV_VERSION) return
        withContext(NonCancellable) {
            val current = localView(saved).data
            documents.apply(WebDavRows.apply(current, before), current)
            checkpoint.update { saved.copy(pendingBase = null) }.getOrThrow()
        }
    }

    private suspend fun finishRestore() {
        val raw = storage.read(WEB_DAV_RESTORED_GROUPS) ?: return
        val replaced = webDavJson.decodeFromString<Set<String>>(raw)
        fun retained(patch: JsonObject?) = WebDavRows.pendingOutsideRestore(patch, replaced)
        checkpoint.update { old ->
            old.copy(pendingBase = retained(old.pendingBase), uploading = old.uploading?.let { upload ->
                upload.copy(before = retained(upload.before))
            })
        }.getOrThrow()
        storage.remove(WEB_DAV_RESTORED_GROUPS)
    }

    private suspend fun localView(saved: WebDavCheckpoint): WebDavView {
        val head = requireNotNull(saved.head)
        val tag = strongWebDavTag(saved.etag)
        cached?.takeIf { it.head == head && it.tag == tag }?.let { return it }
        val base = head.base?.let { id ->
            val raw = storage.read(webDavBaseSlots[saved.baseSlot]) ?: throw WebDavFailure("本地同步基线缺失")
            WebDavBase.decode(raw, documents, local = true).also { require(it.revision == id) }
        }
        val data = head.snapshot?.let(documents::unpack) ?: WebDavRows.apply(base?.data ?: WebDavRows.empty, head.changes)
        documents.validate(data)
        return WebDavView(head, tag, base, data).also { cached = it }
    }

    /** Write an inactive snapshot slot first. The single checkpoint write publishes it and the replayable local delta together. */
    private suspend fun accept(settings: WebDavSettings, writer: String, view: WebDavView,
        before: JsonObject?, baseBody: String? = null) {
        val previous = checkpoint.state.value
        var slot = previous.baseSlot
        if (view.base != null && previous.head?.base != view.base.revision) {
            slot = 1 - slot
            storage.write(webDavBaseSlots[slot], baseBody ?: view.base.prepare(documents).body)
        }
        checkpoint.update {
            WebDavCheckpoint(settings.directory, settings.username, etag = view.tag, pendingBase = before,
                writer = writer, head = view.head, baseSlot = slot)
        }.getOrThrow()
        cached = view
        if (before != null) finishPending(settings)
    }

    private suspend fun initializeCheckpoint(target: WebDavSettings) {
        val saved = checkpoint.state.value
        if (saved.directory == target.directory && saved.username == target.username && saved.head?.version == WEB_DAV_VERSION) return
        val head = WebDavHead.create(Uuid.random().toHexString(), null, JsonObject(emptyMap()), emptyMap(), false)
        accept(target, Uuid.random().toHexString(), WebDavView(head, null, null, WebDavRows.empty), null)
    }

    private suspend fun resolveUpload(settings: WebDavSettings, remote: WebDavRemote) {
        val saved = checkpoint.state.value
        val upload = saved.uploading ?: return
        val index = remote.get(WebDavFile.INDEX) as? WebDavRead.File
        if (index?.let { WebDavHead.decode(it.text).receipts[saved.writer] } != upload.token) {
            checkpoint.update { it.copy(uploading = null) }.getOrThrow()
            return
        }
        val old = localView(saved)
        val data = WebDavRows.apply(old.data, upload.delta)
        documents.validate(data)
        val head = WebDavHead.create(upload.token, old.base?.revision,
            WebDavRows.diff(old.base?.data ?: WebDavRows.empty, data), emptyMap(), false)
        // A peer may have edited the accepted upload already. Never attach its newer ETag to our reconstructed base.
        accept(settings, saved.writer, WebDavView(head, null, old.base, data), upload.before)
    }

    private suspend fun reconcile(settings: WebDavSettings, remote: WebDavRemote) {
        val saved = checkpoint.state.value
        val known = localView(saved)
        val captured = documents.snapshot()
        repeat(3) {
            try {
                val current = remote.read(known)
                if (current == null) {
                    remote.ensureCollection()
                    if (remote.get(WebDavFile.BASE) is WebDavRead.File) {
                        if (remote.get(WebDavFile.INDEX) is WebDavRead.File) throw WebDavRevisionChanged()
                        throw WebDavFailure("WebDAV 同步目录缺少与基础快照配套的增量文件")
                    }
                }
                val merged = current?.let { documents.merge(known.data, captured, it.data) } ?: captured
                documents.validate(merged)
                val before = WebDavRows.diff(merged, captured).takeIf { it.isNotEmpty() }
                var prepared: PreparedWebDavBase? = null
                val accepted = if (current != null && current.data == merged) {
                    if (before == null) current.copy(data = captured) else current
                } else {
                    val tag = current?.let { remote.requireTag(it.tag) }
                    val token = Uuid.random().toHexString()
                    val base = current?.base
                    val patch = WebDavRows.diff(base?.data ?: WebDavRows.empty, merged)
                    val receipts = current?.head?.receipts.orEmpty() + (saved.writer to token)
                    var head = WebDavHead.create(token, base?.revision, patch, receipts, seed = current == null)
                    if (head.compacting) {
                        // Validate the complete replacement before committing a rotation that other devices must finish.
                        val next = WebDavBase.create(token, merged).prepare(documents)
                        prepared = next
                        if (current == null || patch.toString().utf8Size() >= next.body.utf8Size()) {
                            head = head.copy(changes = JsonObject(emptyMap()), snapshot = next.packed)
                        }
                    }
                    val body = head.encode()
                    val upload = WebDavUpload(token, WebDavRows.diff(known.data, merged), before)
                    checkpoint.update { saved.copy(uploading = upload) }.getOrThrow()
                    val write = remote.putHead(body, tag)
                    if (write.conflict) {
                        checkpoint.update { saved }.getOrThrow()
                        throw WebDavRevisionChanged()
                    }
                    WebDavView(head, write.etag, base, merged)
                }
                accept(settings, saved.writer, accepted, before)
                if (accepted.head.compacting) {
                    // Our edit is durable now. Another client may finish the rotation or publish a newer edit.
                    val folded = try { remote.read(accepted, prepared) } catch (_: WebDavRevisionChanged) { null }
                    if (folded != null && folded.head.revision == accepted.head.revision && !folded.head.compacting) {
                        accept(settings, saved.writer, folded, null, baseBody = prepared?.body)
                    }
                }
                return
            } catch (_: WebDavRevisionChanged) {
                // Re-read the winning index and repeat the three-way merge with the original capture.
            }
        }
        throw WebDavFailure("同步索引和基础快照版本发生变化，请稍后重试")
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
                launch(start = CoroutineStart.UNDISPATCHED) { syncEvents.debounce(1_000).collect { changes.trySend(Unit) } }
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
