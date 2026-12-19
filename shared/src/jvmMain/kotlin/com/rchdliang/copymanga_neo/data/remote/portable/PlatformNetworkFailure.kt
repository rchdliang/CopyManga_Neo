package com.rchdliang.copymanga_neo.data.remote.portable

import java.io.EOFException
import java.net.*
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException

internal actual fun platformNetworkFailure(error: Throwable): NetworkFailure? = when (error) {
    is CertificateException, is CertPathValidatorException, is SSLPeerUnverifiedException -> NetworkFailure.CERTIFICATE
    is SSLException -> NetworkFailure.TLS
    is UnknownHostException, is java.nio.channels.UnresolvedAddressException -> NetworkFailure.DNS
    is SocketTimeoutException -> NetworkFailure.TIMEOUT
    is NoRouteToHostException, is PortUnreachableException -> NetworkFailure.UNREACHABLE
    is ConnectException -> when {
        error.message.orEmpty().contains("refused", ignoreCase = true) -> NetworkFailure.REFUSED
        error.message.orEmpty().contains("timed out", ignoreCase = true) -> NetworkFailure.TIMEOUT
        else -> NetworkFailure.CONNECT
    }
    is SocketException, is EOFException -> NetworkFailure.INTERRUPTED
    else -> when (error::class.qualifiedName) {
        "okhttp3.internal.http2.StreamResetException",
        "okhttp3.internal.http2.ConnectionShutdownException" -> NetworkFailure.INTERRUPTED
        else -> null
    }
}
