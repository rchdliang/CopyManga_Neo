package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.data.logging.AppErrorLog
import com.rchdliang.copymanga_neo.data.remote.portable.NetworkDiagnostic
import com.rchdliang.copymanga_neo.data.remote.portable.NetworkFailure
import com.rchdliang.copymanga_neo.domain.platform.NetworkLogOutputStream
import com.rchdliang.copymanga_neo.domain.repository.NetworkLogRepository
import com.rchdliang.copymanga_neo.domain.repository.NetworkLogState
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import kotlin.time.Clock

@Serializable
private data class NetworkLogSettings(val enabled: Boolean = true, val activeSlot: Int = 0)

/** 诊断事件以 JSONL 追加，开关独立保存；启动只读小型设置和文件大小，不解析历史正文。 */
class PortableNetworkLog(private val storage: DocumentStorage, scope: CoroutineScope, dataDirectory: String? = null) : NetworkLogRepository {
    private val directory = dataDirectory?.let(::NetworkLogDirectory)
    private val segments = directory?.segments ?: storage
    private var recovered = emptyList<String>()
    private var recoveredBytes = 0L
    private val settings = DocumentStore(storage, SETTINGS_KEY, NetworkLogSettings.serializer(), NetworkLogSettings(),
        validate = { require(it.activeSlot in 0 until SLOT_COUNT) })
    private val events = Channel<String>(128, BufferOverflow.DROP_OLDEST)
    private val restored = CompletableDeferred<Unit>()
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(NetworkLogState())
    override val state = mutable.asStateFlow()
    private val sizes = LongArray(SLOT_COUNT)
    private var initialized = false

    init {
        scope.launch {
            restored.await()
            // 启动时存储可能暂不可用。保留有界队列，重试期间不占用锁，允许手动恢复。
            for (waitMillis in listOf(1_000L, 5_000L)) {
                if (mutex.withLock { initialized }) break
                delay(waitMillis)
                initialize()
            }
            for (line in events) mutex.withLock {
                attempt("追加") {
                    if (!initialized || !settings.state.value.enabled) return@attempt
                    val record = "\n$line\n"
                    val bytes = record.encodeToByteArray().size
                    if (bytes > SEGMENT_BYTES) return@attempt
                    var slot = settings.state.value.activeSlot
                    // 仅 stat，不读取文件；上次写入被进程中断时也能恢复准确容量。
                    sizes[slot] = segments.size(key(slot))
                    if (sizes[slot] + bytes > SEGMENT_BYTES) {
                        slot = (slot + 1) % SLOT_COUNT
                        segments.remove(key(slot))
                        sizes[slot] = 0
                        settings.update { it.copy(activeSlot = slot) }.fold({}, { throw it })
                    }
                    segments.append(key(slot), record)
                    sizes[slot] += bytes
                    publish()
                }
            }
        }
    }

    suspend fun initialize(): Result<Unit> = mutex.withLock {
        attempt("初始化") { initializeLocked() }
    }.also { restored.complete(Unit) }

    private suspend fun initializeLocked() {
        if (initialized) return
        if (storage.read(SETTINGS_KEY) == null) {
            // 旧日志可丢弃，只从文件头保留原开关；不反序列化其 lines 数组。
            val prefix = try { storage.readPrefix(LEGACY_KEY, 1024).orEmpty() }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { "" }
            val legacyEnabled = Regex("\"enabled\"\\s*:\\s*(true|false)").find(prefix)?.groupValues?.get(1)?.toBooleanStrict()
            settings.update { it.copy(enabled = legacyEnabled ?: it.enabled) }.fold({}, { throw it })
        } else settings.ensureLoaded().fold({}, { throw it })
        recovered = withContext(Dispatchers.Default) { directory?.migrate(sizes.indices.map(::key)).orEmpty() }
        recoveredBytes = recovered.sumOf { segments.size(it) }
        for (slot in sizes.indices) sizes[slot] = segments.size(key(slot))
        storage.remove(LEGACY_KEY)
        initialized = true
        publish()
    }

