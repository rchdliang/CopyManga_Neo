package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalFallbackCards
import com.rchdliang.copymanga_neo.multiplatform.ui.components.novelWindow
import com.rchdliang.copymanga_neo.multiplatform.ui.components.rememberPageLimit
import com.rchdliang.copymanga_neo.multiplatform.ui.components.loadingAction

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.model.ComicFilterOption
import com.rchdliang.copymanga_neo.domain.model.NovelBook
import com.rchdliang.copymanga_neo.domain.model.NovelTag
import com.rchdliang.copymanga_neo.domain.model.QueryType
import com.rchdliang.copymanga_neo.domain.model.ShareTarget
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BackHandler
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GridLoadMoreEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyVerticalGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.NovelTransitionCard
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ShelfGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.isWideTopLevelPane
import com.rchdliang.copymanga_neo.multiplatform.ui.search.AllTagsScreen
import com.rchdliang.copymanga_neo.multiplatform.ui.search.SearchCategorySelector
import com.rchdliang.copymanga_neo.multiplatform.ui.search.SearchOptionRow
import com.rchdliang.copymanga_neo.multiplatform.ui.search.SearchPage
import com.rchdliang.copymanga_neo.multiplatform.ui.search.SearchResultsHeader

@Composable
internal fun NovelDiscoveryScreen(viewModel: NovelDiscoveryViewModel, onOpen: (String, String) -> Unit, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ActiveRouteLaunchedEffect(viewModel) { viewModel.start() }
    var showTags by rememberSaveable { mutableStateOf(false) }
    val resultsState = rememberSaveableStateHolder()
    BackHandler(enabled = showTags, isTransient = true) { showTags = false }
    if (showTags) {
        AllTagsScreen(
            tags = state.tags.map { ComicFilterOption(it.name, it.path, it.count) },
            selectedPath = state.theme.takeIf { it.isNotBlank() },
            onSelect = { tag ->
                showTags = false
                viewModel.filter("", "", state.ordering, tag?.pathWord.orEmpty())
            },
            onBack = { showTags = false }, isLoading = state.tagsLoading,
            error = state.tagsError, onRefresh = viewModel::refreshTags
        )
        return
    }
    resultsState.SaveableStateProvider("results") {
        NovelPageBody(state.error, state.busy, viewModel::retry, Modifier.statusBarsPadding()) {
            NovelDiscovery(state, onFilter = { query, type, order, theme -> viewModel.filter(query, type, order, theme) },
                onOpen = { onOpen(it, state.ordering) }, onMore = viewModel::loadMore, onRetry = viewModel::retryPage,
                onTags = { showTags = true; viewModel.refreshTags() }, onBack = onBack,
                onSort = viewModel::sortDiscovery, onRefresh = viewModel::refresh, onRefreshTags = viewModel::refreshTags)
        }
    }
}

