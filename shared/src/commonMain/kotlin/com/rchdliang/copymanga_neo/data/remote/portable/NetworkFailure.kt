package com.rchdliang.copymanga_neo.data.remote.portable

import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import kotlinx.coroutines.TimeoutCancellationException

/** Only fixed labels and numeric codes may leave the transport. Never log raw exceptions or URLs. */
internal enum class NetworkFailure(val kind: String, val description: String) {
    CERTIFICATE("certificate", "服务器证书验证失败，请检查系统时间和代理证书"),
    TLS("tls_handshake", "TLS 握手失败，请检查代理和服务器证书"),
    DNS("dns", "域名解析失败，请检查网络或 DNS 设置"),
    TIMEOUT("timeout", "连接超时，请稍后重试"),
    REFUSED("connection_refused", "连接被拒绝，请检查代理地址和端口"),
    UNREACHABLE("unreachable", "网络不可达，请检查网络和代理设置"),
    INTERRUPTED("connection_interrupted", "连接中断，请稍后重试"),
    CONNECT("connect", "无法建立连接，请检查网络或代理设置"),
    READ("response_read", "无法读取服务器响应"),
    OTHER("transport", "网络请求失败，请检查网络或代理设置")
}

internal expect fun platformNetworkFailure(error: Throwable): NetworkFailure?

internal fun networkFailure(error: Throwable): NetworkFailure? {
    var cause: Throwable? = error
    var fallback: NetworkFailure? = null
    repeat(12) {
        val current = cause ?: return fallback
        val kind = when (current) {
            is PortableTransportException -> current.failure
            is TimeoutCancellationException, is HttpRequestTimeoutException,
            is ConnectTimeoutException, is SocketTimeoutException -> NetworkFailure.TIMEOUT
            else -> platformNetworkFailure(current)
        }
        when (kind) {
            null -> Unit
            NetworkFailure.TLS, NetworkFailure.CONNECT, NetworkFailure.INTERRUPTED -> if (fallback == null) fallback = kind
            else -> return kind
        }
        cause = current.cause
    }
    return fallback
}

internal fun httpFailureMessage(status: Int): String {
    val reason = when (status) {
        in 300..399 -> "已停止重定向"
        400 -> "请求参数错误"
        401 -> "登录已失效，请重新登录"
        403 -> "服务器拒绝访问"
        404 -> "未找到请求的内容"
        407 -> "代理需要身份验证"
        408, 504 -> "请求超时"
        429 -> "请求过于频繁，请稍后重试"
        502 -> "网关错误"
        503 -> "服务暂时不可用"
        in 500..599 -> "服务器错误"
        else -> "请求失败"
    }
    return "$reason（HTTP $status）"
}

internal class HttpFailure(val status: Int) : Exception(httpFailureMessage(status))

internal fun networkErrorMessage(error: Throwable?): String? = when (error) {
    null -> null
    is HttpFailure -> httpFailureMessage(error.status)
    is coil3.network.HttpException -> httpFailureMessage(error.response.code)
    is ApiException -> when {
        error.httpStatus !in 200..299 && error.httpStatus == error.status -> httpFailureMessage(error.status)
        error.httpStatus !in 200..299 -> "${httpFailureMessage(error.httpStatus)}，业务码 ${error.status}"
        else -> "请求失败（业务码 ${error.status}）"
    }
    else -> networkFailure(error)?.description
}
