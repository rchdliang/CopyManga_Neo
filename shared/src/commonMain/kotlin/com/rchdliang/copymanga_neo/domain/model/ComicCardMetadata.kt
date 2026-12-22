package com.rchdliang.copymanga_neo.domain.model

/** 展示字段长期保留，刷新周期仅限制自动补全。 */
@kotlinx.serialization.Serializable
data class ComicCardMetadata(
    val pathWord: String,
    val themes: List<Theme>?,
    val brief: String?,
    val popular: Int?,
    val lastUpdate: String?,
    val fetchedAt: Long,
    /** 公开的章节禁评开关；旧缓存缺失时需补取详情。 */
    val closeRoast: Boolean? = null
) {
    fun isFresh(now: Long, interval: ComicRefreshInterval = ComicRefreshInterval.WEEKLY): Boolean =
        fetchedAt > 0 && now >= fetchedAt && now < interval.expiresAt(fetchedAt)
}

enum class ComicCoverVisibility { PENDING, VISIBLE, BLURRED }

/** 未确认的题材不放行；详情确认的空题材是有效结果。 */
fun comicCoverVisibility(
    ready: Boolean, blocked: List<Theme>, metadata: ComicCardMetadata?
): ComicCoverVisibility = when {
    !ready -> ComicCoverVisibility.PENDING
    blocked.isEmpty() -> ComicCoverVisibility.VISIBLE
    metadata?.themes == null -> ComicCoverVisibility.PENDING
    metadata.themes.any { blocked.blocks(it) } -> ComicCoverVisibility.BLURRED
    else -> ComicCoverVisibility.VISIBLE
}
