package com.rchdliang.copymanga_neo.data.remote.portable

import com.rchdliang.copymanga_neo.data.local.portable.KtorNetworkDiagnostics
import com.rchdliang.copymanga_neo.domain.model.NetworkSettings
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import com.rchdliang.copymanga_neo.multiplatform.ui.components.userFacingError
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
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

    @Test fun appProbesBothHostsWithPublicVersionQuery() = kotlinx.coroutines.runBlocking {
        val http = HttpClient(MockEngine { request ->
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("/api/v3/system/appVersion/last", request.url.encodedPath)
            assertEquals("3", request.url.parameters["platform"])
            assertNull(request.headers["Authorization"])
            assertNull(request.headers["Cookie"])
            respond("""{"code":200,"results":{"android":{"version":"3.1.2"}}}""")
        })
        try {
            val settings = NetworkSettings(requestMode = RequestMode.OFFICIAL_APP)
            val probes = KtorNetworkDiagnostics({ http }, PortableRiskControlGate()) { true }.probe(settings)
            assertEquals(listOf(settings.officialApp.apiHost, settings.officialApp.loginHost), probes.map { it.host })
            assertTrue(probes.all { it.status == 200 && it.latencyMillis != null })
        } finally { http.close() }
    }

    @Test fun webProbesCheckApiResultsAndWebsiteSeparately() = kotlinx.coroutines.runBlocking {
        val http = HttpClient(MockEngine { request ->
            assertEquals(HttpMethod.Get, request.method)
            if (request.url.host == "www.example") {
                assertEquals("/", request.url.encodedPath)
                respond("<html></html>", headers = headersOf(HttpHeaders.ContentType, "text/html"))
            } else {
                assertEquals("/api/v3/system/network21", request.url.encodedPath)
                assertEquals("1", request.url.parameters["platform"])
                when (request.url.host) {
                    "api.example" -> respond("""{"code":200,"results":{"api":[["api.example"]]}}""")
                    "login.example" -> respond("""{"code":400}""")
                    else -> respond("<html>error</html>")
                }
            }
        })
        try {
            val settings = NetworkSettings(requestMode = RequestMode.WEB, apiHost = "api.example",
                wwwHost = "www.example", loginHost = "login.example", routes = listOf(listOf("api.example", "bad.example")))
            val probes = KtorNetworkDiagnostics({ http }, PortableRiskControlGate()) { false }.probe(settings)
            assertEquals(4, probes.size)
            assertEquals(setOf("api.example", "www.example"), probes.filter { it.latencyMillis != null }.map { it.host }.toSet())
            assertContains(probes.single { it.host == "login.example" }.error.orEmpty(), "400")
        } finally { http.close() }
    }

    @Test fun networkTestReportsDnsAndHttpFailures() = kotlinx.coroutines.runBlocking {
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
            assertNull(reachable.latencyMillis)
            assertEquals("HTTP 403", reachable.error)
            assertTrue(events.any { it.failureKind == "dns" })
        } finally { http.close() }
    }
}
