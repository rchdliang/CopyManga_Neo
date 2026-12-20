package com.rchdliang.copymanga_neo.multiplatform.ui.favorites

import com.rchdliang.copymanga_neo.domain.model.ShelfReadingRecord
import com.rchdliang.copymanga_neo.domain.model.ShelfReadingStatus

internal data class FavoritesReadingStatus(
    val text: String,
    val emphasized: Boolean,
    val status: ShelfReadingStatus
)

enum class FavoritesFilter(val label: String) {
    ALL("全部"),
    UPDATED("更新"),
    UNREAD("未读"),
    READING("在读"),
    CAUGHT_UP("读完");

    companion object {
        val statusFilters: List<FavoritesFilter> = listOf(UPDATED, UNREAD, READING, CAUGHT_UP)
    }
}

internal fun FavoritesFilter.matches(status: ShelfReadingStatus): Boolean = when (this) {
    FavoritesFilter.ALL -> true
    FavoritesFilter.UPDATED -> status == ShelfReadingStatus.UPDATED
    FavoritesFilter.UNREAD -> status == ShelfReadingStatus.UNREAD
    FavoritesFilter.READING -> status == ShelfReadingStatus.READING
    FavoritesFilter.CAUGHT_UP -> status == ShelfReadingStatus.CAUGHT_UP
}

internal fun Set<FavoritesFilter>.matches(status: ShelfReadingStatus): Boolean =
    isEmpty() || any { it.matches(status) }

/** 空集合代表“全部”；4 项具体状态全部勾选或全部取消时自动归一为“全部”。 */
internal fun toggleFavoritesFilter(
    current: Set<FavoritesFilter>,
    clicked: FavoritesFilter
): Set<FavoritesFilter> {
    if (clicked == FavoritesFilter.ALL) return emptySet()
    val normalized = current - FavoritesFilter.ALL
    val next = if (clicked in normalized) normalized - clicked else normalized + clicked
    return if (next.containsAll(FavoritesFilter.statusFilters)) emptySet() else next
}

internal fun summarizeFavoritesFilters(filters: Set<FavoritesFilter>): String {
    val active = FavoritesFilter.statusFilters.filter { it in filters }
    val set = active.toSet()
    return when {
        active.isEmpty() || set.size == FavoritesFilter.statusFilters.size -> FavoritesFilter.ALL.label
        active.size == 1 -> active.single().label
        set == setOf(FavoritesFilter.UPDATED, FavoritesFilter.UNREAD, FavoritesFilter.READING) -> "未读完"
        set == setOf(FavoritesFilter.UPDATED, FavoritesFilter.READING, FavoritesFilter.CAUGHT_UP) -> "读过"
        set == setOf(FavoritesFilter.UNREAD, FavoritesFilter.READING, FavoritesFilter.CAUGHT_UP) -> "无更新"
        else -> active.joinToString("·") { it.label }
    }
}

internal fun favoritesFilterEmptyTitle(filters: Set<FavoritesFilter>, kindLabel: String): String {
    val active = FavoritesFilter.statusFilters.filter { it in filters }
    val set = active.toSet()
    val description = when (set) {
        setOf(FavoritesFilter.UPDATED, FavoritesFilter.UNREAD, FavoritesFilter.READING) -> "未读完"
        setOf(FavoritesFilter.UPDATED, FavoritesFilter.READING, FavoritesFilter.CAUGHT_UP) -> "读过"
        setOf(FavoritesFilter.UNREAD, FavoritesFilter.READING, FavoritesFilter.CAUGHT_UP) -> "无更新"
        else -> active.joinToString("或") { it.label }
    }
    return "没有${description}的$kindLabel"
}

internal fun favoritesShelfStatus(
    tracking: ShelfReadingRecord?,
    lastReadChapterId: String
): ShelfReadingStatus {
    val chapter = tracking?.chapter?.ifBlank { lastReadChapterId } ?: lastReadChapterId
    return tracking?.status ?: if (chapter.isBlank()) ShelfReadingStatus.UNREAD else ShelfReadingStatus.READING
}

/** 追更提醒决定文案；有后续章节可读的补旧作品也使用主题强调色。 */
internal fun favoritesReadingStatus(
    tracking: ShelfReadingRecord?,
    lastReadChapterId: String,
    lastReadChapterName: String,
    latestChapterId: String,
    latestChapterName: String = ""
): FavoritesReadingStatus {
    val chapter = tracking?.chapter?.ifBlank { lastReadChapterId } ?: lastReadChapterId
    val name = tracking?.chapterName?.ifBlank { lastReadChapterName } ?: lastReadChapterName
    val latest = latestChapterId.ifBlank { tracking?.latestChapterId.orEmpty() }
    val status = favoritesShelfStatus(tracking, lastReadChapterId)
    return when (status) {
        ShelfReadingStatus.UNREAD -> FavoritesReadingStatus("还未读过", true, status)
        ShelfReadingStatus.UPDATED -> {
            val latestName = tracking?.latestName?.ifBlank { latestChapterName } ?: latestChapterName
            FavoritesReadingStatus(if (latestName.isBlank()) "有新内容" else "有新内容：$latestName", true, status)
        }
        ShelfReadingStatus.CAUGHT_UP -> FavoritesReadingStatus("已读至最新", false, status)
        ShelfReadingStatus.READING -> FavoritesReadingStatus(
            if (name.isBlank()) "继续阅读" else "继续阅读：$name",
            chapter.isNotBlank() && latest.isNotBlank() && chapter != latest,
            status
        )
    }
}
