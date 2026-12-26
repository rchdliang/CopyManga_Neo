package com.rchdliang.copymanga_neo.multiplatform.ui.explore

import com.rchdliang.copymanga_neo.multiplatform.ui.components.rememberPageLimit
import com.rchdliang.copymanga_neo.multiplatform.ui.components.visibleComics
import com.rchdliang.copymanga_neo.multiplatform.ui.components.rememberPagerSelection
import com.rchdliang.copymanga_neo.multiplatform.ui.components.loadingAction

import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyRow
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyVerticalGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.horizontalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText
import com.rchdliang.copymanga_neo.multiplatform.ui.components.mouseDragScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.rememberScrollState

import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SearchOff
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBar
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ExpressivePullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.model.ComicFilterOption
import com.rchdliang.copymanga_neo.domain.model.ComicTopic
import com.rchdliang.copymanga_neo.domain.model.ShareTarget
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicCard
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ShareAction
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ShelfGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.isWideTopLevelPane
import kotlinx.coroutines.flow.distinctUntilChanged

/** 排行、更新、专题和筛选共用的漫画发现页面。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ComicExploreScreen(
    onComicClick: (String) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenTopic: (ComicTopic) -> Unit,
    viewModel: ComicExploreViewModel
) {
    ActiveRouteLaunchedEffect(viewModel) { viewModel.start() }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ComicExploreContent(
        state = state,
        onComicClick = onComicClick,
        onNavigateBack = onNavigateBack,
        onOpenTopic = onOpenTopic,
        onRefresh = viewModel::refresh,
        onPullToRefresh = viewModel::pullToRefresh,
        onLoadMore = viewModel::loadMore,
        onRankAudience = viewModel::selectRankAudience,
        onRankPeriod = viewModel::selectRankPeriod,
        onTop = viewModel::selectTop,
        onTheme = viewModel::selectTheme,
        onOrdering = viewModel::selectOrdering
    )
}

/** The original discovery layout, detached from lifecycle and dependency injection. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ComicExploreContent(
    state: ComicExploreUiState,
    onComicClick: (String) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenTopic: (ComicTopic) -> Unit,
    onRefresh: () -> Unit,
    onPullToRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onRankAudience: (String) -> Unit,
    onRankPeriod: (String) -> Unit,
    onTop: (String?) -> Unit,
    onTheme: (String?) -> Unit,
    onOrdering: (String) -> Unit
) {
    val isRanks = state.topic == null && state.section == ExploreSection.RANKS
    val gridState = rememberLazyGridState()
    val criteria = listOf(state.section.name, state.topic?.pathWord.orEmpty(), state.theme.orEmpty(),
        state.top.orEmpty(), state.ordering)
    var appliedCriteria by rememberSaveable { mutableStateOf(criteria) }
    LaunchedEffect(isRanks, criteria) {
        if (!isRanks && appliedCriteria != criteria) {
            gridState.scrollToItem(0)
            appliedCriteria = criteria
        }
    }

    val initialRankPage = RankPeriodOptions.indexOfFirst { it.first == state.rankPeriod }.coerceAtLeast(0)
    val rankPagerState = rememberPagerState(initialPage = initialRankPage) { RankPeriodOptions.size }
    val selectRankPage = rememberPagerSelection(rankPagerState, animated = false)
    val selectPeriod: (String) -> Unit = { period ->
        val index = RankPeriodOptions.indexOfFirst { it.first == period }
        if (index >= 0) selectRankPage(index)
    }
    val currentOnRankPeriod by rememberUpdatedState(onRankPeriod)
    LaunchedEffect(isRanks, rankPagerState, state.rankPeriod) {
        if (!isRanks) return@LaunchedEffect
        val selectedPage = RankPeriodOptions.indexOfFirst { it.first == state.rankPeriod }.coerceAtLeast(0)
        if (rankPagerState.settledPage != selectedPage) {
            rankPagerState.scrollToPage(selectedPage)
        }
        snapshotFlow { rankPagerState.settledPage }.collect { page ->
            val settledPeriod = RankPeriodOptions.getOrNull(page)?.first ?: return@collect
            if (settledPeriod != state.rankPeriod) {
                currentOnRankPeriod(settledPeriod)
            }
        }
    }
    val activeRankPeriod = if (isRanks) {
        RankPeriodOptions.getOrNull(rankPagerState.currentPage)?.first ?: state.rankPeriod
    } else {
        state.rankPeriod
    }
    val activeRefreshing = if (isRanks) {
        state.rankPage(activeRankPeriod).isRefreshing
    } else {
        state.isRefreshing
    }

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        topBar = {
            // 仅外移导航与操作图标以对齐正文基准线，保持顶栏背景铺满屏幕。
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = isWideTopLevelPane(maxWidth)
                val horizontalPadding = ShelfGrid.horizontalPadding(wide)
                val extraEdgeInset = (horizontalPadding - 16.dp).coerceAtLeast(0.dp)
                Column(Modifier.fillMaxWidth()) {
                    TopAppBar(
                        title = {
                            if (isRanks) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        state.section.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val nextAudience = if (state.rankAudience == "male") "female" else "male"
                                    Text(
                                        text = if (state.rankAudience == "male") "男榜" else "女榜",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        modifier = Modifier
                                            .clip(MaterialTheme.shapes.small)
                                            .clickable(
                                                role = Role.Button,
                                                onClickLabel = if (nextAudience == "female") "切换至女榜" else "切换至男榜"
                                            ) { onRankAudience(nextAudience) }
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                    )
                                }
                            } else {
                                Text(
                                    if (state.topic != null) "专题" else state.section.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        },
                        actions = {
                            if (isRanks && wide) {
                                RankPeriodButtonGroup(
                                    selectedPeriod = activeRankPeriod,
                                    onPeriodSelected = selectPeriod,
                                    compact = false,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                            }
                            val topic = state.topic
                            val target = if (topic != null) {
                                ShareTarget.topic(topic.pathWord, topic.title.ifBlank { "漫画专题" })
                            } else when (state.section) {
                                ExploreSection.RANKS -> ShareTarget.rank(
                                    state.rankAudience,
                                    activeRankPeriod
                                )

                                ExploreSection.RECOMMENDED -> ShareTarget.page(
                                    "recommend",
                                    state.section.title
                                )

                                ExploreSection.NEWEST -> ShareTarget.page("newest", state.section.title)
                                ExploreSection.TOPICS -> ShareTarget.page("topic", state.section.title)
                                ExploreSection.FINISHED -> ShareTarget.comics(
                                    state.section.title,
                                    top = "finish"
                                )

                                ExploreSection.FILTER -> ShareTarget.comics(
                                    state.section.title, state.theme, state.top, state.ordering
                                )
                            }
                            Box(Modifier.padding(end = extraEdgeInset)) {
                                ShareAction(target)
                            }
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = onNavigateBack,
                                modifier = Modifier.padding(start = extraEdgeInset)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "返回",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    )
                    if (isRanks && !wide) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScrollWithMouse(rememberScrollState())
                                .padding(
                                    start = horizontalPadding,
                                    end = horizontalPadding,
                                    bottom = 8.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RankPeriodButtonGroup(
                                selectedPeriod = activeRankPeriod,
                                onPeriodSelected = selectPeriod,
                                compact = true
                            )
                        }
                    }
                    if (isRanks) {
                        HorizontalDivider(
                            modifier = if (wide) Modifier.padding(horizontal = horizontalPadding) else Modifier,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        )
                    }
                }
            }
        }
    ) { padding ->
        ExpressivePullToRefreshBox(
            isRefreshing = activeRefreshing,
            onRefresh = onPullToRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxSize()
            ) {
                val preloadPaths = if (isRanks) {
                    state.rankPage(activeRankPeriod).comics.map { it.pathWord }
                } else {
                    state.comics.map { it.pathWord }
                }
                com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicPreloadEffect(preloadPaths)
                val wide = isWideTopLevelPane(maxWidth)
                val horizontalCards = state.topic != null || state.section in setOf(
                    ExploreSection.RECOMMENDED,
                    ExploreSection.NEWEST,
                    ExploreSection.FINISHED,
                    ExploreSection.RANKS
                )
                val comics = visibleComics(state.comics, detailed = horizontalCards)
                val topicsOnly = state.topic == null && state.section == ExploreSection.TOPICS
                val horizontalPadding = ShelfGrid.horizontalPadding(wide)
                val gridSpacing = ShelfGrid.spacing(maxWidth)
                val verticalSpacing = gridSpacing
                val contentWidth = (maxWidth - horizontalPadding * 2).coerceAtLeast(0.dp)
                val columns = when {
                    topicsOnly -> (contentWidth / 360.dp).toInt().coerceAtLeast(1)
                    horizontalCards -> ShelfGrid.horizontalColumns(maxWidth, wide)
                    else -> ShelfGrid.columns(maxWidth, wide)
                }
                val compactCard = ShelfGrid.usesCompactOverlay(maxWidth, wide)
                if (isRanks) {
                    val flingBehavior = PagerDefaults.flingBehavior(rankPagerState)
                    HorizontalPager(
                        state = rankPagerState,
                        flingBehavior = flingBehavior,
                        modifier = Modifier
                            .fillMaxSize()
                            .mouseDragScroll(rankPagerState, Orientation.Horizontal, flingBehavior = flingBehavior)
                    ) { page ->
                        val period = RankPeriodOptions[page].first
                        val pageState = state.rankPage(period)
                        val ranked = visibleComics(pageState.comics, detailed = true)
                        val positions = remember(pageState.comics) {
                            pageState.comics.mapIndexed { index, book -> book.pathWord to index + 1 }.toMap()
                        }
                        val pageGridState = key(state.rankAudience) { rememberLazyGridState() }
                        val isActivePage = period == state.rankPeriod
                        val limit = rememberPageLimit(state.rankAudience to period, pageState.isLoading)
                        val paused = limit?.paused(pageState.comics, ranked) == true
                        ActiveRouteLaunchedEffect(
                            isActivePage, paused, limit,
                            pageState.nextOffset,
                            pageState.isLoading,
                            pageState.isLoadingMore,
                            pageState.error,
                            columns
                        ) {
                            if (isActivePage && !paused && pageState.nextOffset != null &&
                                !pageState.isLoading && !pageState.isLoadingMore && pageState.error == null
                            ) {
                                snapshotFlow {
                                    val layout = pageGridState.layoutInfo
                                    layout.totalItemsCount > 0 && (layout.visibleItemsInfo.lastOrNull()?.index
                                        ?: -1) >= layout.totalItemsCount - columns * 2 - 1
                                }.distinctUntilChanged()
                                    .collect { nearEnd -> if (nearEnd) {
                                        limit?.requested(pageState.comics.size)
                                        onLoadMore()
                                    } }
                            }
                        }
                        MouseDragLazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            state = pageGridState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = horizontalPadding,
                                end = horizontalPadding,
                                top = if (wide) 16.dp else 12.dp,
                                bottom = 24.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                            verticalArrangement = Arrangement.spacedBy(verticalSpacing)
                        ) {
                            if (pageState.isLoading && !pageState.isRefreshing) {
                                item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp),
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        LoadingIndicator()
                                    }
                                }
                            }
                            if (pageState.error != null && pageState.comics.isEmpty()) {
                                item(key = "error", span = { GridItemSpan(maxLineSpan) }) {
                                    ErrorMessage(pageState.error, onRefresh)
                                }
                            }
                            if (!pageState.isLoading && pageState.error == null && ranked.isEmpty() && pageState.nextOffset == null) {
                                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                                    EmptyContent(
                                        icon = Icons.Outlined.SearchOff,
                                        title = "暂无内容",
                                        description = "试试其他分类或筛选条件。"
                                    )
                                }
                            }
                            itemsIndexed(
                                ranked,
                                key = { _, comic -> "comic:${comic.pathWord}" }
                            ) { index, comic ->
                                com.rchdliang.copymanga_neo.multiplatform.ui.components.HorizontalComicCard(
                                    comic,
                                    "explore-ranks-$period:${comic.pathWord}",
                                    { onComicClick(comic.pathWord) },
                                    rank = positions[comic.pathWord] ?: (index + 1)
                                )
                            }
                            if (pageState.nextOffset != null || pageState.isLoadingMore ||
                                (pageState.error != null && pageState.comics.isNotEmpty())
                            ) {
                                item(key = "pagination", span = { GridItemSpan(maxLineSpan) }) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        if (pageState.isLoadingMore) LoadingIndicator()
                                        else TextButton(
                                            onClick = loadingAction {
                                                limit?.reset()
                                                if (pageState.nextOffset != null) onLoadMore()
                                                else onPullToRefresh()
                                            },
                                            enabled = !pageState.isLoading
                                        ) {
                                            Text(
                                                if (pageState.error != null) "重试加载" else "加载更多",
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val limit = rememberPageLimit(
                        listOf(state.section, state.topic, state.theme, state.top, state.ordering), state.isLoading
                    ).takeUnless { topicsOnly }
                    val paused = limit?.paused(state.comics, comics) == true
                    ActiveRouteLaunchedEffect(
                        paused, limit, state.nextOffset,
                        state.isLoading,
                        state.isLoadingMore,
                        state.error,
                        columns
                    ) {
                        if (!paused && state.nextOffset != null && !state.isLoading && !state.isLoadingMore && state.error == null) {
                            snapshotFlow {
                                val layout = gridState.layoutInfo
                                layout.totalItemsCount > 0 && (layout.visibleItemsInfo.lastOrNull()?.index
                                    ?: -1) >=
                                        layout.totalItemsCount - columns * 2 - 1
                            }.distinctUntilChanged()
                                .collect { nearEnd -> if (nearEnd) {
                                    limit?.requested(state.comics.size)
                                    onLoadMore()
                                } }
                        }
                    }
                    MouseDragLazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = horizontalPadding,
                            end = horizontalPadding,
                            top = if (wide) 16.dp else 12.dp,
                            bottom = 24.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                        verticalArrangement = Arrangement.spacedBy(verticalSpacing)
                    ) {
                        state.topic?.let { topic ->
                            item(key = "topic_header", span = { GridItemSpan(maxLineSpan) }) {
                                TopicDetailHeader(topic)
                            }
                            item(key = "topic_comics_title", span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    "专题漫画",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        if (state.topic == null && state.section == ExploreSection.FILTER) {
                            item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
                                FilterChoices(state, onTop, onTheme, onOrdering)
                            }
                        }
                        if (state.isLoading && !state.isRefreshing) {
                            item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    LoadingIndicator()
                                }
                            }
                        }
                        if (state.error != null && state.comics.isEmpty() && state.topics.isEmpty()) {
                            item(
                                key = "error",
                                span = { GridItemSpan(maxLineSpan) }) {
                                ErrorMessage(
                                    state.error.orEmpty(),
                                    onRefresh
                                )
                            }
                        }
                        if (!state.isLoading && state.error == null && comics.isEmpty() && state.nextOffset == null && state.topics.isEmpty()) {
                            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                                EmptyContent(
                                    icon = Icons.Outlined.SearchOff,
                                    title = "暂无内容",
                                    description = "试试其他分类或筛选条件。"
                                )
                            }
                        }
                        if (state.topic == null && state.section == ExploreSection.TOPICS) {
                            items(state.topics, key = { "topic:${it.pathWord}" }) { topic ->
                                TopicCard(topic = topic, onClick = { onOpenTopic(topic) })
                            }
                        } else {
                            itemsIndexed(
                                comics,
                                key = { _, comic -> "comic:${comic.pathWord}" }) { _, comic ->
                                if (horizontalCards) {
                                    com.rchdliang.copymanga_neo.multiplatform.ui.components.HorizontalComicCard(
                                        comic,
                                        if (state.topic != null) "explore-${state.section.route}:${comic.pathWord}"
                                        else "explore:${comic.pathWord}",
                                        { onComicClick(comic.pathWord) }
                                    )
                                } else ComicCard(
                                    name = comic.name,
                                    cover = comic.cover,
                                    subtitle = comic.author?.firstOrNull()?.name,
                                    sharedTransitionKey = "explore-${state.section.route}:${comic.pathWord}",
                                    comicPathWord = comic.pathWord,
                                    compactOverlay = compactCard,
                                    onClick = { onComicClick(comic.pathWord) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        if (state.nextOffset != null || state.isLoadingMore || state.error != null &&
                            (state.comics.isNotEmpty() || state.topics.isNotEmpty())
                        ) {
                            item(key = "pagination", span = { GridItemSpan(maxLineSpan) }) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    if (state.isLoadingMore) LoadingIndicator()
                                    else TextButton(
                                        onClick = loadingAction {
                                            limit?.reset()
                                            if (state.nextOffset != null) onLoadMore()
                                            else onPullToRefresh()
                                        },
                                        enabled = !state.isLoading
                                    ) {
                                        Text(
                                            if (state.error != null) "重试加载" else "加载更多",
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RankPeriodButtonGroup(
    selectedPeriod: String,
    onPeriodSelected: (String) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
    unselectedContainerColor: Color = MaterialTheme.colorScheme.surfaceContainer
) {
    val colors = ToggleButtonDefaults.colors(
        containerColor = unselectedContainerColor,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer
    )
    val buttonHeight = if (compact) 32.dp else 34.dp
    val horizontalPadding = if (compact) 12.dp else 14.dp
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 36.dp) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            RankPeriodOptions.forEachIndexed { index, (period, label) ->
                val checked = selectedPeriod == period
                ToggleButton(
                    checked = checked,
                    onCheckedChange = { if (it) onPeriodSelected(period) },
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        RankPeriodOptions.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    colors = colors,
                    contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 0.dp),
                    modifier = Modifier
                        .height(buttonHeight)
                        .semantics { role = Role.RadioButton }
                ) {
                    Text(
                        text = label,
                        maxLines = 1,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
                        color = LocalContentColor.current
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterChoices(state: ComicExploreUiState, onTop: (String?) -> Unit, onTheme: (String?) -> Unit, onOrdering: (String) -> Unit) {
    Column {
        state.filterError?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        val options = state.filters
        OptionRow(
            "类型", listOf(ComicFilterOption("全部", "")) + options?.tops.orEmpty(),
            state.top.orEmpty()
        ) { onTop(it.ifEmpty { null }) }
        OptionRow(
            "题材", listOf(ComicFilterOption("全部", "")) + options?.themes.orEmpty(),
            state.theme.orEmpty()
        ) { onTheme(it.ifEmpty { null }) }
        OptionRow(
            "排序",
            options?.orderings.orEmpty()
                .ifEmpty { listOf(ComicFilterOption("最近更新", "-datetime_updated")) },
            state.ordering,
            onOrdering
        )
    }
}

@Composable
private fun OptionRow(
    title: String,
    options: List<ComicFilterOption>,
    selected: String,
    onSelect: (String) -> Unit
) {
    if (options.isEmpty()) return
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface
    )
    MouseDragLazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options, key = { it.pathWord }) { option ->
            FilterChip(
                selected = selected == option.pathWord,
                enabled = option.enabled,
                onClick = { onSelect(option.pathWord) },
                label = {
                    Text(
                        metadataText(option.label),
                        color = if (option.enabled) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    )
                }
            )
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun TopicCard(topic: ComicTopic, onClick: () -> Unit) {
    com.rchdliang.copymanga_neo.multiplatform.ui.components.TopicCard(topic, onClick, Modifier.fillMaxWidth())
}

@Composable
private fun ErrorMessage(message: String, onRetry: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp)
    ) {
        Text(
            message,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium
        )
        TextButton(onClick = loadingAction(onRetry)) { Text("重试", color = MaterialTheme.colorScheme.primary) }
    }
}
