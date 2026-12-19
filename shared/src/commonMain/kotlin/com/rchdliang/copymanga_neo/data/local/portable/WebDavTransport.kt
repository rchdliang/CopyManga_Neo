package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.data.backup.UserDataRestore
import com.rchdliang.copymanga_neo.data.remote.portable.NetworkDiagnostic
import com.rchdliang.copymanga_neo.data.remote.portable.NetworkTrace
import com.rchdliang.copymanga_neo.data.remote.portable.nextDiagnosticId
import com.rchdliang.copymanga_neo.data.remote.portable.readBounded
import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.charsets.Charsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.uuid.Uuid
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

internal class WebDavFailure(message: String, val reason: String? = null) : Exception(message)

internal const val WEB_DAV_LEGACY_VERSION = 1
internal const val WEB_DAV_VERSION = 2
private const val WEB_DAV_FOLDER = "CopyManga Neo"

internal enum class WebDavFile(val filename: String) {
    LEGACY_INDEX("copymanga-neo-sync-v${WEB_DAV_LEGACY_VERSION}.json"),
    LEGACY_BASE("copymanga-neo-base-v${WEB_DAV_LEGACY_VERSION}.json")
}

internal fun webDavDeviceFilename(writer: String) = "copymanga-neo-device-$writer.json.gz"

internal fun webDavDirectory(input: String): String {
    val text = input.trim()
    val url = try {
        require(text.matches(Regex("https?://[^/?#\\s]+(?:/[^?#]*)?", RegexOption.IGNORE_CASE)))
        require(text.length <= 4096 && text.none { it.isISOControl() || it == '\\' })
        Url(text).also { require(it.user == null && it.password == null && it.host.isNotBlank() && it.port in 1..65535) }
    } catch (_: Exception) {
        throw WebDavFailure("请填写完整的 HTTP 或 HTTPS 目录地址，账号和密码请分别填写")
    }
    return url.toString().trimEnd('/') + "/"
}

internal fun webDavSyncDirectory(input: String): String {
    val parent = webDavDirectory(input)
    val lastSegment = Url(parent).encodedPath.trimEnd('/').substringAfterLast('/').decodeURLPart()
    return if (lastSegment == WEB_DAV_FOLDER) parent else parent + WEB_DAV_FOLDER.encodeURLPathPart() + "/"
}

internal sealed interface WebDavRead {
    data object Missing : WebDavRead
    data object Unchanged : WebDavRead
    class File(val bytes: ByteArray, val etag: String?) : WebDavRead {
        fun text(): String = bytes.decodeToString(throwOnInvalidSequence = true)
    }
}

internal data class WebDavEntry(val name: String, val etag: String?)

private const val PROPFIND_BODY =
    """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:getetag/><d:resourcetype/></d:prop></d:propfind>"""

internal fun strongWebDavTag(value: String?): String? = value?.takeIf {
    it.length in 2..1024 && it.first() == '"' && it.last() == '"' &&
        it.substring(1, it.lastIndex).none { char -> char == '"' || char <= ' ' || char.isISOControl() }
}

