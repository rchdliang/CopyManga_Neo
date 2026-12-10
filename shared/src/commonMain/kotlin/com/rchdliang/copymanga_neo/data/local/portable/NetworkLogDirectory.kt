package com.rchdliang.copymanga_neo.data.local.portable

import okio.FileSystem
import okio.HashingSink
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.blackholeSink
import okio.buffer
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

internal class NetworkLogDirectory(root: String) {
    private val settings = root.toPath() / "settings"
    private val network = root.toPath() / "diagnostics" / "network"
    private val fs = FileSystem.SYSTEM
    val segments = platformDocumentStorage(network.toString())

    /** 同一应用目录内逐个原子改名。中断只可能留下尚未搬走的整段，下次继续。 */
    fun migrate(keys: List<String>): List<String> {
        check(fs.metadataOrNull(settings)?.symlinkTarget == null && fs.metadataOrNull(network.parent!!)?.symlinkTarget == null &&
            fs.metadataOrNull(network)?.symlinkTarget == null) { "日志存储目录不能是符号链接" }
        for (key in keys) {
            val source = settings / key
            val original = fs.metadataOrNull(source) ?: continue
            check(original.isRegularFile && original.symlinkTarget == null) { "旧日志分片不是普通文件：$key" }
            fs.createDirectories(network)
            val destination = network / key
            val current = fs.metadataOrNull(destination)
            if (current == null) {
                fs.atomicMove(source, destination)
                continue
            }
            check(current.isRegularFile && current.symlinkTarget == null) { "目标日志分片不是普通文件：$key" }
            // 同名但不同的两份都保留；历史副本参与导出和清空，不占用活跃轮转槽。
            val digest = sha256(source)
            if (original.size == current.size && digest == sha256(destination)) {
                fs.delete(source)
            } else {
                val recovered = network / "recovered-${key.removeSuffix(".jsonl")}-$digest.jsonl"
                if (fs.exists(recovered)) {
                    val copy = fs.metadata(recovered)
                    check(copy.isRegularFile && copy.symlinkTarget == null && sha256(recovered) == digest) { "历史日志副本校验失败" }
                    fs.delete(source)
                } else fs.atomicMove(source, recovered)
            }
        }
        if (!fs.exists(network)) return emptyList()
        return fs.list(network).filter { path ->
            RECOVERED.matches(path.name) && fs.metadata(path).let { it.isRegularFile && it.symlinkTarget == null }
        }.map { it.name }.sorted()
    }

    private fun sha256(path: Path): String = HashingSink.sha256(blackholeSink()).use { sink ->
        fs.source(path).buffer().use { it.readAll(sink) }
        sink.hash.hex()
    }

    private companion object {
        val RECOVERED = Regex("""recovered-network-log-(?:[0-9]|1[0-5])-[0-9a-f]{64}\.jsonl""")
    }
}

/** 只清理自家文档原子写入器的临时普通文件；不递归扫描下载和缓存目录。 */
internal fun cleanExpiredDocumentTemps(root: String, nowMillis: Long = Clock.System.now().toEpochMilliseconds()) {
    val fs = FileSystem.SYSTEM
    val settings = root.toPath() / "settings"
    if (fs.metadataOrNull(settings)?.symlinkTarget != null) return
    val cutoff = nowMillis - 1.days.inWholeMilliseconds
    for (file in fs.listOrNull(settings).orEmpty()) {
        if (!DOCUMENT_TEMP.matches(file.name)) continue
        val metadata = fs.metadataOrNull(file) ?: continue
        val modified = metadata.lastModifiedAtMillis ?: continue
        if (metadata.isRegularFile && metadata.symlinkTarget == null && modified in 1..cutoff) fs.delete(file)
    }
}

private val DOCUMENT_TEMP = Regex("""\.write-[0-9]{1,20}\.tmp""")
