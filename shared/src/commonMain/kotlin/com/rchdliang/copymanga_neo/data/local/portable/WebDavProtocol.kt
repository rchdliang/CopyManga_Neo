package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.data.backup.UserDataRestore
import com.rchdliang.copymanga_neo.domain.repository.WebDavSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okio.utf8Size

private val idPattern = Regex("[0-9a-f]{32}")
private val deviceFilenamePattern = Regex("copymanga-neo-device-([0-9a-f]{32})\\.json\\.gz")
private val peerJson = Json { encodeDefaults = false; ignoreUnknownKeys = true }

// JSON 异常消息可能含有原文，只保留可安全导出的失败类别。
private inline fun <T> decodeWebDavFile(text: String, name: String, decode: () -> T): T {
    if (text.isEmpty()) throw WebDavFailure("WebDAV ${name}为空（0 字节），请检查文件或恢复历史版本", "empty_file")
    return try {
        decode()
    } catch (error: WebDavFailure) {
        throw error
    } catch (_: Exception) {
        val reason = when (text.firstOrNull { !it.isWhitespace() }) {
            null -> "blank_file"
            '<' -> "markup_response"
            else -> "invalid_json_or_fields"
        }
        throw WebDavFailure("WebDAV ${name}内容无效，请检查同步目录", reason)
    }
}

private inline fun <T> decodeWebDavGzipFile(bytes: ByteArray, name: String, decode: (String) -> T): T {
    if (bytes.isEmpty()) throw WebDavFailure("WebDAV ${name}为空（0 字节），请检查文件或恢复历史版本", "empty_file")
    val text = try {
        gzipDecompress(bytes, UserDataRestore.MAX_ARCHIVE_BYTES).decodeToString(throwOnInvalidSequence = true)
    } catch (error: WebDavFailure) {
        throw error
    } catch (_: Exception) {
        val reason = when (bytes.firstOrNull { !it.toInt().toChar().isWhitespace() }?.toInt()?.toChar()) {
            null -> "blank_file"
            '<' -> "markup_response"
            else -> "invalid_gzip"
        }
        throw WebDavFailure("WebDAV ${name}内容无效，请检查同步目录", reason)
    }
    return decodeWebDavFile(text, name) { decode(text) }
}

internal fun parseWebDavDeviceWriter(filename: String): String? =
    deviceFilenamePattern.matchEntire(filename)?.groupValues?.get(1)

@Serializable
internal data class WebDavDeviceFile(
    val format: String,
    val version: Int,
    val writer: String,
    val revision: String,
    val updatedAt: Long,
    val data: JsonObject,
    val encoding: String = "documents",
    val seen: Map<String, String> = emptyMap(),
    // Older v2 readers ignore unknown envelope fields but require exactly four reading documents.
    val blacklist: JsonObject? = null
) {
    fun encode(documents: WebDavDocuments): ByteArray {
        val packed = documents.pack(data)
        val json = checkedWebDavBody(webDavJson.encodeToString(copy(
            data = JsonObject(packed - WebDavRows.BLACKLIST),
            blacklist = packed[WebDavRows.BLACKLIST] as? JsonObject,
            encoding = "documents"
        )))
        return gzipCompress(json.encodeToByteArray())
    }

    companion object {
        fun create(
            writer: String,
            revision: String,
            updatedAt: Long,
            data: JsonObject,
            seen: Map<String, String> = emptyMap()
        ) = WebDavDeviceFile("copymanga-neo-webdav-device", WEB_DAV_VERSION, writer, revision, updatedAt, data, "documents", seen)

        fun decode(bytes: ByteArray, expectedWriter: String, documents: WebDavDocuments): WebDavDeviceFile =
            decodeWebDavGzipFile(bytes, "设备同步文件") { text ->
                val wire = peerJson.decodeFromString<WebDavDeviceFile>(text)
                fun invalid(reason: String): Nothing = throw WebDavFailure("WebDAV 设备同步文件损坏或版本不受支持", reason)
                if (wire.format != "copymanga-neo-webdav-device") invalid("invalid_format")
                if (wire.version != WEB_DAV_VERSION) invalid("unsupported_version_${wire.version}")
                if (!wire.writer.matches(idPattern) || wire.writer != expectedWriter) invalid("invalid_writer")
                if (!wire.revision.matches(idPattern)) invalid("invalid_revision")
                when (wire.encoding) {
                    "documents" -> {
                        val data = wire.blacklist?.let { JsonObject(wire.data + (WebDavRows.BLACKLIST to it)) } ?: wire.data
                        wire.copy(data = documents.unpack(data), blacklist = null)
                    }
                    "rows" -> wire.copy(data = documents.normalize(wire.data))
                    else -> invalid("unsupported_encoding")
                }
            }
    }
}

