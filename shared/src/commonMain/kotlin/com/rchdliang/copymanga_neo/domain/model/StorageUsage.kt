package com.rchdliang.copymanga_neo.domain.model

@kotlinx.serialization.Serializable
data class StorageUsage(
    val imageCacheBytes: Long,
    val downloadBytes: Long,
    val availableBytes: Long,
    val novelCacheBytes: Long = 0L,
    val novelCachedVolumes: Int = 0,
    val capacityBytes: Long? = null,
    val appUsedBytes: Long? = null
) {
    /** 容量与可用量属于同一存储位置，浏览器使用当前站点配额。 */
    val usedBytes: Long?
        get() = capacityBytes?.takeIf { it > 0 && availableBytes in 0..it }?.minus(availableBytes)
}
