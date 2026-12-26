package com.rchdliang.copymanga_neo.multiplatform.ui.search

import androidx.compose.runtime.CompositionLocalProvider
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalFallbackCards
import com.rchdliang.copymanga_neo.multiplatform.ui.components.comicWindow
import com.rchdliang.copymanga_neo.multiplatform.ui.components.rememberPageLimit
import com.rchdliang.copymanga_neo.multiplatform.ui.components.loadingAction

import com.rchdliang.copymanga_neo.multiplatform.ui.components.LabelWithPill

import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyRow
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyVerticalGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText

import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.outlined.SearchOff
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.model.Author
import com.rchdliang.copymanga_neo.domain.model.ComicFilterDefaults
import com.rchdliang.copymanga_neo.domain.model.ComicFilterOption
import com.rchdliang.copymanga_neo.domain.model.ComicSummary
import com.rchdliang.copymanga_neo.domain.model.QueryType
import com.rchdliang.copymanga_neo.domain.model.ShareTarget
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicCard
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GridLoadMoreEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalToastHost
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ShelfGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.comicContainerSharedBounds
import com.rchdliang.copymanga_neo.multiplatform.ui.components.comicCoverSharedElement
import com.rchdliang.copymanga_neo.multiplatform.ui.components.isWideTopLevelPane
import com.rchdliang.copymanga_neo.multiplatform.ui.components.rememberComicSharedTransitionClick
import com.rchdliang.copymanga_neo.multiplatform.ui.preview.PreviewAwareAsyncImage
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme
import com.rchdliang.copymanga_neo.multiplatform.ui.components.toCompactLocale

@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onComicClick: (String) -> Unit,
    onNavigateToExplore: (String?, String?) -> Unit = { _, _ -> },
    onNavigateBack: () -> Unit = {}
) {
    ActiveRouteLaunchedEffect(viewModel) { viewModel.start() }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val toast = LocalToastHost.current
    ActiveRouteLaunchedEffect(state.toastMessage) {
        state.toastMessage?.let { toast.showToast(it); viewModel.clearToastMessage() }
    }
    SearchScreen(
        state, viewModel::updateQuery, viewModel::search, viewModel::clearSearch,
        viewModel::updateQueryType, onComicClick,
        onLoadMore = viewModel::loadMore,
        onDiscoveryThemeSelected = viewModel::selectDiscoveryTheme,
        onDiscoveryTopSelected = viewModel::selectDiscoveryTop,
        onNavigateBack = onNavigateBack,
        onRefresh = viewModel::refresh,
        onLayoutToggle = viewModel::toggleLayout,
        onOrderingSelected = viewModel::selectOrdering
    )
}

/** 一个搜索入口：空关键词显示发现条件，有关键词显示搜索结果。 */
@Composable
fun SearchScreen(
    uiState: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onClear: () -> Unit,
    onQueryTypeChange: (QueryType?) -> Unit,
    onComicClick: (String) -> Unit,
    onLoadMore: () -> Unit = {},
    onDiscoveryThemeSelected: (ComicFilterOption?) -> Unit = {},
    onDiscoveryTopSelected: (ComicFilterOption?) -> Unit = {},
    onNavigateToExplore: (String?, String?) -> Unit = { _, _ -> },
    onNavigateBack: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onLayoutToggle: () -> Unit = {},
    onOrderingSelected: (String) -> Unit = {},
    pullToRefreshState: PullToRefreshState = rememberPullToRefreshState()
) {
    var allTags by rememberSaveable { mutableStateOf(false) }
    if (allTags) {
        AllTagsScreen(
            uiState.discoveryOptions?.themes.orEmpty(),
            uiState.selectedDiscoveryTheme?.pathWord,
            onSelect = { onDiscoveryThemeSelected(it); allTags = false },
            onBack = { allTags = false }
        )
        return
    }
    val searchMode = uiState.isKeywordSearch
    val share = if (searchMode) {
        uiState.submittedQuery.takeIf { it.isNotBlank() }?.let {
            ShareTarget.search(it, uiState.submittedQueryType)
        }
    } else ShareTarget.comics(
        uiState.selectedDiscoveryTheme?.name ?: "发现漫画",
        uiState.selectedDiscoveryTheme?.pathWord,
        uiState.selectedDiscoveryTop?.pathWord,
        uiState.ordering
    )
    SearchPage(
        query = uiState.query, onQueryChange = onQueryChange, onSearch = onSearch,
        onClear = onClear, onBack = onNavigateBack, shareTarget = share,
        isRefreshing = uiState.isRefreshing, onRefresh = onRefresh,
        pullToRefreshState = pullToRefreshState
    ) {
        SearchResultsContent(
            uiState, onQueryTypeChange, onDiscoveryThemeSelected, onDiscoveryTopSelected,
            onComicClick, onLoadMore, onRefresh, { allTags = true },
            onLayoutToggle, onOrderingSelected
        )
    }
}