@Serializable
internal data class WebDavLocalState(
    val format: String = "copymanga-neo-webdav-local",
    val version: Int = WEB_DAV_VERSION,
    val local: JsonObject = WebDavRows.empty,
    val peers: Map<String, JsonObject> = emptyMap(),
    val uploading: JsonObject? = null,
    val encoding: String = "documents"
) {
    fun encode(documents: WebDavDocuments): String {
        val packedLocal = documents.pack(local)
        val packedPeers = peers.mapValues { (_, rows) -> documents.pack(rows) }
        val packedUploading = uploading?.let(documents::pack)
        return checkedWebDavBody(webDavJson.encodeToString(copy(
            local = packedLocal, peers = packedPeers, uploading = packedUploading, encoding = "documents"
        )))
    }

    companion object {
        fun decode(text: String, documents: WebDavDocuments): WebDavLocalState =
            decodeWebDavFile(text, "本地同步基线") {
                val wire = peerJson.decodeFromString<WebDavLocalState>(text)
                fun invalid(reason: String): Nothing = throw WebDavFailure("WebDAV 本地同步基线无效", reason)
                if (wire.format != "copymanga-neo-webdav-local") invalid("invalid_format")
                if (wire.version != WEB_DAV_VERSION) invalid("unsupported_version_${wire.version}")
                when (wire.encoding) {
                    "documents" -> wire.copy(
                        local = documents.unpack(wire.local),
                        peers = wire.peers.mapValues { (_, value) -> documents.unpack(value) },
                        uploading = wire.uploading?.let(documents::unpack)
                    )
                    "rows" -> wire.copy(
                        local = documents.normalize(wire.local),
                        peers = wire.peers.mapValues { (_, value) -> documents.normalize(value) },
                        uploading = wire.uploading?.let(documents::normalize)
                    )
                    else -> invalid("unsupported_encoding")
                }
            }
    }
}

@Serializable
internal data class WebDavHead(
    val format: String, val version: Int, val revision: String, val base: String?,
    val changes: JsonObject, val receipts: Map<String, String>, val compacting: Boolean,
    val snapshot: JsonObject? = null
) {
    companion object {
        fun decode(text: String): WebDavHead = decodeWebDavFile(text, "增量文件") {
            val head = webDavJson.decodeFromString<WebDavHead>(text)
            fun invalid(reason: String): Nothing = throw WebDavFailure("WebDAV 增量文件损坏或版本不受支持", reason)
            with(head) {
                if (format != "copymanga-neo-webdav") invalid("invalid_format")
                if (version != WEB_DAV_LEGACY_VERSION) invalid("unsupported_version_$version")
                if (!revision.matches(idPattern)) invalid("invalid_revision")
                if (base != null && !base.matches(idPattern)) invalid("invalid_base_revision")
                if (snapshot != null && (!compacting || changes.isNotEmpty())) invalid("invalid_snapshot")
                if (receipts.any { (writer, token) -> !writer.matches(idPattern) || !token.matches(idPattern) }) {
                    invalid("invalid_receipts")
                }
            }
            head
        }
    }
}

