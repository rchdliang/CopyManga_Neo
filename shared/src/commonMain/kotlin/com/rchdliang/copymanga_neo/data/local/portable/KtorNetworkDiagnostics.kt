package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.util.bestEffort

import com.rchdliang.copymanga_neo.data.remote.portable.*
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.repository.RiskControlException
import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.utils.io.*
import kotlinx.coroutines.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.*
import kotlin.time.TimeSource

class KtorNetworkDiagnostics(
    private val clientFactory: (NetworkSettings) -> HttpClient,
    private val risk: PortableRiskControlGate,
    private val diagnostics: (NetworkDiagnostic) -> Unit = {},
    private val hasTapString: () -> Boolean
) : NetworkDiagnostics {
    override suspend fun discovery(settings: NetworkSettings): String {
        val client = clientFactory(settings).config { followRedirects = false; expectSuccess = false }
        try {
            var last: Exception? = null
            for (host in listOf(settings.apiHost, settings.wwwHost).distinct()) {
                currentCoroutineContext().ensureActive()
                val job = currentCoroutineContext().job
                risk.register(job)
                try {
                    val (status, body) = client.prepareGet("https://$host/api/v3/system/network21") {
                        parameter("platform", 1)
                        header("version", settings.version)
                        if (settings.requestMode == RequestMode.WEB) header("device", settings.webDeviceId)
                        header("platform", "1")
                        header("Origin", "https://${settings.wwwHost}")
                        header("User-Agent", com.rchdliang.copymanga_neo.data.remote.portable.CopyMangaNetworkConfig.WEB_API_USER_AGENT)
                    }.execute { response -> response.status.value to readBounded(response, 1024 * 1024) }
                    val code = runCatching { Json.parseToJsonElement(body).jsonObject["code"]?.jsonPrimitive?.intOrNull }.getOrNull()
                    if (status == 210 || code == 210) {
                        risk.block("网络配置接口触发访问限制，请稍后再试", job)
                        throw RiskControlException("网络配置接口触发访问限制，请稍后再试")
                    }
                    if (status !in 200..299) throw HttpFailure(status)
                    return body
                } catch (cancel: CancellationException) { throw cancel }
                catch (limited: RiskControlException) { throw limited }
                catch (error: Exception) { last = error }
                finally { risk.unregister(job) }
            }
            throw last ?: IllegalStateException("没有取得线路配置")
        } finally { client.close() }
    }
    override suspend fun probe(settings: NetworkSettings): List<NetworkProbe> = supervisorScope {
        val client = clientFactory(settings).config { followRedirects = false; expectSuccess = false }
        val app = settings.requestMode == RequestMode.OFFICIAL_APP
        val routes = settings.routes.flatten()
        val hosts = (if (app) listOf(settings.officialApp.apiHost, settings.officialApp.loginHost)
            else listOf(settings.apiHost, settings.wwwHost, settings.loginHost) + routes)
            .filter { it.isNotBlank() }.distinct().take(60)
        val semaphore = Semaphore(3)
        try { hosts.map { host -> async {
            semaphore.withPermit {
                val started = TimeSource.Monotonic.markNow()
                val job = currentCoroutineContext().job
                risk.register(job)
                val id = nextDiagnosticId()
                val page = !app && host == settings.wwwHost && host != settings.apiHost &&
                    host != settings.loginHost && host !in routes
                val path = when {
                    page -> "/"
                    app -> "/api/v3/system/appVersion/last"
                    else -> "/api/v3/system/network21"
                }
                fun log(phase: String, status: Int? = null, failure: String? = null, code: Int? = null) {
                    bestEffort {
                        diagnostics(NetworkDiagnostic(phase, "GET", host, path, settings.requestMode, null,
                            status = status, businessCode = code, elapsedMillis = started.elapsedNow().inWholeMilliseconds,
                            failureKind = failure, requestId = id, operationId = id, source = "probe",
                            trigger = "network_test", auth = "guest"))
                    }
                }
                try {
                    log("request")
                    withTimeoutOrNull(10_000) {
                        client.prepareGet("https://$host$path") {
                            if (!page) parameter("platform", if (app) 3 else 1)
                        }.execute { response ->
                            val status = response.status.value
                            val json = if (!page && status == 200) {
                                val body = readBounded(response, 64 * 1024)
                                runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()
                            } else null
                            val code = (json?.get("code") as? JsonPrimitive)?.intOrNull
                            val results = json?.get("results") as? JsonObject
                            log("response", status, code = code)
                            if (status == 210 || code == 210) {
                                val message = "连接测试触发访问限制，请稍后再试"
                                risk.block(message, job)
                                throw RiskControlException(message)
                            }
                            val error = when {
                                status != 200 -> "HTTP $status"
                                page -> if (response.contentType()?.match(ContentType.Text.Html) == true) null else "网页响应异常"
                                code == null -> "接口响应格式异常"
                                code != 200 -> "接口返回错误码 $code"
                                app && results?.get("android") !is JsonObject -> "未返回版本信息"
                                !app && (results?.get("api") as? JsonArray).isNullOrEmpty() -> "未返回线路信息"
                                else -> null
                            }
                            NetworkProbe(host, if (error == null) started.elapsedNow().inWholeMilliseconds else null, error, status)
                        }
                    } ?: run {
                        log("failure", failure = NetworkFailure.TIMEOUT.kind)
                        NetworkProbe(host, null, NetworkFailure.TIMEOUT.description)
                    }
                } catch (cancel: CancellationException) {
                    log("failure", failure = "cancelled")
                    throw cancel
                } catch (limited: RiskControlException) {
                    throw limited
                } catch (error: Exception) {
                    val failure = networkFailure(error) ?: NetworkFailure.OTHER
                    log("failure", failure = failure.kind)
                    NetworkProbe(host, null, failure.description)
                } finally { risk.unregister(job) }
            }
        } }.awaitAll() } finally { client.close() }
    }
    override fun officialReport(settings: NetworkSettings): String = buildString {
        appendLine("请求模式：${settings.requestMode}")
        if (settings.requestMode == RequestMode.WEB) {
            appendLine("API：${settings.apiHosts().joinToString()}")
            appendLine("登录域名：${settings.loginHost.ifBlank { "跟随 API" }}")
            appendLine("协议版本：${settings.version}")
            appendLine("代理模式：${settings.proxyMode}")
            append("Web 设备标识已设置，报告不显示标识原文。")
            return@buildString
        }
        appendLine("API：${settings.officialApp.apiHost}")
        appendLine("登录域名：${settings.officialApp.loginHost}")
        appendLine("协议版本：${settings.officialApp.version} (${settings.officialApp.versionCode})")
        appendLine("签名配置：${if (hasTapString()) "已配置" else "缺失 COPYMANGA_TAP_STRING"}")
        appendLine("代理模式：${settings.proxyMode}")
        appendLine("身份字段：${if (settings.officialApp.pseudoId.isNotBlank() && settings.officialApp.umString.isNotBlank()) "已生成" else "未完整生成"}")
        append("报告不包含令牌、密码、签名密钥或设备标识原文。")
    }
    private suspend fun readBounded(response: HttpResponse, limit: Int): String {
        val channel = response.bodyAsChannel()
        val chunks = mutableListOf<ByteArray>()
        var total = 0
        while (true) {
            val bytes = ByteArray(minOf(8192, limit - total + 1))
            val count = channel.readAvailable(bytes)
            if (count < 0) break
            if (count == 0) continue
            total += count
            if (total > limit) { channel.cancel(); error("网络配置响应过大") }
            chunks += bytes.copyOf(count)
        }
        val joined = ByteArray(total)
        var offset = 0
        for (chunk in chunks) { chunk.copyInto(joined, offset); offset += chunk.size }
        return joined.decodeToString()
    }
}