    fun record(event: NetworkDiagnostic) {
        if (restored.isCompleted && !state.value.enabled) return
        val json = buildJsonObject {
            put("schemaVersion", 2)
            put("at", Clock.System.now().toString()); put("phase", event.phase); put("method", event.method)
            put("host", event.host); put("endpoint", event.endpoint)
            event.mode?.let { put("mode", it.name) }
            event.generation?.let { put("generation", it) }
            event.status?.let { put("status", it) }; event.businessCode?.let { put("businessCode", it) }
            event.elapsedMillis?.let { put("elapsedMillis", it) }; event.bytes?.let { put("bytes", it) }
            event.failureKind?.let { kind ->
                put("failureKind", kind)
                NetworkFailure.entries.firstOrNull { it.kind == kind }?.let { put("failureReason", it.description) }
            }
            put("outcomeUnknown", event.outcomeUnknown)
            event.requestId?.let { put("requestId", it) }
            event.operationId?.let { put("operationId", it) }
            event.source?.let { put("source", it) }
            event.trigger?.let { put("trigger", it) }
            event.auth?.let { put("auth", it) }
            if (event.query.isNotEmpty()) putJsonObject("query") { event.query.forEach { (key, value) -> put(key, value) } }
            event.forceRefresh?.let { put("forceRefresh", it) }
        }.toString()
        // 以 ASCII JSON 转义非 ASCII 字符，进程中断不会留下半个 UTF-8 字符导致整段无法读取。
        events.trySend(if (json.all { it.code < 128 }) json else buildString {
            for (char in json) {
                if (char.code < 128) append(char)
                else append("\\u").append(char.code.toString(16).padStart(4, '0'))
            }
        })
    }

    override suspend fun setEnabled(enabled: Boolean) {
        val result = mutex.withLock { attempt("保存设置") {
            initializeLocked()
            settings.update { it.copy(enabled = enabled) }.fold({}, { throw it })
            publish()
        } }
        restored.complete(Unit)
        result.fold({}, { throw it })
    }

    override suspend fun clear(): Result<Unit> = mutex.withLock { attempt("清空") {
        initializeLocked()
        for (slot in sizes.indices) {
            segments.remove(key(slot))
            sizes[slot] = 0
        }
        for (name in recovered) segments.remove(name)
        recovered = emptyList()
        recoveredBytes = 0
        settings.update { it.copy(activeSlot = 0) }.fold({}, { throw it })
        publish()
    } }.also { restored.complete(Unit) }

    internal suspend fun exportChunks(write: suspend (ByteArray) -> Unit): Result<Unit> = withContext(Dispatchers.Default) {
        mutex.withLock { attempt("导出") {
            initializeLocked()
            val active = settings.state.value.activeSlot
            // 从最旧分段输出，每次最多读取 256 KiB；解析仅发生在用户主动导出时。
            val ordered = recovered + (1..SLOT_COUNT).map { key((active + it) % SLOT_COUNT) }
            for (name in ordered) {
                val text = segments.read(name) ?: continue
                for (line in text.lineSequence().filter(String::isNotBlank)) {
                    // 每次追加先换行：进程被杀留下的半行不会污染下一条，只在导出时丢弃残行。
                    val complete = try { Json.parseToJsonElement(line) is JsonObject }
                        catch (_: kotlinx.serialization.SerializationException) { false }
                        catch (_: IllegalArgumentException) { false }
                    if (complete) write((line + "\n").encodeToByteArray())
                }
            }
            publish()
        } }.also { restored.complete(Unit) }
    }

    override suspend fun export(output: NetworkLogOutputStream): Result<Unit> = withContext(Dispatchers.Default) {
        exportChunks { output.write(it) }.fold(
            onSuccess = { attempt("刷新导出文件") { output.flush() } },
            onFailure = { Result.failure(it) }
        )
    }

    private fun publish() { mutable.value = NetworkLogState(settings.state.value.enabled, sizes.sum() + recoveredBytes) }
    private suspend fun attempt(operation: String, block: suspend () -> Unit): Result<Unit> = try {
        block(); Result.success(Unit)
    } catch (cancel: CancellationException) { throw cancel }
    catch (error: Exception) {
        val stage = if (initialized) operation else "初始化"
        val message = "网络请求日志${stage}失败，请重试"
        // 避免每个请求都重复写入同一故障，成功后由 publish 清除错误状态。
        if (mutable.value.error != message) AppErrorLog.record("E", "NetworkLog", message, error)
        mutable.value = NetworkLogState(settings.state.value.enabled, sizes.sum() + recoveredBytes, message)
        Result.failure(error)
    }

    private fun key(slot: Int) = "network-log-$slot.jsonl"
    private companion object {
        const val SETTINGS_KEY = "network-log-settings.json"
        const val LEGACY_KEY = "network-diagnostics.json"
        const val SEGMENT_BYTES = 256 * 1024
        const val SLOT_COUNT = 16
    }
}