/** 复用漫画搜索框、封面卡及题材页面，请求模式由全局设置决定。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun NovelDiscovery(
    state: NovelDiscoveryState,
    onFilter: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onOpen: (String) -> Unit = {}, onMore: () -> Unit = {},
    onTags: () -> Unit = {}, onBack: () -> Unit = {}, onRetry: () -> Unit = {},
    onSort: (String) -> Unit = {}, onRefresh: () -> Unit = {},
    onRefreshTags: () -> Unit = {}
) {
    val resultMode = state.query.isNotBlank()
    val queryType = QueryType.entries.firstOrNull { it.value == state.searchType }
    var query by rememberSaveable(state.query) { mutableStateOf(state.query) }
    var compactLayout by rememberSaveable { mutableStateOf(false) }
    val grid = rememberLazyGridState()
    var scrollRevision by rememberSaveable { mutableIntStateOf(state.browseRevision) }
    LaunchedEffect(state.browseRevision) {
        if (scrollRevision != state.browseRevision) {
            grid.scrollToItem(0)
            scrollRevision = state.browseRevision
        }
    }
    val criteria = listOf(state.mode, state.query, state.searchType, state.ordering, state.theme, state.author)
    val window = key(criteria, compactLayout) {
        novelWindow(state.books, state.browseRevision, 20, detailed = !compactLayout) { grid.isScrollInProgress }
    }
    val books = window.items
    val limit = rememberPageLimit(criteria, state.busy)
    val paused = limit?.paused(state.books, window.current) == true
    GridLoadMoreEffect(
        grid, state.hasMore && !paused && state.books.isNotEmpty() && !state.busy &&
                !state.loadingMore && state.error == null && state.loadMoreError == null,
        state.books.size, onMore = { limit?.requested(state.books.size); onMore() },
        fallbackCount = (books.size - window.current.size).coerceAtLeast(0)
    )
    val submit: (String) -> Unit = { onFilter(it.trim(), state.searchType, state.ordering, "") }
    val share = if (resultMode) ShareTarget.novelSearch(state.query, queryType) else null
    SearchPage(
        query = query, onQueryChange = { query = it }, onSearch = submit,
        onClear = { query = ""; onFilter("", "", state.ordering, "") },
        onBack = onBack, shareTarget = share, placeholder = "搜索轻小说",
        isRefreshing = state.busy && state.books.isNotEmpty(), onRefresh = onRefresh,
        applySystemInsets = false
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            com.rchdliang.copymanga_neo.multiplatform.ui.components.NovelPreloadEffect(state.books, state.browseRevision)

            val wide = isWideTopLevelPane(maxWidth)
            val horizontalPadding = ShelfGrid.horizontalPadding(wide)
            val gridSpacing = ShelfGrid.spacing(maxWidth)
            val compactCard = ShelfGrid.usesCompactOverlay(maxWidth, wide)
            MouseDragLazyVerticalGrid(
                state = grid,
                columns = GridCells.Fixed(
                    if (compactLayout) ShelfGrid.columns(maxWidth, wide)
                    else ShelfGrid.horizontalColumns(maxWidth, wide)
                ),
                contentPadding = PaddingValues(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = 4.dp,
                    bottom = 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(gridSpacing),
                horizontalArrangement = Arrangement.spacedBy(gridSpacing)
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (resultMode) {
                            SearchCategorySelector(
                                queryType,
                                onSelected = {
                                    onFilter(
                                        query.trim(),
                                        it?.value.orEmpty(),
                                        state.ordering,
                                        ""
                                    )
                                },
                                queryTypes = listOf(QueryType.NAME, QueryType.AUTHOR)
                            )
                        }
                        SearchResultsHeader(
                            resultMode, state.total, compactLayout,
                            onLayoutToggle = { compactLayout = !compactLayout },
                            ordering = state.ordering, onOrdering = onSort, allowAscending = false
                        )
                        if (!resultMode) {
                            val themes =
                                state.tags.map { ComicFilterOption(it.name, it.path, it.count) }
                            SearchOptionRow(
                                "题材", themes, themes.firstOrNull { it.pathWord == state.theme },
                                onSelected = {
                                    onFilter(
                                        "",
                                        "",
                                        state.ordering,
                                        it?.pathWord.orEmpty()
                                    )
                                },
                                onAllTags = onTags,
                                promotedPath = state.promotedTheme?.path
                            )
                            state.tagsError?.let {
                                TextButton(onClick = onRefreshTags) {
                                    Text(
                                        "题材数量更新失败，点击重试",
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
                if (state.books.isEmpty() || (books.isEmpty() && !state.hasMore && state.loadMoreError == null)) item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (!state.busy && state.error == null) {
                            EmptyContent(
                                icon = Icons.Outlined.SearchOff,
                                title = "没有找到作品",
                                description = "试试其他关键词或筛选条件。"
                            )
                        } else {
                            if (state.busy) LoadingIndicator()
                            Text(
                                if (state.busy) "正在加载轻小说…" else "作品暂时无法加载",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                items(books, key = { it.path }) { book ->
                    CompositionLocalProvider(LocalFallbackCards provides window.fallbackKeys) {
                        NovelTransitionCard(
                            book = book, source = "browse", compact = compactLayout,
                            compactOverlay = compactCard,
                            onClick = { onOpen(book.path) })
                    }
                }
                if (books.isNotEmpty() || state.loadingMore || state.loadMoreError != null || paused) item(
                    key = "page_status",
                    span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        when {
                            state.loadingMore -> LoadingIndicator()
                            state.loadMoreError != null -> {
                                Text(
                                    state.loadMoreError,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FilledTonalButton(onClick = loadingAction(onRetry)) {
                                    Text("重试", color = LocalContentColor.current)
                                }
                            }

                            paused && state.hasMore -> FilledTonalButton(
                                onClick = loadingAction { limit.reset(); onMore() }
                            ) { Text("加载更多") }
                            !state.hasMore -> Text(
                                "已加载全部作品",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "小说发现 · 手机", showBackground = true, widthDp = 412, heightDp = 900)
@Preview(
    name = "小说发现 · 平板深色",
    showBackground = true,
    widthDp = 840,
    heightDp = 900,
    uiMode = 0x20 // Android-compatible preview NIGHT_YES metadata, without an Android dependency.
)
@Composable
private fun NovelDiscoveryPreview() {
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme(dynamicColor = false) {
        NovelDiscovery(
            NovelDiscoveryState(
                tags = listOf("冒险", "奇幻", "校园", "恋爱", "科幻", "推理", "日常", "异世界")
                    .mapIndexed { index, name -> NovelTag(name, "preview-tag-$index") },
                books = listOf(
                    NovelBook(
                        "a",
                        "狼与香辛料",
                        "preview://novel-cover",
                        listOf(NovelTag("支仓冻砂", "author")),
                        updated = "最近更新"
                    ),
                    NovelBook(
                        "b",
                        "奇诺之旅",
                        "preview://novel-cover",
                        listOf(NovelTag("时雨泽惠一", "author2")),
                        updated = "连载中"
                    )
                )
            )
        )
    }
}


@Preview(name = "轻小说 · 加载", showBackground = true, widthDp = 412)
@Composable
private fun NovelLoadingPreview() {
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme { NovelDiscovery(NovelDiscoveryState(busy = true)) }
}

@Preview(name = "轻小说 · 空状态", showBackground = true, widthDp = 412)
@Composable
private fun NovelEmptyPreview() {
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme { NovelDiscovery(NovelDiscoveryState()) }
}
