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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.utf8Size
import kotlin.time.TimeSource

internal class WebDavFailure(message: String, val reason: String? = null) : Exception(message)

internal const val WEB_DAV_VERSION = 1
private const val WEB_DAV_FOLDER = "CopyManga Neo"

internal enum class WebDavFile(val filename: String) {
    INDEX("copymanga-neo-sync-v${WEB_DAV_VERSION}.json"),
    BASE("copymanga-neo-base-v${WEB_DAV_VERSION}.json")
}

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
    data class File(val text: String, val etag: String?) : WebDavRead
}

internal fun strongWebDavTag(value: String?): String? = value?.takeIf {
    it.length in 2..1024 && it.first() == '"' && it.last() == '"' &&
        it.substring(1, it.lastIndex).none { char -> char == '"' || char <= ' ' || char.isISOControl() }
}

/** Platform clients disable redirects and have no site authentication or cookies installed. */
internal class WebDavTransport(
    private val diagnostics: (NetworkDiagnostic) -> Unit,
    private val client: () -> HttpClient
) {
    suspend fun ensureCollection(directory: String, user: String, password: String) = network("MKCOL", null) {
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

    suspend fun read(directory: String, user: String, password: String, knownTag: String?,
        file: WebDavFile = WebDavFile.INDEX): WebDavRead = network("GET", file) {
        client().prepareGet(webDavDirectory(directory) + file.filename) {
            if (user.isNotEmpty()) basicAuth(user, password)
            knownTag?.let { header(HttpHeaders.IfNoneMatch, it) }
            header(HttpHeaders.CacheControl, "no-cache")
        }.execute { response ->
            when (received(response)) {
                200 -> WebDavRead.File(
                    readBounded(response, UserDataRestore.MAX_ARCHIVE_BYTES).also { bytes = it.size }
                        .decodeToString(throwOnInvalidSequence = true),
                    strongWebDavTag(response.headers[HttpHeaders.ETag])
                )
                304 -> if (knownTag != null) WebDavRead.Unchanged else fail(304)
                404 -> WebDavRead.Missing
                else -> fail(response.status.value)
            }
        }
    }

    data class Write(val conflict: Boolean, val etag: String? = null)

    suspend fun write(directory: String, user: String, password: String, text: String, previousTag: String?,
        file: WebDavFile = WebDavFile.INDEX): Write = network("PUT", file, text.utf8Size().toInt()) {
        client().preparePut(webDavDirectory(directory) + file.filename) {
            if (user.isNotEmpty()) basicAuth(user, password)
            if (previousTag == null) header(HttpHeaders.IfNoneMatch, "*")
            else header(HttpHeaders.IfMatch, previousTag)
            contentType(ContentType.Application.Json)
            setBody(text)
        }.execute { response ->
            when (received(response)) {
                200, 201, 204 -> Write(false, strongWebDavTag(response.headers[HttpHeaders.ETag]))
                412 -> Write(true)
                else -> fail(response.status.value)
            }
        }
    }

    private fun fail(code: Int): Nothing = throw WebDavFailure(when (code) {
        401, 403 -> "WebDAV 认证或授权失败，请检查账号、应用密码和目录权限（HTTP $code）"
        404, 409 -> "无法访问 WebDAV 同步目录，请确认父目录存在且 CopyManga Neo 可作为文件夹使用（HTTP $code）"
        in 300..399 -> "WebDAV 地址发生重定向，请填写最终目录地址（HTTP $code）"
        423 -> "同步文件被锁定，请稍后重试"
        507 -> "WebDAV 空间不足"
        else -> "WebDAV 请求失败（HTTP $code）"
    }, "http_$code")

    private class Transfer(var bytes: Int?) {
        var status: Int? = null
        fun received(response: HttpResponse) = response.status.value.also { status = it }
    }

    private suspend fun <T> network(
        method: String, file: WebDavFile?, uploadBytes: Int? = null, request: suspend Transfer.() -> T
    ): T {
        val trace = currentCoroutineContext()[NetworkTrace]
        val id = nextDiagnosticId()
        val start = TimeSource.Monotonic.markNow()
        val transfer = Transfer(uploadBytes)
        // 仅使用协议定义的文件名。服务器地址、路径、ETag、请求头及正文均不进入日志。
        fun record(phase: String, failure: String? = null) {
            try {
                diagnostics(NetworkDiagnostic(
                    phase, method, host = "webdav", endpoint = "/" + file?.filename.orEmpty(),
                    mode = null, generation = null, status = transfer.status,
                    elapsedMillis = start.elapsedNow().inWholeMilliseconds, bytes = transfer.bytes,
                    failureKind = failure, outcomeUnknown = failure != null && method != "GET" && transfer.status == null,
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
            currentCoroutineContext().ensureActive()
            record("failure", "interrupted")
            throw WebDavFailure("WebDAV 连接已中断，请稍后重试", "interrupted")
        } catch (error: Exception) {
            val reason = (error as? WebDavFailure)?.reason ?: error::class.simpleName ?: "transport"
            record("failure", reason)
            if (error is WebDavFailure) throw error
            throw WebDavFailure("WebDAV 传输失败，请检查地址、网络或服务器响应", reason)
        }
    }
}