@Serializable
internal data class WebDavBase(val format: String, val version: Int, val revision: String, val data: JsonObject,
    val encoding: String = "rows") {
    companion object {
        fun create(id: String, data: JsonObject) = WebDavBase("copymanga-neo-webdav-base", WEB_DAV_LEGACY_VERSION, id, data)
        fun decode(text: String, documents: WebDavDocuments, local: Boolean = false): WebDavBase {
            val name = if (local) "本地同步基线" else "基础快照"
            return decodeWebDavFile(text, name) {
                val wire = webDavJson.decodeFromString<WebDavBase>(text)
                fun invalid(reason: String): Nothing = throw WebDavFailure("WebDAV ${name}无效，请检查同步目录", reason)
                if (wire.format != "copymanga-neo-webdav-base") invalid("invalid_format")
                if (wire.version != WEB_DAV_LEGACY_VERSION) invalid("unsupported_version_${wire.version}")
                if (!wire.revision.matches(idPattern)) invalid("invalid_revision")
                when (wire.encoding) {
                    "rows" -> create(wire.revision, documents.normalize(wire.data))
                    "documents" -> create(wire.revision, documents.unpack(wire.data))
                    else -> invalid("unsupported_encoding")
                }
            }
        }
    }
}

internal data class WebDavLegacySnapshot(val revision: String, val etag: String?, val data: JsonObject)

internal fun checkedWebDavBody(body: String) = body.also {
    if (it.utf8Size() > UserDataRestore.MAX_ARCHIVE_BYTES) throw WebDavFailure("WebDAV 数据超过单文件 48 MiB 上限，请清理部分阅读数据后重试")
}

internal class WebDavRemote(
    private val settings: WebDavSettings, private val password: String, private val transport: WebDavTransport,
    private val documents: WebDavDocuments
) {
    suspend fun listDirectory(): List<WebDavEntry>? =
        transport.listDirectory(settings.directory, settings.username, password)

    suspend fun ensureCollection() = transport.ensureCollection(settings.directory, settings.username, password)

    suspend fun readDevice(writer: String, knownTag: String?): Pair<WebDavDeviceFile, String?>? {
        val filename = webDavDeviceFilename(writer)
        return when (val result = transport.read(settings.directory, settings.username, password, filename, knownTag, "device.json.gz")) {
            WebDavRead.Missing, WebDavRead.Unchanged -> null
            is WebDavRead.File -> WebDavDeviceFile.decode(result.bytes, writer, documents) to result.etag
        }
    }

    suspend fun publishDevice(file: WebDavDeviceFile): String? =
        transport.writeAtomic(
            settings.directory, settings.username, password,
            webDavDeviceFilename(file.writer), file.encode(documents), label = "device.json.gz"
        )

    /** Best-effort one-way read of a valid legacy v1 sync pair; corrupted legacy files never block v2 sync. */
    suspend fun readLegacyV1(): WebDavLegacySnapshot? {
        val index = when (val read = transport.read(settings.directory, settings.username, password,
            WebDavFile.LEGACY_INDEX.filename, null, WebDavFile.LEGACY_INDEX.filename)) {
            is WebDavRead.File -> read
            else -> return null
        }
        return try {
            val head = WebDavHead.decode(index.text())
            val base = head.base?.let { expected ->
                val baseRead = transport.read(settings.directory, settings.username, password,
                    WebDavFile.LEGACY_BASE.filename, null, WebDavFile.LEGACY_BASE.filename) as? WebDavRead.File
                    ?: return null
                WebDavBase.decode(baseRead.text(), documents).takeIf { it.revision == expected } ?: return null
            }
            val data = head.snapshot?.let(documents::unpack)
                ?: documents.normalize(WebDavRows.apply(base?.data ?: WebDavRows.empty, head.changes))
            WebDavLegacySnapshot(head.revision, index.etag, data)
        } catch (_: WebDavFailure) {
            null
        } catch (_: Exception) {
            null
        }
    }
}