/** 恢复原来的 Material SearchBar，搜索命令只放在输入框内部。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchInput(
    query: String,
    onChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索漫画"
) {
    val text = rememberTextFieldState(query)
    val state = rememberSearchBarState()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(query) {
        if (text.text.toString() != query) text.setTextAndPlaceCursorAtEnd(query)
    }
    ActiveRouteLaunchedEffect(text.text.toString()) { onChange(text.text.toString()) }
    val submit = {
        onSearch(text.text.toString()); keyboard?.hide(); focus.clearFocus()
    }
    // Inline search must keep the IME available without opening an expanded results overlay.
    Surface(
        modifier = modifier,
        shape = SearchBarDefaults.inputFieldShape,
        color = SearchBarDefaults.colors().containerColor,
        tonalElevation = SearchBarDefaults.TonalElevation,
        shadowElevation = SearchBarDefaults.ShadowElevation
    ) {
        SearchBarDefaults.InputField(
            modifier = Modifier.fillMaxWidth(),
            textFieldState = text, searchBarState = state, onSearch = { submit() },
            placeholder = {
                Text(
                    placeholder,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Default.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingIcon = {
                if (text.text.isNotEmpty()) Row {
                    IconButton(onClick = submit) {
                        Icon(
                            Icons.Default.Search,
                            "搜索",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = onClear) {
                        Icon(
                            Icons.Default.Clear,
                            "清除",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        )
    }
}

@Composable
internal fun SearchOptionRow(
    title: String, options: List<ComicFilterOption>, selected: ComicFilterOption?,
    onSelected: (ComicFilterOption?) -> Unit, onAllTags: (() -> Unit)? = null,
    promotedPath: String? = null,
    allLabel: String = "全部"
) {
    val list = rememberLazyListState()
    // 仅详情页传入的题材置顶；页内选择不改变标签顺序或滚动位置。
    val orderedOptions = remember(options, promotedPath) {
        options.filter { it.pathWord == promotedPath } +
                options.filterNot { it.pathWord == promotedPath }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            title,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelLarge
        )
        Box(Modifier.weight(1f)) {
            MouseDragLazyRow(
                state = list,
                contentPadding = PaddingValues(end = if (onAllTags != null) 48.dp else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "all") {
                    FilterChip(
                        selected = selected == null, onClick = { onSelected(null) },
                        label = {
                            Text(
                                allLabel,
                                color = if (selected == null) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurface
                            )
                        })
                }
                items(orderedOptions, key = { it.pathWord }) { option ->
                    val checked = selected?.pathWord == option.pathWord
                    FilterChip(
                        selected = checked,
                        enabled = option.enabled,
                        onClick = { onSelected(option) },
                        label = {
                            LabelWithPill(
                                metadataText(option.name), option.count?.toString(),
                                style = MaterialTheme.typography.labelLarge, compact = true, enabled = option.enabled,
                                color = if (option.enabled) LocalContentColor.current else MaterialTheme.colorScheme.onSurface.copy(alpha = .38f),
                                onSelectedContainer = checked
                            )
                        })
                }
            }
            onAllTags?.let { open ->
                val fadeSurface = MaterialTheme.colorScheme.surface
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .width(68.dp)
                        .height(48.dp)
                        .background(
                            Brush.horizontalGradient(
                                0f to fadeSurface.copy(alpha = 0f),
                                0.38f to fadeSurface,
                                1f to fadeSurface
                            )
                        ), contentAlignment = Alignment.CenterEnd
                ) {
                    IconButton(onClick = open) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight, "全部题材",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DiscoveryOrdering(
    ordering: String,
    onChange: (String) -> Unit,
    allowAscending: Boolean = true
) {
    val field = ordering.removePrefix("-")
    val descending = ordering.startsWith("-")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf("更新时间" to "datetime_updated", "热度" to "popular").forEach { (name, key) ->
            val selected = field == key
            FilterChip(
                selected = selected,
                onClick = {
                    onChange(if (allowAscending && selected && descending) key else "-$key")
                },
                trailingIcon = if (selected) {
                    {
                        Icon(
                            if (descending) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                            contentDescription = if (!allowAscending) "按降序排列"
                            else if (descending) "降序，点击切换为升序" else "升序，点击切换为降序",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                } else null,
                label = {
                    Text(
                        name,
                        maxLines = 1,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchToolButton(title: String, icon: ImageVector, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        state = rememberTooltipState(),
        tooltip = {
            PlainTooltip {
                Text(
                    title,
                    color = MaterialTheme.colorScheme.inverseOnSurface
                )
            }
        }
    ) {
        IconButton(onClick = onClick) {
            Icon(icon, title, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchResultsContent(
    state: SearchUiState,
    onType: (QueryType?) -> Unit,
    onTheme: (ComicFilterOption?) -> Unit,
    onTop: (ComicFilterOption?) -> Unit,
    onComic: (String) -> Unit,
    onMore: () -> Unit,
    onRetry: () -> Unit,
    onAllTags: () -> Unit,
    onLayoutToggle: () -> Unit,
    onOrdering: (String) -> Unit
) {
    ComicResultsGrid(state, onComic, onMore, onRetry) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchCategorySelector(state.queryType, onType)
                    SearchResultsHeader(
                        state.isKeywordSearch, state.total, state.compactLayout,
                        onLayoutToggle, ordering = state.ordering, onOrdering = onOrdering
                    )
                    if (!state.isKeywordSearch) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SearchOptionRow(
                                "题材",
                                state.discoveryOptions?.themes.orEmpty(),
                                state.selectedDiscoveryTheme,
                                onTheme,
                                onAllTags,
                                promotedPath = state.promotedDiscoveryThemePath
                            )
                            SearchOptionRow(
                                "类型",
                                state.discoveryOptions?.tops.orEmpty(),
                                state.selectedDiscoveryTop,
                                onTop
                            )
                        }
                        state.discoveryOptionsError?.let {
                            Text(
                                "标签更新失败，保留已有标签",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ComicResultsGrid(
    state: SearchUiState,
    onComic: (String) -> Unit,
    onMore: () -> Unit,
    onRetry: () -> Unit,
    criteriaKey: String = "",
    transitionGroup: String = "search",
    enableExpansion: Boolean = true,
    header: @Composable () -> Unit
) {

    val grid = rememberLazyGridState()
    val criteria = listOf(
        criteriaKey,
        state.submittedQuery, state.submittedQueryType?.name.orEmpty(),
        state.selectedDiscoveryTheme?.pathWord.orEmpty(),
        state.selectedDiscoveryTop?.pathWord.orEmpty(), state.ordering
    )
    // 返回详情前的搜索页时保留恢复的位置，仅在结果条件变化后回到顶部。
    var appliedCriteria by rememberSaveable { mutableStateOf(criteria) }
    LaunchedEffect(criteria) {
        if (appliedCriteria != criteria) {
            grid.scrollToItem(0)
            appliedCriteria = criteria
        }
    }
    com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicPreloadEffect(
        state.searchResults.map { it.pathWord }, criteria to state.refreshRevision
    )
    val window = key(criteria, state.compactLayout) {
        comicWindow(state.searchResults, state.refreshRevision, 20, detailed = !state.compactLayout) {
            grid.isScrollInProgress
        }
    }
    val results = window.items
    val limit = rememberPageLimit(criteria, state.isLoading)
    val paused = limit?.paused(state.searchResults, window.current) == true
    GridLoadMoreEffect(
        grid,
        state.hasMore && !paused && !state.isLoading && !state.isLoadingMore &&
                state.loadMoreError == null && state.error == null,
        state.searchResults.size,
        onMore = { limit?.requested(state.searchResults.size); onMore() },
        fallbackCount = (results.size - window.current.size).coerceAtLeast(0)
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = isWideTopLevelPane(maxWidth)
        val horizontalPadding = ShelfGrid.horizontalPadding(wide)
        val gridSpacing = ShelfGrid.spacing(maxWidth)
        val compactCard = ShelfGrid.usesCompactOverlay(maxWidth, wide)
        val columns = GridCells.Fixed(
            if (state.compactLayout) ShelfGrid.columns(maxWidth, wide)
            else ShelfGrid.horizontalColumns(maxWidth, wide)
        )
        MouseDragLazyVerticalGrid(
            columns = columns, state = grid, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 4.dp,
                bottom = 24.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(gridSpacing),
            verticalArrangement = Arrangement.spacedBy(gridSpacing)
        ) {
            item(key = "filters", span = { GridItemSpan(maxLineSpan) }) { header() }
            items(results, key = { it.pathWord }) { comic ->
                CompositionLocalProvider(LocalFallbackCards provides window.fallbackKeys) {
                    if (state.compactLayout) ComicCard(
                        name = comic.name,
                        cover = comic.cover,
                        subtitle = comic.author?.firstOrNull()?.name,
                        comicPathWord = comic.pathWord,
                        enableExpansion = enableExpansion,
                        compactOverlay = compactCard,
                        sharedTransitionKey = "$transitionGroup:${comic.pathWord}",
                        onClick = { onComic(comic.pathWord) }
                    ) else com.rchdliang.copymanga_neo.multiplatform.ui.components.HorizontalComicCard(
                        comic = comic,
                        transitionKey = "$transitionGroup:${comic.pathWord}",
                        onClick = { onComic(comic.pathWord) }
                    )
                }
            }
            item(key = "status", span = { GridItemSpan(maxLineSpan) }) {
                val error = state.loadMoreError ?: state.error
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when {
                        state.isRefreshing -> Unit
                        state.isLoading && state.searchResults.isEmpty() -> {
                            Spacer(Modifier.height(32.dp)); LoadingIndicator()
                        }

                        state.isLoadingMore -> LoadingIndicator()
                        error != null -> {
                            Icon(
                                Icons.Default.Warning,
                                null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Text(
                                error,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            FilledTonalButton(onClick = loadingAction(if (state.loadMoreError != null) onMore else onRetry)) {
                                Text("重试", color = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }

                        results.isEmpty() && !state.hasMore -> EmptyContent(
                            icon = Icons.Outlined.SearchOff,
                            title = if (state.isKeywordSearch) "没有找到相关漫画" else "暂无作品",
                            description = if (state.isKeywordSearch) "试试其他关键词。" else "试试其他筛选条件。"
                        )

                        state.hasMore -> TextButton(onClick = loadingAction { limit?.reset(); onMore() }) {
                            Text(
                                "加载更多",
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        !state.isLoading -> Text(
                            "已显示全部结果", color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

/** 保留简化横卡包装实现，供后续用户自定义卡片样式偏好切换使用。 */
@Composable
internal fun SearchComicCard(comic: ComicSummary, onClick: () -> Unit, transitionKey: String = "search:${comic.pathWord}") {
    SearchBookRow(
        name = comic.name, cover = comic.cover,
        authors = comic.author?.joinToString { it.name }.orEmpty(),
        transitionKey = transitionKey, pathWord = comic.pathWord,
        onClick = onClick,
        popularity = comic.popular?.toCompactLocale() ?: "--"
    )
}