/** Platform clients disable redirects and have no site authentication or cookies installed. */
internal class WebDavTransport(
    private val diagnostics: (NetworkDiagnostic) -> Unit,
    private val publicationTimeoutMillis: Long = 90_000,
    private val client: () -> HttpClient
) {
    suspend fun ensureCollection(directory: String, user: String, password: String) = network("MKCOL", "") {
        client().prepareRequest(directory) {
            method = HttpMethod("MKCOL")
            if (user.isNotEmpty()) basicAuth(user, password)
        }.execute { response ->
            // RFC 4918: a collection that already exists returns 405, including a concurrent create.
            when (received(response)) {
                200, 201, 204, 405 -> Unit
                else -> fail(response.status.value)
            }
        }
    }

    /** Returns null when the sync collection does not exist yet (HTTP 404). */
    suspend fun listDirectory(directory: String, user: String, password: String): List<WebDavEntry>? {
        val normalized = webDavDirectory(directory)
        return network("PROPFIND", "") {
            client().prepareRequest(normalized) {
                method = HttpMethod("PROPFIND")
                if (user.isNotEmpty()) basicAuth(user, password)
                header("Depth", "1")
                contentType(ContentType.Application.Xml.withCharset(Charsets.UTF_8))
                setBody(PROPFIND_BODY)
            }.execute { response ->
                when (received(response)) {
                    207 -> {
                        val xml = readBounded(response, UserDataRestore.MAX_ARCHIVE_BYTES)
                            .also { bytes = it.size }
                            .decodeToString(throwOnInvalidSequence = true)
                        parseWebDavPropfind(xml, normalized)
                    }
                    404 -> null
                    else -> fail(response.status.value)
                }
            }
        }
    }

    suspend fun read(directory: String, user: String, password: String, filename: String, knownTag: String? = null,
        label: String = filename): WebDavRead =
        readResource(webDavDirectory(directory) + filename, user, password, knownTag, label)

    private suspend fun readResource(url: String, user: String, password: String, knownTag: String?,
        label: String): WebDavRead = network("GET", label) {
        client().prepareGet(url) {
            if (user.isNotEmpty()) basicAuth(user, password)
            knownTag?.let { header(HttpHeaders.IfNoneMatch, it) }
            header(HttpHeaders.CacheControl, "no-cache")
        }.execute { response ->
            when (received(response)) {
                200 -> WebDavRead.File(
                    readBounded(response, UserDataRestore.MAX_ARCHIVE_BYTES).also { bytes = it.size }
                        ,
                    strongWebDavTag(response.headers[HttpHeaders.ETag])
                )
                304 -> if (knownTag != null) WebDavRead.Unchanged else fail(304)
                404 -> WebDavRead.Missing
                else -> fail(response.status.value)
            }
        }
    }

    // All operations on this transport are serialized by the sync/restore mutex.
    private var verifiedTarget: Pair<String, String>? = null

    private data class PublishResult(val etag: String?)

    suspend fun writeAtomic(
        directory: String,
        user: String,
        password: String,
        filename: String,
        payload: ByteArray,
        contentType: ContentType = ContentType.Application.GZip,
        label: String = "device.json.gz"
    ): String? {
        currentCoroutineContext().ensureActive()
        val publisher = Publisher(webDavDirectory(directory), user, password)
        val target = directory to user
        if (verifiedTarget != target) {
            publisher.checkMoveSupport()
            verifiedTarget = target
        }
        currentCoroutineContext().ensureActive()
        // Keep the mutex and trace until this one publication finishes. Never shield the polling loop.
        return withContext(NonCancellable) {
            val result = withTimeoutOrNull(publicationTimeoutMillis.milliseconds) {
                PublishResult(publisher.publish(filename, label, payload, contentType))
            } ?: throw WebDavFailure("WebDAV 发布超时，下次同步将重新核对云端状态", "publish_timeout")
            result.etag
        }
    }

    private inner class Publisher(val directory: String, val user: String, val password: String) {
        private fun HttpRequestBuilder.authenticate() {
            if (user.isNotEmpty()) basicAuth(user, password)
        }

        // Never put the random name, destination URL or entity tags in a diagnostic.
        private inner class Temporary(val label: String) {
            val name = "copymanga-neo-${Uuid.random().toHexString()}.tmp"
            var cleanup = false

            suspend fun upload(payload: ByteArray, contentType: ContentType): String? {
                network("PUT", label, payload.size) {
                    cleanup = true
                    client().preparePut(directory + name) {
                        authenticate()
                        header(HttpHeaders.IfNoneMatch, "*")
                        contentType(contentType)
                        setBody(payload)
                    }.execute { response ->
                        when (received(response)) {
                            200, 201, 204 -> Unit
                            412 -> {
                                cleanup = false
                                throw WebDavFailure("WebDAV 临时文件冲突，请重试", "stage_exists")
                            }
                            else -> fail(response.status.value)
                        }
                    }
                }
                // A successful PUT alone does not prove that the server stored all the bytes.
                val staged = fetch(name, label)
                if (!staged.bytes.contentEquals(payload)) throw WebDavFailure("WebDAV 临时文件校验失败，未替换原文件", "stage_mismatch")
                return staged.etag
            }

            suspend fun move(destination: String): Unit =
                network("MOVE", label) {
                    val url = directory + destination
                    client().prepareRequest(directory + name) {
                        method = HttpMethod("MOVE")
                        authenticate()
                        header("Destination", url)
                        header("Overwrite", "T")
                    }.execute { response ->
                        when (received(response)) {
                            200, 201, 204 -> cleanup = false
                            400, 405, 501 -> unsupported()
                            else -> fail(response.status.value)
                        }
                    }
                }

            suspend fun discard() {
                if (!cleanup) return
                // Only this attempt's random resource, never either public file or another writer's upload.
                withContext(NonCancellable) {
                    withTimeoutOrNull(3_000) {
                        try {
                            network("DELETE", label) {
                                client().prepareDelete(directory + name) { authenticate() }.execute { response ->
                                    if (received(response) !in listOf(200, 204, 404)) fail(response.status.value)
                                }
                            }
                        } catch (_: WebDavFailure) { /* already logged; preserve the publication outcome */ }
                    }
                }
            }
        }

        private fun unsupported(): Nothing = throw WebDavFailure(
            "WebDAV 服务器不支持安全的临时文件 MOVE 替换，已停止写入以免损坏同步数据", "unsafe_move"
        )

        // Verify atomic staging + overwrite MOVE on disposable resources before publishing real device files.
        suspend fun checkMoveSupport() {
            val source = Temporary("probe.tmp")
            val target = Temporary("probe.tmp")
            try {
                val first = byteArrayOf('1'.code.toByte())
                val second = byteArrayOf('2'.code.toByte(), '2'.code.toByte())
                source.upload(first, ContentType.Application.OctetStream)
                target.upload(second, ContentType.Application.OctetStream)
                source.move(target.name)
                if (!fetch(target.name, target.label).bytes.contentEquals(first)) unsupported()
            } finally {
                source.discard()
                target.discard()
            }
        }

        suspend fun publish(filename: String, label: String, payload: ByteArray, contentType: ContentType): String? {
            val stage = Temporary("$label.tmp")
            try {
                val sourceTag = stage.upload(payload, contentType)
                stage.move(filename)
                if (sourceTag == null) return null
                return when (val result = read(directory, user, password, filename, sourceTag, label)) {
                    WebDavRead.Unchanged -> sourceTag
                    is WebDavRead.File -> result.etag.takeIf { result.bytes.contentEquals(payload) }
                    WebDavRead.Missing -> throw WebDavFailure("WebDAV 发布后文件缺失", "published_missing")
                }
            } finally {
                stage.discard()
            }
        }

        private suspend fun fetch(name: String, label: String) =
            readResource(directory + name, user, password, null, label) as? WebDavRead.File
                ?: throw WebDavFailure("WebDAV 临时文件缺失，未替换原文件", "stage_missing")
    }

    private fun fail(code: Int): Nothing = throw WebDavFailure(when (code) {
        401, 403 -> "WebDAV 认证或授权失败，请检查账号、应用密码和目录权限（HTTP $code）"
        404, 409 -> "无法访问 WebDAV 同步目录，请确认父目录存在且 CopyManga Neo 可作为文件夹使用（HTTP $code）"
        in 300..399 -> "WebDAV 地址发生重定向，请填写最终目录地址（HTTP $code）"
        423 -> "同步文件被锁定，请稍后重试"
        507 -> "WebDAV 空间不足"
        else -> "WebDAV 请求失败（HTTP $code）"
    }, "http_$code")

    fun lifecycle(event: String, trace: NetworkTrace?) {
        try {
            diagnostics(NetworkDiagnostic(
                phase = "lifecycle", method = "SYNC", host = "webdav", endpoint = "/",
                mode = null, generation = null, source = "webdav", trigger = event,
                operationId = trace?.operationId
            ))
        } catch (_: Exception) { /* diagnostics are best effort */ }
    }

    private class Transfer(var bytes: Int?) {
        var status: Int? = null
        fun received(response: HttpResponse) = response.status.value.also { status = it }
    }

    private suspend fun <T> network(
        method: String, label: String, uploadBytes: Int? = null, request: suspend Transfer.() -> T
    ): T {
        val trace = currentCoroutineContext()[NetworkTrace]
        val id = nextDiagnosticId()
        val start = TimeSource.Monotonic.markNow()
        val transfer = Transfer(uploadBytes)
        // 仅使用协议定义的文件名。服务器地址、路径、ETag、请求头及正文均不进入日志。
        fun record(phase: String, failure: String? = null) {
            try {
                diagnostics(NetworkDiagnostic(
                    phase, method, host = "webdav", endpoint = "/$label",
                    mode = null, generation = null, status = transfer.status,
                    elapsedMillis = start.elapsedNow().inWholeMilliseconds, bytes = transfer.bytes,
                    failureKind = failure,
                    outcomeUnknown = failure != null && method != "GET" && (transfer.status ?: 500) >= 500,
                    requestId = id, operationId = trace?.operationId ?: id, source = "webdav", trigger = trace?.trigger
                ))
            } catch (_: Exception) {
                // 日志异常不能改变网络请求的结果，尤其不能让已成功的 PUT 被重试。
            }
        }
        record("request")
        return try {
            transfer.request().also { record("response") }
        } catch (cancel: CancellationException) {
            record("failure", if (cancel is kotlinx.coroutines.TimeoutCancellationException) "timeout" else "cancelled")
            currentCoroutineContext().ensureActive()
            throw WebDavFailure("WebDAV 连接已中断，请稍后重试", "interrupted")
        } catch (error: Exception) {
            val failure = com.rchdliang.copymanga_neo.data.remote.portable.networkFailure(error)
            val reason = (error as? WebDavFailure)?.reason ?: failure?.kind ?: "transport"
            record("failure", reason)
            if (error is WebDavFailure) throw error
            throw WebDavFailure(failure?.let { "WebDAV ${it.description}" } ?: "WebDAV 传输失败，请检查地址、网络或服务器响应", reason)
        }
    }
}

