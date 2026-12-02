package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.data.backup.UserDataRestore
import com.rchdliang.copymanga_neo.domain.repository.WebDavSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okio.utf8Size

private val idPattern = Regex("[0-9a-f]{32}")
internal fun validateWebDavReceipts(receipts: Map<String, String>) {
    require(receipts.all { (writer, token) -> writer.matches(idPattern) && token.matches(idPattern) })
}

@Serializable
internal data class WebDavHead(
    val format: String, val version: Int, val revision: String, val base: String?,
    val changes: JsonObject, val receipts: Map<String, String>, val compacting: Boolean,
    val snapshot: JsonObject? = null
) {
    fun encode() = checkedWebDavBody(Json.encodeToString(this))

    companion object {
        fun create(revision: String, base: String?, changes: JsonObject, receipts: Map<String, String>, seed: Boolean): WebDavHead {
            val recordCount = changes.values.sumOf { section ->
                (section as JsonObject).values.sumOf { group -> (group as JsonObject).size }
            }
            val compact = changes.isNotEmpty() && (seed || recordCount >= 256 ||
                changes.toString().utf8Size() >= 128 * 1024)
            return WebDavHead("copymanga-neo-webdav", WEB_DAV_VERSION, revision, base, changes, receipts, compact)
        }

        fun decode(text: String): WebDavHead = try {
            webDavJson.decodeFromString<WebDavHead>(text).also {
                require(it.format == "copymanga-neo-webdav" && it.version == WEB_DAV_VERSION && it.revision.matches(idPattern))
                require(it.base == null || it.base.matches(idPattern))
                require(it.snapshot == null || it.compacting && it.changes.isEmpty())
                validateWebDavReceipts(it.receipts)
            }
        } catch (_: Exception) {
            throw WebDavFailure("WebDAV 增量文件损坏或版本不受支持")
        }
    }
}

@Serializable
internal data class WebDavBase(val format: String, val version: Int, val revision: String, val data: JsonObject,
    val encoding: String = "rows") {
    fun prepare(documents: WebDavDocuments): PreparedWebDavBase {
        val packed = documents.pack(data)
        return PreparedWebDavBase(this, packed, checkedWebDavBody(Json.encodeToString(copy(data = packed, encoding = "documents"))))
    }

    companion object {
        fun create(id: String, data: JsonObject) = WebDavBase("copymanga-neo-webdav-base", WEB_DAV_VERSION, id, data)
        fun decode(text: String, documents: WebDavDocuments): WebDavBase = try {
            webDavJson.decodeFromString<WebDavBase>(text).let { wire ->
                require(wire.format == "copymanga-neo-webdav-base" && wire.version == WEB_DAV_VERSION && wire.revision.matches(idPattern))
                when (wire.encoding) {
                    "rows" -> wire.also { documents.validate(it.data) }
                    "documents" -> create(wire.revision, documents.unpack(wire.data))
                    else -> error("未知快照编码")
                }
            }
        } catch (_: Exception) {
            throw WebDavFailure("WebDAV 基础快照无效，请检查同步目录")
        }
    }
}

internal data class PreparedWebDavBase(val base: WebDavBase, val packed: JsonObject, val body: String)

internal data class WebDavView(val head: WebDavHead, val tag: String?, val base: WebDavBase?, val data: JsonObject)
internal class WebDavRevisionChanged : Exception()

internal fun checkedWebDavBody(body: String) = body.also {
    if (it.utf8Size() > UserDataRestore.MAX_ARCHIVE_BYTES) throw WebDavFailure("WebDAV 数据超过单文件 48 MiB 上限，请清理部分阅读数据后重试")
}

internal class WebDavRemote(
    private val settings: WebDavSettings, private val password: String, private val transport: WebDavTransport,
    private val documents: WebDavDocuments
) {
    fun requireTag(tag: String?): String = strongWebDavTag(tag)
        ?: throw WebDavFailure("服务器未提供强 ETag，无法安全更新同步文件。网页版需允许读取 ETag 响应头")

    suspend fun get(file: WebDavFile, tag: String? = null) =
        transport.read(settings.directory, settings.username, password, tag, file)

    suspend fun ensureCollection() = transport.ensureCollection(settings.directory, settings.username, password)

    suspend fun putHead(body: String, previous: String?): WebDavTransport.Write =
        transport.write(settings.directory, settings.username, password, body, previous)

    suspend fun read(known: WebDavView?, prepared: PreparedWebDavBase? = null): WebDavView? {
        val read = get(WebDavFile.INDEX, known?.tag)
        val head: WebDavHead
        val tag: String?
        when (read) {
            WebDavRead.Missing -> return null
            WebDavRead.Unchanged -> {
                val current = requireNotNull(known)
                if (!current.head.compacting) return current
                head = current.head
                tag = current.tag
            }
            is WebDavRead.File -> {
                head = WebDavHead.decode(read.text)
                tag = read.etag
            }
        }
        if (head.compacting) return compact(head, requireTag(tag), prepared?.takeIf { it.base.revision == head.revision })
        val base = when (head.base) {
            null -> null
            known?.base?.revision -> known.base
            known?.head?.revision -> WebDavBase.create(head.base, known.data)
            else -> {
                val file = get(WebDavFile.BASE) as? WebDavRead.File ?: throw WebDavFailure("WebDAV 基础快照缺失")
                WebDavBase.decode(file.text, documents).also { if (it.revision != head.base) throw WebDavRevisionChanged() }
            }
        }
        val data = materialize(base, head)
        return WebDavView(head, tag, base, data)
    }

    private fun materialize(base: WebDavBase?, head: WebDavHead): JsonObject = try {
        head.snapshot?.let(documents::unpack)
            ?: WebDavRows.apply(base?.data ?: WebDavRows.empty, head.changes).also(documents::validate)
    } catch (_: Exception) {
        throw WebDavFailure("WebDAV 记录变更无效，已保留本地数据")
    }

    /** A pending head is the commit point. Any client can finish this rotation after a crash.
     * Both fixed resources are CAS-written, so a slow helper cannot replace a newer snapshot. */
    private suspend fun compact(head: WebDavHead, headTag: String, prepared: PreparedWebDavBase?): WebDavView {
        val file = get(WebDavFile.BASE) as? WebDavRead.File
        val previous = file?.let { WebDavBase.decode(it.text, documents) }
        val base = when (previous?.revision) {
            head.revision -> requireNotNull(previous)
            head.base -> {
                val next = prepared ?: WebDavBase.create(head.revision, materialize(previous, head)).prepare(documents)
                val write = transport.write(settings.directory, settings.username, password,
                    next.body, file?.let { requireTag(it.etag) }, WebDavFile.BASE)
                if (write.conflict) throw WebDavRevisionChanged()
                next.base
            }
            else -> throw WebDavRevisionChanged()
        }
        val compacted = head.copy(base = base.revision, changes = JsonObject(emptyMap()), compacting = false, snapshot = null)
        val result = putHead(compacted.encode(), headTag)
        if (result.conflict) throw WebDavRevisionChanged()
        return WebDavView(compacted, result.etag, base, base.data)
    }
}
