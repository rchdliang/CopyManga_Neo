package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.runtime.*
import com.rchdliang.copymanga_neo.domain.model.*

internal data class CardWindow<T>(
    val items: List<T>,
    val current: List<T> = items,
    val fallbackKeys: Set<String> = emptySet()
)

// 只保存上一批的前几张，追加分页不滚动历史。旧卡不参与分页或详情请求。
private class CardHistory<T> {
    var latest: List<T> = emptyList()
    var displayed: CardWindow<T>? = null
    var revision = 0
}

internal fun <T> fillCardWindow(
    current: List<T>, previous: List<T>, limit: Int,
    id: (T) -> String, visibility: (T) -> ComicCoverVisibility
): CardWindow<T> {
    val target = minOf(limit, previous.size)
    if (target == 0) return CardWindow(current)
    val confirmed = current.asSequence().filter { visibility(it) == ComicCoverVisibility.VISIBLE }.take(target).toList()
    if (confirmed.size == target) return CardWindow(current)
    val used = current.mapTo(hashSetOf(), id)
    val fallback = previous.asSequence()
        .filter { visibility(it) == ComicCoverVisibility.VISIBLE && used.add(id(it)) }
        .take(target - confirmed.size).toList()
    if (fallback.isEmpty()) return CardWindow(current)
    // 未决项仍由原始列表批量预载。保留没被旧卡填上的占位和重试入口。
    val remaining = (current.size - confirmed.size - fallback.size).coerceAtLeast(0)
    val pending = if (remaining == 0) emptyList() else current.filter {
        visibility(it) == ComicCoverVisibility.PENDING
    }.take(remaining)
    return CardWindow(confirmed + fallback + pending, current, fallback.mapTo(hashSetOf(), id))
}

internal val LocalFallbackCards = compositionLocalOf<Set<String>> { emptySet() }

@Composable
private fun <T> rememberWindow(
    current: List<T>, revision: Int, limit: Int, scrolling: () -> Boolean,
    id: (T) -> String, visibility: (ComicPresentationUiState, T) -> ComicCoverVisibility
): CardWindow<T> {
    val context = LocalComicPresentation.current
    if (limit == 0 || context == null || !context.hideBlocked) return CardWindow(current)
    val history = remember(context.cacheScope) { CardHistory<T>() }
    val previous = remember(history, revision) { history.latest }
    val next = context.observe(null) { state ->
        fillCardWindow(current, previous, limit, id) { visibility(state, it) }
    }
    val last = history.displayed
    val replacing = history.revision != revision || !last?.fallbackKeys.isNullOrEmpty() || next.fallbackKeys.isNotEmpty()
    val display = if (replacing && last != null && last.items.isNotEmpty() && last.items != next.items && scrolling()) {
        // 滑动中不换位，但新命中黑名单的卡片立即移除。
        context.observe(null) { state ->
            val retained = last.items.filter { visibility(state, it) == ComicCoverVisibility.VISIBLE }
            CardWindow(retained, current, retained.mapTo(hashSetOf(), id))
        }
    } else next
    val snapshot = remember(current, limit) { current.take(limit) }
    SideEffect {
        history.revision = revision
        history.latest = snapshot
        history.displayed = display
    }
    return display
}

@Composable
internal fun comicWindow(
    books: List<ComicSummary>, revision: Int, limit: Int, detailed: Boolean = false,
    scrolling: () -> Boolean
) = rememberWindow(visibleComics(books, detailed), revision, limit, scrolling, { it.pathWord }) { state, book ->
    state.visibility(book.pathWord, detailed)
}

@Composable
internal fun novelWindow(
    books: List<NovelBook>, revision: Int, limit: Int, detailed: Boolean = false,
    scrolling: () -> Boolean
): CardWindow<NovelBook> {
    val resolved = LocalComicPresentation.current?.novelState?.books.orEmpty()
    return rememberWindow(visibleNovels(books, detailed), revision, limit, scrolling, { novelCardKey(it.path) }) { state, book ->
        state.visibility(novelCardKey(book.path), detailed, resolved[book.path]?.withFallback(book) ?: book)
    }
}

// 每次自动请求记下原始列表的边界。标签可能晚到，所以按当前可见结果回看最近两页。
internal class AutoPageLimit {
    private var older = -1
    private var latest = -1

    fun requested(size: Int) {
        older = latest
        latest = size
    }

    fun reset() {
        older = -1
        latest = -1
    }

    fun <T> paused(raw: List<T>, visible: List<T>): Boolean {
        if (older < 0 || raw.size < latest) return false
        val last = visible.lastOrNull() ?: return true
        return raw.subList(older, raw.size).none { it == last }
    }
}

@Composable
internal fun rememberPageLimit(criteria: Any?, refreshing: Boolean): AutoPageLimit? {
    val context = LocalComicPresentation.current ?: return null
    if (!context.hideBlocked) return null
    return remember(context.cacheScope, criteria, refreshing) { AutoPageLimit() }
}
