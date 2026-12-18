package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.data.backup.UserDataRestore
import com.rchdliang.copymanga_neo.domain.repository.WebDavSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okio.utf8Size

private val idPattern = Regex("[0-9a-f]{32}")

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

        fun decode(text: String): WebDavHead = decodeWebDavFile(text, "增量文件") {
            val head = webDavJson.decodeFromString<WebDavHead>(text)
            fun invalid(reason: String): Nothing = throw WebDavFailure("WebDAV 增量文件损坏或版本不受支持", reason)
            with(head) {
                if (format != "copymanga-neo-webdav") invalid("invalid_format")
                if (version != WEB_DAV_VERSION) invalid("unsupported_version_$version")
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
    fun prepare(documents: WebDavDocuments): PreparedWebDavBase {
        val packed = documents.pack(data)
        return PreparedWebDavBase(this, packed, checkedWebDavBody(Json.encodeToString(copy(data = packed, encoding = "documents"))))
    }

    companion object {
        fun create(id: String, data: JsonObject) = WebDavBase("copymanga-neo-webdav-base", WEB_DAV_VERSION, id, data)
        fun decode(text: String, documents: WebDavDocuments, local: Boolean = false): WebDavBase {
            val name = if (local) "本地同步基线" else "基础快照"
            return decodeWebDavFile(text, name) {
                val wire = webDavJson.decodeFromString<WebDavBase>(text)
                fun invalid(reason: String): Nothing = throw WebDavFailure("WebDAV ${name}无效，请检查同步目录", reason)
                if (wire.format != "copymanga-neo-webdav-base") invalid("invalid_format")
                if (wire.version != WEB_DAV_VERSION) invalid("unsupported_version_${wire.version}")
                if (!wire.revision.matches(idPattern)) invalid("invalid_revision")
                when (wire.encoding) {
                    "rows" -> wire.also { documents.validate(it.data) }
                    "documents" -> create(wire.revision, documents.unpack(wire.data))
                    else -> invalid("unsupported_encoding")
                }
            }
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
        ?: throw WebDavFailure("服务器未提供强 ETag，无法安全更新同步文件")

    suspend fun get(file: WebDavFile, tag: String? = null) =
        transport.read(settings.directory, settings.username, password, tag, file)

    suspend fun ensureCollection() = transport.ensureCollection(settings.directory, settings.username, password)

    suspend fun putHead(body: String, previous: String?): WebDavTransport.Write =
        transport.write(settings.directory, settings.username, password, body, previous) { latest ->
            // A peer may have advanced the index between MOVE and readback. Its receipt proves
            // this revision committed, but its ETag must never be attached to our older view.
            val sent = WebDavHead.decode(body)
            val observed = WebDavHead.decode(latest)
            sent.receipts.any { (writer, token) -> token == sent.revision && observed.receipts[writer] == token }
        }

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
