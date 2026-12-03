package com.rchdliang.copymanga_neo.data.backup

import com.rchdliang.copymanga_neo.data.export.portable.ExportCrc32
import com.rchdliang.copymanga_neo.data.export.portable.StreamingZip
import com.rchdliang.copymanga_neo.domain.repository.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.uuid.Uuid

internal val backupJson = Json { encodeDefaults = true }

@Serializable
internal data class BackupManifest(
    val format: String,
    val version: Int,
    val id: String,
    val scopes: Set<BackupScope>
) {
    fun preview(): BackupPreview {
        require(format == "copymanga-neo-backup" && version == 1 && scopes.isNotEmpty()) { "不支持的备份版本" }
        Uuid.parse(id)
        return BackupPreview(id, scopes)
    }
}

internal const val memberLimit = 64 * 1024 * 1024
internal const val manifestName = "backup.json"

internal suspend fun StreamingZip.put(name: String, value: ByteArray) {
    require(value.size <= memberLimit) { "单个备份项目过大" }
    require(nameBytesTotal + name.encodeToByteArray().size <= memberLimit && entryCount < 500_000) { "备份文件目录过大" }
    val crc = ExportCrc32().apply { update(value) }.value
    entry(name, value.size.toLong(), crc) { it(value) }
}

/** Only an individual member is materialized. The central directory and ZIP64 footer are checked
 * against the actual names, CRCs, lengths and offsets before publishing any restore journal. */
internal class BackupArchiveReader(private val input: BackupInput) {
    private var buffer = byteArrayOf()
    private var index = 0
    private var position = 0L
    private val entries = mutableListOf<StreamingZip.Entry>()
    private val names = mutableSetOf<String>()
    private var nameBytesTotal = 0L

    private suspend fun available(): Boolean {
        if (index < buffer.size) return true
        buffer = input.read(64 * 1024)
        require(buffer.size <= 64 * 1024)
        index = 0
        return buffer.isNotEmpty()
    }

    private suspend fun exact(size: Int): ByteArray {
        val result = ByteArray(size)
        var offset = 0
        while (offset < size) {
            require(available()) { "备份文件不完整" }
            val count = minOf(size - offset, buffer.size - index)
            buffer.copyInto(result, offset, index, index + count)
            index += count
            offset += count
            position += count
        }
        return result
    }

    private fun ByteArray.u16(i: Int) = (this[i].toInt() and 255) or ((this[i + 1].toInt() and 255) shl 8)
    private fun ByteArray.u32(i: Int) = u16(i).toLong() or (u16(i + 2).toLong() shl 16)

    /** Legacy JSON is bounded by the actual published format, independent of the download archive size. */
    suspend fun open(legacy: suspend (String) -> BackupPreview): Pair<BackupPreview, Boolean> {
        val signature = exact(4)
        if (signature.u32(0) != 0x04034b50L) {
            val chunks = mutableListOf(signature)
            var size = signature.size
            while (available()) {
                val count = buffer.size - index
                require(count <= UserDataRestore.MAX_ARCHIVE_BYTES - size) { "旧版备份文件过大" }
                chunks += exact(count)
                size += count
            }
            val bytes = ByteArray(size)
            var start = 0
            chunks.forEach { it.copyInto(bytes, start); start += it.size }
            return legacy(bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")) to true
        }
        var header: BackupPreview? = null
        member({ name, size -> require(name == manifestName && size <= 4096); true }) { _, bytes ->
            header = backupJson.decodeFromString<BackupManifest>(bytes.decodeToString(throwOnInvalidSequence = true)).preview()
        }
        return requireNotNull(header) to false
    }

    suspend fun remaining(keep: (String, Int) -> Boolean, receive: suspend (String, ByteArray) -> Unit) {
        while (true) {
            val start = position
            val signature = exact(4)
            if (signature.u32(0) == 0x02014b50L) {
                var first = true
                StreamingZip.writeDirectory(entries, start) { expected ->
                    val offset = if (first) 4 else 0
                    first = false
                    val tail = exact(expected.size - offset)
                    require(tail.indices.all { tail[it] == expected[it + offset] }) { "备份目录损坏" }
                }
                require(!available()) { "备份尾部数据无效" }
                return
            }
            require(signature.u32(0) == 0x04034b50L) { "备份文件不完整" }
            member(keep, receive)
        }
    }

    private suspend fun member(keep: (String, Int) -> Boolean, receive: suspend (String, ByteArray) -> Unit) {
        val start = position - 4
        val h = exact(26)
        val size = h.u32(14)
        require(h.u16(0) == 20 && h.u16(2) == 0x800 && h.u16(4) == 0 &&
            size == h.u32(18) && size <= memberLimit && h.u16(24) == 0 && h.u16(22) in 1..512)
        val nameBytes = exact(h.u16(22))
        nameBytesTotal += nameBytes.size
        require(nameBytesTotal <= memberLimit && entries.size < 500_000) { "备份文件目录过大" }
        val name = nameBytes.decodeToString(throwOnInvalidSequence = true)
        require(names.add(name)) { "备份包含重复条目" }
        val retain = keep(name, size.toInt())
        val crc = ExportCrc32()
        if (retain) {
            val bytes = exact(size.toInt())
            crc.update(bytes)
            require(crc.value == h.u32(10)) { "备份内容校验失败" }
            receive(name, bytes)
        } else {
            var remaining = size
            while (remaining > 0) {
                val chunk = exact(minOf(65536L, remaining).toInt())
                crc.update(chunk)
                remaining -= chunk.size
            }
            require(crc.value == h.u32(10)) { "备份内容校验失败" }
        }
        entries += StreamingZip.Entry(nameBytes, size, crc.value, start)
    }
}