/** 保留简化横卡实现（漫画和小说搜索共用），供后续用户自定义卡片样式偏好切换使用。 */
@Composable
internal fun SearchBookRow(
    name: String, cover: String?, authors: String,
    transitionKey: String, pathWord: String, onClick: () -> Unit,
    popularity: String? = null
) {
    val visibility = com.rchdliang.copymanga_neo.multiplatform.ui.components.comicVisibility(pathWord)
    if (visibility == com.rchdliang.copymanga_neo.domain.model.ComicCoverVisibility.PENDING) {
        com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicPending(
            pathWord,
            Modifier
                .fillMaxWidth()
                .height(136.dp)
                .clip(MaterialTheme.shapes.medium)
        )
        return
    }
    val click = rememberComicSharedTransitionClick(
        transitionKey, pathWord, cover, name, authors, onClick
    )
    Box(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = click)
    ) {
        Surface(
            Modifier
                .comicContainerSharedBounds(transitionKey)
                .matchParentSize(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {}
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicCoverImage(
                path = pathWord, model = cover, contentDescription = name,
                modifier = Modifier
                    .width(84.dp)
                    .aspectRatio(3f / 4f)
                    .comicCoverSharedElement(transitionKey)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentScale = ContentScale.Crop
            )
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 112.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    metadataText(name), color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (authors.isNotBlank()) Text(
                    authors,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.weight(1f))
                if (popularity != null) Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Default.LocalFireDepartment, null, Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        popularity,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

private fun previewSearchState(discovery: Boolean = false): SearchUiState = SearchUiState(
    total = if (discovery) 43826 else 126,
    query = if (discovery) "" else "大小姐",
    submittedQuery = if (discovery) "" else "大小姐",
    discoveryOptions = ComicFilterDefaults.options,
    searchResults = (1..6).map { index ->
        ComicSummary(
            name = if (index == 1) "大小姐情窦未开" else "漫长旅途中的故事 第 $index 卷",
            pathWord = "search-preview-$index", cover = "preview",
            author = listOf(Author("作者 $index", null)), popular = 12345 * index,
            females = null, males = null, theme = null, authorAlias = null
        )
    }
)

@Preview(showBackground = true, showSystemUi = true, widthDp = 360, heightDp = 800, name = "手机")
@Preview(showBackground = true, showSystemUi = true, widthDp = 1000, heightDp = 800, name = "平板")
@Target(AnnotationTarget.FUNCTION)
private annotation class SearchDevicePreviews

/** 静态数据复用真实组件，布局和排序可在交互预览中切换。 */
@Composable
private fun SearchPreview(state: SearchUiState) {
    var current by remember { mutableStateOf(state) }
    CopyManga_NeoTheme {
        SearchScreen(
            uiState = current,
            onQueryChange = { current = current.copy(query = it) },
            onSearch = { current = current.copy(query = it, submittedQuery = it.trim()) },
            onClear = { current = current.copy(query = "", submittedQuery = "") },
            onQueryTypeChange = { current = current.copy(queryType = it) },
            onComicClick = {},
            onDiscoveryThemeSelected = {
                current = current.copy(query = "", submittedQuery = "", selectedDiscoveryTheme = it)
            },
            onDiscoveryTopSelected = { current = current.copy(selectedDiscoveryTop = it) },
            onLayoutToggle = { current = current.copy(compactLayout = !current.compactLayout) },
            onOrderingSelected = { current = current.copy(ordering = it) }
        )
    }
}

@SearchDevicePreviews
@Preview(
    showBackground = true, showSystemUi = true, widthDp = 1000, heightDp = 800,
    uiMode = 0x20, name = "平板深色"
)
@Composable
private fun DiscoveryListPreview() = SearchPreview(previewSearchState(discovery = true))

@SearchDevicePreviews
@Composable
private fun KeywordResultsPreview() = SearchPreview(previewSearchState())

@SearchDevicePreviews
@Composable
private fun CompactResultsPreview() = SearchPreview(previewSearchState().copy(compactLayout = true))

@SearchDevicePreviews
@Composable
private fun SearchLoadingPreview() = SearchPreview(
    SearchUiState(
        query = "大小姐", submittedQuery = "大小姐",
        discoveryOptions = ComicFilterDefaults.options, isLoading = true
    )
)

@SearchDevicePreviews
@Composable
private fun SearchErrorPreview() = SearchPreview(
    SearchUiState(
        query = "大小姐", submittedQuery = "大小姐",
        discoveryOptions = ComicFilterDefaults.options, error = "暂时无法连接，请稍后重试"
    )
)
