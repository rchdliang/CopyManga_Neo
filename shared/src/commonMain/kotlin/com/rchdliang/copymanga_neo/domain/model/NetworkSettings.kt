package com.rchdliang.copymanga_neo.domain.model

@kotlinx.serialization.Serializable
enum class NetworkSelection { DEFAULT, ROUTE, FIXED }
@kotlinx.serialization.Serializable
enum class ProxyMode { SYSTEM, MANUAL, DIRECT }
@kotlinx.serialization.Serializable
enum class RequestMode { WEB, OFFICIAL_APP }

/** App 协议版本来自 HAR；空身份字段表示使用本机或已持久化的随机默认值。 */
@kotlinx.serialization.Serializable
data class OfficialAppSettings(
    val apiHost: String = "api.copy202601.com",
    val loginHost: String = "api.copy202602.com",
    val version: String = NetworkDefaults.APP_VERSION,
    val versionCode: String = NetworkDefaults.APP_VERSION_CODE,
    val pseudoId: String = "",
    val umString: String = "",
    val device: String = "",
    val deviceInfo: String = "",
    val buildTime: String = ""
) {
    /** 仅迁移已发布的旧默认版本组合，保留自定义版本及设备身份。 */
    fun migrateLegacyVersion(): OfficialAppSettings =
        if ((version == "3.0.9" && versionCode == "83") ||
            (version == "3.1.0" && versionCode == "84") ||
            (version == "3.1.1" && versionCode == "85")
        ) {
            copy(version = NetworkDefaults.APP_VERSION, versionCode = NetworkDefaults.APP_VERSION_CODE)
        } else this
}

/** 与 App 会话一起迁移的请求身份；不包含域名、代理、签名密钥或密码。 */
@kotlinx.serialization.Serializable
data class AppCredentialIdentity(
    val version: String,
    val versionCode: String,
    val pseudoId: String,
    val umString: String,
    val device: String,
    val deviceInfo: String,
    val buildTime: String
) {
    fun applyTo(settings: OfficialAppSettings): OfficialAppSettings = settings.copy(
        version = version, versionCode = versionCode, pseudoId = pseudoId,
        umString = umString, device = device, deviceInfo = deviceInfo, buildTime = buildTime
    ).migrateLegacyVersion()
}

object NetworkDefaults {
    const val APP_VERSION = "3.1.2"
    const val APP_VERSION_CODE = "86"
    const val API_HOST = "api.copy5000.com"
    const val WWW_HOST = "www.copy3000.com"
    const val WEB_VERSION = "2026.12.25"

    /** 迁移已发布的旧默认协议版本；其它手动配置的版本保持原样。 */
    fun normalizeWebVersion(value: String): String =
        when (val version = value.trim()) {
            "2026.08.24", "2026.10.16" -> WEB_VERSION
            else -> version
        }
}

enum class ComicLoadingMode { FULL, ON_DEMAND, OFF }

enum class ComicRefreshInterval(val days: Int?) {
    DAILY(1), THREE_DAYS(3), WEEKLY(7), TWO_WEEKS(14), MONTHLY(30), NEVER(null);

    fun expiresAt(fetchedAt: Long): Long =
        days?.let { fetchedAt + it * 86_400_000L } ?: Long.MAX_VALUE
}

/** 网络配置单独持久化；登录域名留空时跟随 API。 */
@kotlinx.serialization.Serializable
data class NetworkSettings(
    val apiHost: String = NetworkDefaults.API_HOST,
    val wwwHost: String = NetworkDefaults.WWW_HOST,
    val loginHost: String = "",
    val version: String = NetworkDefaults.WEB_VERSION,
    val selection: NetworkSelection = NetworkSelection.DEFAULT,
    val routeIndex: Int = 0,
    val fixedHost: String = "",
    val routes: List<List<String>> = emptyList(),
    val shareHosts: List<String> = emptyList(),
    val discoveredAt: Long = 0,
    val autoDiscover: Boolean = false,
    val proxyMode: ProxyMode = ProxyMode.SYSTEM,
    val proxyAddress: String = "",
    val requestMode: RequestMode = RequestMode.OFFICIAL_APP,
    val officialApp: OfficialAppSettings = OfficialAppSettings(),
    val themeFetchConcurrency: Int = ThemeLoadingPolicy.DEFAULT_CONCURRENCY,
    val themeFetchIntervalMillis: Int = ThemeLoadingPolicy.DEFAULT_INTERVAL_MILLIS,
    val comicLoadingMode: ComicLoadingMode = ComicLoadingMode.ON_DEMAND,
    val comicRefreshInterval: ComicRefreshInterval = ComicRefreshInterval.WEEKLY,
    /** 首次加载时为缺少标识的配置生成随机值。 */
    val webDeviceId: String? = null
) {
    fun withLoadingSettings(other: NetworkSettings) = copy(
        themeFetchConcurrency = other.themeFetchConcurrency,
        themeFetchIntervalMillis = other.themeFetchIntervalMillis,
        comicLoadingMode = other.comicLoadingMode,
        comicRefreshInterval = other.comicRefreshInterval
    )

    /** 普通 API 请求的候选主机。登录和 WWW 页面各自有独立的入口。 */
    fun apiHosts(mode: RequestMode = requestMode): List<String> = when {
        mode == RequestMode.OFFICIAL_APP -> listOf(officialApp.apiHost)
        selection == NetworkSelection.FIXED -> listOf(fixedHost)
        selection == NetworkSelection.ROUTE -> routes.getOrNull(routeIndex).orEmpty().ifEmpty { listOf(apiHost) }
        else -> listOf(apiHost)
    }
}

@kotlinx.serialization.Serializable
data class NetworkProbe(val host: String, val latencyMillis: Long?, val error: String? = null, val status: Int? = null)

object ThemeLoadingPolicy {
    const val DEFAULT_CONCURRENCY = 3
    const val DEFAULT_INTERVAL_MILLIS = 500
    const val MAX_CONCURRENCY = 6
    const val MAX_INTERVAL_MILLIS = 5000

    fun validate(settings: NetworkSettings) {
        require(settings.themeFetchConcurrency in 1..MAX_CONCURRENCY) { "黑名单加载并发数须为 1–6" }
        require(settings.themeFetchIntervalMillis in 0..MAX_INTERVAL_MILLIS) { "黑名单请求间隔须为 0–5000 毫秒" }
    }
}