private val davResponseRegex = Regex("<(?:[A-Za-z0-9_.-]+:)?response\\b[^>]*>([\\s\\S]*?)</(?:[A-Za-z0-9_.-]+:)?response>",
    RegexOption.IGNORE_CASE)
private val davHrefRegex = Regex("<(?:[A-Za-z0-9_.-]+:)?href\\b[^>]*>([\\s\\S]*?)</(?:[A-Za-z0-9_.-]+:)?href>",
    RegexOption.IGNORE_CASE)
private val davEtagRegex = Regex("<(?:[A-Za-z0-9_.-]+:)?getetag\\b[^>]*>([\\s\\S]*?)</(?:[A-Za-z0-9_.-]+:)?getetag>",
    RegexOption.IGNORE_CASE)
private val davCollectionRegex = Regex("<(?:[A-Za-z0-9_.-]+:)?collection\\b", RegexOption.IGNORE_CASE)

internal fun parseWebDavPropfind(xml: String, directoryUrl: String): List<WebDavEntry> {
    val baseSegments = decodedPathSegments(Url(directoryUrl).encodedPath)
    val entries = linkedMapOf<String, WebDavEntry>()
    for (match in davResponseRegex.findAll(xml)) {
        val block = match.groupValues[1]
        if (davCollectionRegex.containsMatchIn(block)) continue
        val rawHref = davHrefRegex.find(block)?.groupValues?.get(1)?.trim()?.let(::decodeXmlEntities) ?: continue
        val hrefSegments = decodedPathSegments(extractHrefPath(rawHref))
        if (hrefSegments.size != baseSegments.size + 1) continue
        if (hrefSegments.subList(0, baseSegments.size) != baseSegments) continue
        val name = hrefSegments.last()
        if (name.isEmpty()) continue
        val etag = davEtagRegex.find(block)?.groupValues?.get(1)?.trim()?.let(::decodeXmlEntities)?.let(::strongWebDavTag)
        entries[name] = WebDavEntry(name, etag)
    }
    return entries.values.toList()
}

private fun extractHrefPath(href: String): String {
    val trimmed = href.trim()
    if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        return try { Url(trimmed).encodedPath } catch (_: Exception) { "" }
    }
    return trimmed.substringBefore('?').substringBefore('#')
}

private fun decodedPathSegments(path: String): List<String> = path
    .trim('/')
    .split('/')
    .filter { it.isNotEmpty() }
    .map { segment -> try { segment.decodeURLPart() } catch (_: Exception) { segment } }

private fun decodeXmlEntities(value: String): String = value
    .replace("&quot;", "\"")
    .replace("&apos;", "'")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&amp;", "&")
