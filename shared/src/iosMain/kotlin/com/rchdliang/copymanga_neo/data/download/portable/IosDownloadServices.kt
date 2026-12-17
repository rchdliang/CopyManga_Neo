@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.rchdliang.copymanga_neo.data.download.portable

import com.rchdliang.copymanga_neo.domain.repository.AppSettingsRepository
import io.ktor.client.HttpClient
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.StateFlow

/** Network access follows the iOS execution window, including time granted by UIKit or BGTaskScheduler. */
class IosDownloadNetworkMonitor(
    scope: CoroutineScope,
    executionAllowed: StateFlow<Boolean>,
    client: () -> HttpClient,
    probeUrls: () -> List<String>
) : DownloadNetworkMonitor {
    private val delegate = ForegroundDownloadNetworkMonitor(scope, executionAllowed, client, probeUrls, WIFI_UNAVAILABLE)
    override val connections = delegate.connections
    companion object {
        const val WIFI_UNAVAILABLE = "当前 iOS 下载引擎无法绑定 Wi-Fi，如需下载，请关闭‘仅 Wi-Fi 下载’"
    }
}

data class IosDownloadServices(
    val runtime: ForegroundDownloadRuntime,
    val monitor: IosDownloadNetworkMonitor,
    val networkPolicy: DownloadNetworkPolicy,
    val clientProvider: UnboundDownloadClientProvider
)

/** The supplied HTTP client is unauthenticated and has no automatic retries. */
fun iosDownloadServices(
    applicationScope: CoroutineScope,
    executionAllowed: StateFlow<Boolean>,
    settings: AppSettingsRepository,
    client: () -> HttpClient,
    probeUrls: () -> List<String>
): IosDownloadServices {
    val monitor = IosDownloadNetworkMonitor(applicationScope, executionAllowed, client, probeUrls)
    return IosDownloadServices(ForegroundDownloadRuntime(applicationScope), monitor,
        DownloadNetworkPolicy(settings, monitor, applicationScope),
        UnboundDownloadClientProvider(client, IosDownloadNetworkMonitor.WIFI_UNAVAILABLE))
}
