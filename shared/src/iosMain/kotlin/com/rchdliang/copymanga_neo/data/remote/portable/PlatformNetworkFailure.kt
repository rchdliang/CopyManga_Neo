package com.rchdliang.copymanga_neo.data.remote.portable

import io.ktor.client.engine.darwin.DarwinHttpRequestException
import platform.Foundation.NSURLErrorDomain

internal actual fun platformNetworkFailure(error: Throwable): NetworkFailure? {
    val native = (error as? DarwinHttpRequestException)?.origin ?: return null
    if (native.domain != NSURLErrorDomain) return null
    return when (native.code.toInt()) {
        -1001 -> NetworkFailure.TIMEOUT
        -1003, -1006 -> NetworkFailure.DNS
        -1004 -> NetworkFailure.CONNECT
        -1005 -> NetworkFailure.INTERRUPTED
        -1009 -> NetworkFailure.UNREACHABLE
        -1200 -> NetworkFailure.TLS
        in -1206..-1201 -> NetworkFailure.CERTIFICATE
        else -> null
    }
}
