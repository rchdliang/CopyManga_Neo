package com.rchdliang.copymanga_neo.multiplatform.ui.explore

import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyRow
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyVerticalGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.horizontalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SearchOff
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ExpressivePullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    val gridState = rememberLazyGridState()
    val criteria = listOf(state.section.name, state.topic?.pathWord.orEmpty(), state.theme.orEmpty(),
        state.top.orEmpty(), state.ordering, state.rankAudience, state.rankPeriod)
    var appliedCriteria by rememberSaveable { mutableStateOf(criteria) }
    LaunchedEffect(criteria) {
        if (appliedCriteria != criteria) { gridState.scrollToItem(0); appliedCriteria = criteria }
    }

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        topBar = {
            // 仅外移导航与操作图标以对齐正文基准线，保持顶栏背景铺满屏幕。
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = isWideTopLevelPane(maxWidth)
                val extraEdgeInset = (ShelfGrid.horizontalPadding(wide) - 16.dp).coerceAtLeast(0.dp)
                TopAppBar(
                    title = {
                        Text(
                            if (state.topic != null) "专题" else state.section.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    actions = {
                        val topic = state.topic
                        val target = if (topic != null) {
                            ShareTarget.topic(topic.pathWord, topic.title.ifBlank { "漫画专题" })
                        } else when (state.section) {
                            ExploreSection.RANKS -> ShareTarget.rank(
                                state.rankAudience,
                                state.rankPeriod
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
            }
        }
    ) { padding ->
        ExpressivePullToRefreshBox(
            isRefreshing = state.isRefreshing,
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
                com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicPreloadEffect(state.comics.map { it.pathWord })
                val wide = isWideTopLevelPane(maxWidth)
                val horizontalCards = state.topic != null || state.section in setOf(
                    ExploreSection.RECOMMENDED,
                    ExploreSection.NEWEST,
                    ExploreSection.FINISHED,
                    ExploreSection.RANKS
                )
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
                ActiveRouteLaunchedEffect(
                    state.nextOffset,
                    state.isLoading,
                    state.isLoadingMore,
                    state.error,
                    columns
                ) {
                    if (state.nextOffset != null && !state.isLoading && !state.isLoadingMore && state.error == null) {
                        snapshotFlow {
                            val layout = gridState.layoutInfo
                            layout.totalItemsCount > 0 && (layout.visibleItemsInfo.lastOrNull()?.index
                                ?: -1) >=
                                    layout.totalItemsCount - columns * 2 - 1
                        }.distinctUntilChanged()
                            .collect { nearEnd -> if (nearEnd) onLoadMore() }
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
                    if (state.topic == null && state.section == ExploreSection.RANKS) {
                        item(key = "ranks", span = { GridItemSpan(maxLineSpan) }) {
                            RankChoices(state, onRankAudience, onRankPeriod)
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
                    if (!state.isLoading && state.error == null && state.comics.isEmpty() && state.topics.isEmpty()) {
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
                            state.comics,
                            key = { _, comic -> "comic:${comic.pathWord}" }) { index, comic ->
                            if (horizontalCards) {
                                com.rchdliang.copymanga_neo.multiplatform.ui.components.HorizontalComicCard(
                                    comic,
                                    if (state.topic != null) "explore-${state.section.route}:${comic.pathWord}"
                                    else "explore:${comic.pathWord}",
                                    { onComicClick(comic.pathWord) },
                                    rank = if (state.topic == null && state.section == ExploreSection.RANKS) index + 1 else null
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
                                    onClick = {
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

@Composable
private fun RankChoices(state: ComicExploreUiState, onRankAudience: (String) -> Unit, onRankPeriod: (String) -> Unit) {
    val audiences = listOf(ComicFilterOption("男榜", "male"), ComicFilterOption("女榜", "female"))
    val periods = listOf(
        ComicFilterOption("日榜", "day"), ComicFilterOption("周榜", "week"),
        ComicFilterOption("月榜", "month"), ComicFilterOption("总榜", "total")
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 600.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScrollWithMouse(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                InlineOptionGroup("受众", audiences, state.rankAudience, onRankAudience)
                Text("·", color = MaterialTheme.colorScheme.outline, style = MaterialTheme.typography.titleMedium)
                InlineOptionGroup("时间", periods, state.rankPeriod, onRankPeriod)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScrollWithMouse(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InlineOptionGroup("受众", audiences, state.rankAudience, onRankAudience)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScrollWithMouse(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InlineOptionGroup("时间", periods, state.rankPeriod, onRankPeriod)
                }
            }
        }
    }
}

@Composable
private fun InlineOptionGroup(
    title: String,
    options: List<ComicFilterOption>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 4.dp)
        )
        options.forEach { option ->
            FilterChip(
                selected = selected == option.pathWord,
                enabled = option.enabled,
                onClick = { onSelect(option.pathWord) },
                label = {
                    Text(
                        metadataText(option.label),
                        maxLines = 1,
                        color = if (option.enabled) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    )
                }
            )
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
        TextButton(onClick = onRetry) { Text("重试", color = MaterialTheme.colorScheme.primary) }
    }
}
