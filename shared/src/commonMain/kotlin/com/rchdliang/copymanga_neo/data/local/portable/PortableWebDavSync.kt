package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.data.backup.UserDataRestore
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
    val data: JsonObject = JsonObject(emptyMap()),
    val etag: String? = null,
    val pendingBase: JsonObject? = null,
    val writer: String = "",
    val receipts: Map<String, String> = emptyMap(),
    val uploading: WebDavUpload? = null,
    val head: WebDavHead? = null,
    val baseSlot: Int = 0,
    val established: Boolean = false
)

internal const val WEB_DAV_CHECKPOINT = "webdav-checkpoint.json"
internal val webDavBaseSlots = listOf("webdav-base-0.json", "webdav-base-1.json")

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
    private val configurationVersion = MutableStateFlow(0L)
    private val mutable = MutableStateFlow(WebDavSyncState())
    override val state = mutable.asStateFlow()
    override val persistentPassword get() = secureStorage != null
    private var password: String? = null
    private var cached: WebDavView? = null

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

    override suspend fun load() = action("无法读取 WebDAV 配置，请检查系统凭据存储后重试") { loadLocked() }

    override suspend fun configure(directory: String, username: String, password: String?, automatic: Boolean) =
        action("WebDAV 配置保存失败，请检查系统凭据存储") {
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

    override suspend fun setAutomatic(enabled: Boolean) = action("无法保存自动同步设置") {
        loadLocked()
        val settings = state.value.settings
        if (settings.directory.isEmpty()) throw WebDavFailure("请先配置 WebDAV 目录")
        save(settings.copy(automatic = enabled), password)
    }

    override suspend fun disconnect() = action("无法清除 WebDAV 配置，请重试") {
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
            // Browsers and desktops without a keyring remember only the public connection details.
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

    private suspend fun sync(expected: Long?) = action("同步未完成，请检查本地数据和可用空间后重试") {
        loadLocked()
        val settings = state.value.settings
        if (expected != null && expected != configurationVersion.value) return@action
        if (settings.directory.isEmpty()) throw WebDavFailure("请先配置 WebDAV 目录")
        if (restorePending()) throw WebDavFailure("有待恢复的本地备份，请先重启完成恢复或取消恢复")
        mutable.update { it.copy(syncing = true, error = null) }
        try {
            finishPending(settings)
            if (settings.hasPassword && password.isNullOrEmpty()) throw WebDavFailure("请在连接设置中重新输入本次使用的 WebDAV 密码")
            val remote = WebDavRemote(settings, password.orEmpty(), transport, documents)
            upgradeCheckpoint(settings, remote)
            resolveUpload(settings, remote)
            reconcile(settings, remote)
        } finally {
            mutable.update { it.copy(syncing = false) }
        }
    }

    private suspend fun finishPending(settings: WebDavSettings) {
        checkpoint.ensureLoaded().getOrThrow()
        val saved = checkpoint.state.value
        val before = saved.pendingBase ?: return
        if (saved.directory != settings.directory || saved.username != settings.username) return
        withContext(NonCancellable) {
            if (saved.head == null) {
                val current = documents.fromLegacy(saved.data)
                documents.apply(documents.fromLegacy(JsonObject(saved.data + before)), current)
            } else {
                val current = localView(saved).data
                documents.apply(WebDavRows.apply(current, before), current)
            }
            checkpoint.update { saved.copy(pendingBase = null) }.getOrThrow()
        }
    }

    private suspend fun localView(saved: WebDavCheckpoint): WebDavView {
        val head = requireNotNull(saved.head)
        val tag = strongWebDavTag(saved.etag)
        cached?.takeIf { it.head == head && it.tag == tag }?.let { return it }
        val base = head.base?.let { id ->
            val raw = storage.read(webDavBaseSlots[saved.baseSlot]) ?: throw WebDavFailure("本地同步基线缺失")
            WebDavBase.decode(raw, documents).also { require(it.revision == id) }
        }
        val data = head.snapshot?.let(documents::unpack) ?: WebDavRows.apply(base?.data ?: WebDavRows.empty, head.changes)
        documents.validate(data)
        return WebDavView(head, tag, base, data).also { cached = it }
    }

    /** Write an inactive snapshot slot first. The single checkpoint write publishes it and the replayable local delta together. */
    private suspend fun accept(settings: WebDavSettings, writer: String, view: WebDavView,
        before: JsonObject?, established: Boolean = true, baseBody: String? = null) {
        val previous = checkpoint.state.value
        var slot = previous.baseSlot
        if (view.base != null && previous.head?.base != view.base.revision) {
            slot = 1 - slot
            storage.write(webDavBaseSlots[slot], baseBody ?: view.base.prepare(documents).body)
        }
        checkpoint.update {
            WebDavCheckpoint(settings.directory, settings.username, etag = view.tag, pendingBase = before,
                writer = writer, head = view.head, baseSlot = slot, established = established)
        }.getOrThrow()
        cached = view
        if (before != null) finishPending(settings)
    }

    private suspend fun upgradeCheckpoint(settings: WebDavSettings, remote: WebDavRemote) {
        val old = checkpoint.state.value.takeIf { it.directory == settings.directory && it.username == settings.username }
        if (old?.head != null) return
        var legacy = old?.data ?: JsonObject(emptyMap())
        var captured: JsonObject? = null
        val writer = old?.writer?.takeIf { it.isNotEmpty() } ?: Uuid.random().toHexString()
        old?.uploading?.let { upload ->
            val existing = remote.get(WebDavFile.LEGACY) as? WebDavRead.File
            if (existing != null && documents.readLegacy(existing.text).second[writer] == upload.token) {
                legacy = JsonObject(legacy + upload.delta)
                captured = upload.before?.let { documents.fromLegacy(JsonObject(legacy + it)) }
            }
        }
        val data = if (legacy.isEmpty()) WebDavRows.empty else documents.fromLegacy(legacy)
        val revision = Uuid.random().toHexString()
        val base = if (legacy.isEmpty()) null else WebDavBase.create(revision, data)
        val head = WebDavHead.create(revision, base?.revision, JsonObject(emptyMap()), emptyMap(), false)
        accept(settings, writer, WebDavView(head, null, base, data), captured?.let { WebDavRows.diff(data, it) }, established = false)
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
                var legacy: Pair<JsonObject, Map<String, String>>? = null
                if (current == null) {
                    if (remote.get(WebDavFile.BASE) is WebDavRead.File) {
                        if (remote.get(WebDavFile.INDEX) is WebDavRead.File) throw WebDavRevisionChanged()
                        throw WebDavFailure("WebDAV 同步目录缺少与基础快照配套的增量文件")
                    }
                    if (!saved.established) {
                        legacy = (remote.get(WebDavFile.LEGACY) as? WebDavRead.File)?.let { documents.readLegacy(it.text) }
                    }
                }
                val remoteData = current?.data ?: legacy?.first
                val merged = remoteData?.let { documents.merge(known.data, captured, it) } ?: captured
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
                    val receipts = (current?.head?.receipts ?: legacy?.second.orEmpty()) + (saved.writer to token)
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
                val now = Clock.System.now().toEpochMilliseconds()
                device.update { it.copy(lastDirectory = settings.directory, lastUsername = settings.username, lastSuccessAt = now) }.getOrThrow()
                mutable.update { it.copy(lastSuccessAt = now, error = null) }
                return
            } catch (_: WebDavRevisionChanged) {
                // Re-read the winning index and repeat the three-way merge with the original capture.
            }
        }
        throw WebDavFailure("同步索引和基础快照版本发生变化，请稍后重试")
    }

    @OptIn(FlowPreview::class)
    override suspend fun runWhileForeground() {
        load()
        configurationVersion.collectLatest { version ->
            val settings = state.value.settings
            if (settings.directory.isEmpty()) return@collectLatest
            if (!settings.automatic) {
                action("上次同步尚未写入完成，请检查本地存储后重试") {
                    if (version == configurationVersion.value && !restorePending()) finishPending(settings)
                }
                return@collectLatest
            }
            coroutineScope {
                val changes = Channel<Unit>(Channel.CONFLATED)
                launch(start = CoroutineStart.UNDISPATCHED) { syncEvents.debounce(1_000).collect { changes.trySend(Unit) } }
                while (isActive) {
                    if (sync(version).isFailure) {
                        delay(60_000)
                    } else {
                        withTimeoutOrNull(15 * 60_000L) { changes.receive() }
                    }
                }
            }
        }
    }

    private suspend fun action(message: String, block: suspend () -> Unit): Result<Unit> = withContext(Dispatchers.Default) {
        mutex.withLock {
            try {
                block()
                Result.success(Unit)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (cause: Exception) {
                val failure = cause as? WebDavFailure ?: WebDavFailure(message)
                mutable.update { it.copy(error = failure.message) }
                Result.failure(failure)
            }
        }
    }
}
