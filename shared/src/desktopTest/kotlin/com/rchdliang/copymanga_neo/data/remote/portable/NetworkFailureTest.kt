package com.rchdliang.copymanga_neo.data.remote.portable

import com.rchdliang.copymanga_neo.data.local.portable.KtorNetworkDiagnostics
import com.rchdliang.copymanga_neo.domain.model.NetworkSettings
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import com.rchdliang.copymanga_neo.multiplatform.ui.components.userFacingError
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertPathValidatorException
import javax.net.ssl.SSLHandshakeException
import kotlin.test.*

class NetworkFailureTest {
    @Test fun transportRetainsReasonAndNeverExposesRawMessage() = runTest {
        val secret = "https://private.invalid?token=secret"
        val failures = listOf(
            UnknownHostException(secret) to "dns",
            ConnectException("Connection refused $secret") to "connection_refused",
            SocketTimeoutException(secret) to "timeout",
            SocketException(secret) to "connection_interrupted",
            SSLHandshakeException(secret) to "tls_handshake",
            SSLHandshakeException(secret).apply { initCause(CertPathValidatorException(secret)) } to "certificate"
        )
        for ((exception, kind) in failures) {
            val events = mutableListOf<NetworkDiagnostic>()
            val state = PortableNetworkState(NetworkSnapshot(settings = NetworkSettings(requestMode = RequestMode.WEB)))
            val client = CopyMangaClient(HttpClient(MockEngine { throw exception }), state, diagnostics = events::add)
            try {
                val error = assertFailsWith<PortableTransportException> { client.execute(ApiRequest("/api/v3/books")) }
                assertEquals(listOf("request", "failure"), events.map { it.phase })
                assertEquals(kind, events.last().failureKind)
                assertEquals(events.first().requestId, events.last().requestId)
                assertEquals(error.failure.description, userFacingError(error, "fallback"))
                assertFalse("secret" in events.toString() + error.message)
            } finally { client.close() }
        }
    }

    @Test fun reportsBothCodesAndSanitizesUntrustedServerText() = runTest {
        val events = mutableListOf<NetworkDiagnostic>()
        val state = PortableNetworkState(NetworkSnapshot(settings = NetworkSettings(requestMode = RequestMode.WEB)))
        val client = CopyMangaClient(HttpClient(MockEngine {
            respond("""{"code":9001,"message":"secret"}""", HttpStatusCode.BadGateway)
        }), state, diagnostics = events::add)
        try {
            val error = assertFailsWith<ApiException> { client.execute(ApiRequest("/api/v3/books")) }
            val text = userFacingError(error, "fallback")
            assertContains(text, "HTTP 502")
            assertContains(text, "9001")
            assertEquals(502, events.last().status)
            assertEquals(9001, events.last().businessCode)
            assertFalse("secret" in events.toString() + text)
        } finally { client.close() }
    }

    @Test fun networkTestReportsDnsFailureAndHttpReachability() = kotlinx.coroutines.runBlocking {
        val events = mutableListOf<NetworkDiagnostic>()
        val http = HttpClient(MockEngine { request ->
            if (request.url.host == "dns.example") throw UnknownHostException("secret")
            respond("", HttpStatusCode.Forbidden)
        })
        try {
            val probes = KtorNetworkDiagnostics({ http }, PortableRiskControlGate(), events::add) { false }
                .probe(NetworkSettings(requestMode = RequestMode.WEB, apiHost = "dns.example", wwwHost = "other.example"))
            assertContains(probes.first { it.host == "dns.example" }.error.orEmpty(), "DNS")
            val reachable = probes.first { it.host == "other.example" }
            assertEquals(403, reachable.status)
            assertNotNull(reachable.latencyMillis)
            assertTrue(events.any { it.failureKind == "dns" })
        } finally { http.close() }
    }
}
