package com.rchdliang.copymanga_neo.multiplatform.ui.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalFallbackCards
import com.rchdliang.copymanga_neo.multiplatform.ui.components.comicWindow
import com.rchdliang.copymanga_neo.multiplatform.ui.components.novelWindow
import com.rchdliang.copymanga_neo.multiplatform.ui.components.rememberPageLimit
import com.rchdliang.copymanga_neo.multiplatform.ui.components.visibleComics
import com.rchdliang.copymanga_neo.multiplatform.ui.components.loadingAction

import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyRow
import com.rchdliang.copymanga_neo.multiplatform.ui.components.horizontalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.components.verticalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import com.rchdliang.copymanga_neo.multiplatform.ui.explore.RankPeriodButtonGroup
import com.rchdliang.copymanga_neo.multiplatform.app.LocalRailTransition
import com.rchdliang.copymanga_neo.multiplatform.app.LocalStartupTrace
import com.rchdliang.copymanga_neo.multiplatform.app.NavigationAvatar
import com.rchdliang.copymanga_neo.multiplatform.app.startupDraw
import com.rchdliang.copymanga_neo.multiplatform.app.startupLayout
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppAlertDialog
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarState
import androidx.compose.material3.rememberTopAppBarState
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ExpressivePullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.model.Author
import com.rchdliang.copymanga_neo.domain.model.ComicSummary
import com.rchdliang.copymanga_neo.domain.model.ComicTopic
import com.rchdliang.copymanga_neo.domain.repository.RiskControlNotice
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicCard
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalToastHost
import com.rchdliang.copymanga_neo.multiplatform.ui.components.NovelTransitionCard
import com.rchdliang.copymanga_neo.multiplatform.ui.components.TopicCard
import com.rchdliang.copymanga_neo.multiplatform.ui.components.comicCardMinWidth
import com.rchdliang.copymanga_neo.multiplatform.ui.components.isCompactComicCard
import com.rchdliang.copymanga_neo.multiplatform.ui.components.isCompactComicWindow
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlin.math.floor

/**
 * 首页屏幕
 */

@ExperimentalMaterial3ExpressiveApi
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    novelViewModel: HomeNovelViewModel,
    onComicClick: (String) -> Unit,
    onNavigateToSearch: () -> Unit = {},
    onNavigateToExplore: (String) -> Unit = {},
    onNavigateToDownloads: () -> Unit = {},
    onNavigateToTopic: (String, String) -> Unit = { _, _ -> },
    onNavigateToNovel: (String?) -> Unit = {},
    loggedIn: Boolean = false,
    avatar: String? = null,
    onNavigateToProfile: () -> Unit = {},
) {
    val startupTrace = LocalStartupTrace.current
    val finishComposition = startupTrace.begin("home_screen_compose")
    ActiveRouteLaunchedEffect(viewModel, novelViewModel) {
        startupTrace.mark("home_route_effect")
        viewModel.start(); novelViewModel.start()
    }
    val novels by novelViewModel.state.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val toastHost = LocalToastHost.current

    ActiveRouteLaunchedEffect(uiState.toastMessage) {
        uiState.toastMessage?.let {
            toastHost.showToast(it)
            viewModel.clearToastMessage()
        }
    }

    if (uiState.showRiskDialog) {
        HomeRiskControlDialog(
            reason = uiState.riskControl?.reason.orEmpty(),
            onDismiss = viewModel::dismissRiskDialog,
            onNavigateToDownloads = onNavigateToDownloads
        )
    }

    HomeContent(
        uiState = uiState,
        modifier = Modifier.startupDraw(startupTrace, "home_first_draw").startupDraw(startupTrace, if (uiState.isLoading) "home_loading_draw"
            else if (uiState.error != null || uiState.riskControl != null) "home_error_draw" else "home_content_draw"),
        onComicClick = onComicClick,
        onNavigateToSearch = onNavigateToSearch,
        onNavigateToExplore = onNavigateToExplore,
        onNavigateToTopic = onNavigateToTopic,
        onLoadMoreTopics = viewModel::loadMoreTopics,
        onRefresh = { viewModel.loadComics(); novelViewModel.retry() },
        novels = novels, onNovelRetry = novelViewModel::retry,
        onNovelClick = { onNavigateToNovel(it) },
        onMoreNovels = { onNavigateToNovel(null) },
        onViewportChanged = viewModel::onShelfViewportChanged,
        onLoadMore = viewModel::loadMore,
        onRankAudienceSelected = viewModel::selectRankAudience,
        onRankPeriodSelected = viewModel::selectRankPeriod,
        onRetryAfterRisk = viewModel::retryAfterRiskControl,
        onNavigateToDownloads = onNavigateToDownloads,
        loggedIn = loggedIn,
        avatar = avatar,
        onNavigateToProfile = onNavigateToProfile
    )
    finishComposition?.invoke()
}

/** 与页面状态分离，运行时和 Preview 共用同一个风控弹窗。 */
@Composable
private fun HomeRiskControlDialog(
    reason: String,
    onDismiss: () -> Unit,
    onNavigateToDownloads: () -> Unit
) {
    if (LocalRouteActive.current) AppAlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text("已触发风控", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Text(
                "访问受限，已暂停联网。稍后重试。\n\n$reason",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("知道了", color = MaterialTheme.colorScheme.primary)
            }
        },
//        dismissButton = {
//            TextButton(onClick = {
//                onDismiss()
//                onNavigateToDownloads()
//            }) { Text("查看本地下载", color = MaterialTheme.colorScheme.primary) }
//        }
    )
}

/**
 * 首页纯 UI 内容，便于 Preview 在不创建 Hilt ViewModel 的情况下展示完整页面。
 */
@OptIn(ExperimentalMaterial3Api::class)
@ExperimentalMaterial3ExpressiveApi
@Composable
fun HomeContent(
    uiState: HomeUiState,
    onComicClick: (String) -> Unit,
    onNavigateToSearch: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToExplore: (String) -> Unit = {},
    onRefresh: () -> Unit,
    onNavigateToTopic: (String, String) -> Unit = { _, _ -> },
    onLoadMoreTopics: () -> Unit = {},
    onViewportChanged: (HomeShelf, Int) -> Unit = { _, _ -> },
    onLoadMore: (HomeShelf, Boolean, Int) -> Unit = { _, _, _ -> },
    onRankAudienceSelected: (String) -> Unit = {},
    onRankPeriodSelected: (String) -> Unit = {},
    onRetryAfterRisk: () -> Unit = {},
    onNavigateToDownloads: () -> Unit = {},
    novels: HomeNovelUiState = HomeNovelUiState(loading = false),
    onNovelRetry: () -> Unit = {},
    onNovelClick: (String) -> Unit = {},
    onMoreNovels: () -> Unit = {},
    loggedIn: Boolean = false,
    avatar: String? = null,
    onNavigateToProfile: () -> Unit = {}
) {
    val trace = LocalStartupTrace.current
    val finishContent = trace.begin("home_content_compose")
    com.rchdliang.copymanga_neo.multiplatform.ui.components.NovelPreloadEffect(novels.books)
    com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicPreloadEffect(
        (uiState.recComicList + uiState.hotComics + uiState.newComics + uiState.finishComics + uiState.rankComics).map { it.pathWord },
        uiState.refreshRevision
    )
    // 页面持有滚动位置，刷新或暂时隐藏分区时保留各行的独立进度。
    val pageScroll = rememberScrollState()
    val recommendedScroll = rememberLazyListState()
    val hotScroll = rememberLazyListState()
    val newestScroll = rememberLazyListState()
    val ranks = visibleComics(uiState.rankComics)
    val ranksScroll = rememberLazyListState()
    val topicsScroll = rememberLazyListState()
    val finishedScroll = rememberLazyListState()
    val novelsScroll = rememberLazyListState()
    val rankCriteria = listOf(uiState.rankAudience, uiState.rankPeriod)
    var appliedRankCriteria by rememberSaveable { mutableStateOf(rankCriteria) }
    LaunchedEffect(rankCriteria) {
        if (appliedRankCriteria != rankCriteria) {
            ranksScroll.scrollToItem(0)
            appliedRankCriteria = rankCriteria
        }
    }
    val isRefreshing = uiState.isLoading || novels.loading
    // 网络结果与过滤流分开发布；过滤未就绪时保留固定分区，避免晚到内容插到当前锚点上方。
    val awaitingComics = uiState.error == null && (uiState.isLoading || !uiState.filterReady)
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val compact = isCompactComicWindow(windowWidth)
    val wide = LocalRailTransition.current != null || windowWidth >= 840.dp
    val outerHorizontalPadding = homeOuterPadding(compact, wide)
    val showRiskEmpty = uiState.riskControl != null && !uiState.hasComics && novels.books.isEmpty()
    val showErrorEmpty = uiState.error != null && !uiState.hasComics && novels.books.isEmpty()
    val collapsibleHeader = !wide && !showRiskEmpty && !showErrorEmpty
    val headerBarState = rememberTopAppBarState()
    val headerScope = rememberCoroutineScope()
    var headerSnapJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(collapsibleHeader) {
        if (!collapsibleHeader) {
            headerSnapJob?.cancel()
            headerBarState.heightOffset = 0f
        }
    }
    val headerScroll = remember(headerBarState, pageScroll, headerScope) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val limit = headerBarState.heightOffsetLimit
                if (limit == 0f || available.y == 0f) return Offset.Zero
                if (available.y < 0f && pageScroll.maxValue == 0) return Offset.Zero
                headerSnapJob?.cancel()
                val previous = headerBarState.heightOffset
                val next = previous + available.y
                headerBarState.heightOffset = next
                return Offset(0f, headerBarState.heightOffset - previous)
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val limit = headerBarState.heightOffsetLimit
                val offset = headerBarState.heightOffset
                if (limit == 0f || offset == 0f || offset == limit) return Velocity.Zero
                val target = when {
                    pageScroll.value == 0 -> 0f
                    available.y > 0f || consumed.y > 0f -> 0f
                    available.y < 0f || consumed.y < 0f -> limit
                    offset < limit * 0.5f -> limit
                    else -> 0f
                }
                headerSnapJob?.cancel()
                headerSnapJob = headerScope.launch {
                    animate(
                        initialValue = offset,
                        targetValue = target,
                        animationSpec = tween(durationMillis = 180)
                    ) { value, _ ->
                        headerBarState.heightOffset = value
                    }
                }
                return Velocity.Zero
            }
        }
    }

    val compactHeader: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .padding(
                    start = outerHorizontalPadding,
                    end = outerHorizontalPadding,
                    top = if (compact) 8.dp else 12.dp,
                    bottom = if (compact) 6.dp else 12.dp
                )
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)
        ) {
            SearchEntryBar(
                onClick = onNavigateToSearch,
                compact = compact,
                modifier = Modifier.weight(1f)
            )
            HomeAvatarButton(
                loggedIn = loggedIn,
                avatar = avatar,
                onClick = onNavigateToProfile,
                size = if (compact) 40.dp else 44.dp
            )
        }
    }

    Column(modifier = modifier.fillMaxSize().startupLayout(trace, "home")) {
        if (wide) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = outerHorizontalPadding,
                        end = outerHorizontalPadding,
                        top = 17.dp,
                        bottom = 14.dp
                    ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "首页",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SearchEntryBar(
                        onClick = onNavigateToSearch,
                        compact = false,
                        barHeight = 42.dp,
                        modifier = Modifier.width(340.dp)
                    )
                    HomeAvatarButton(
                        loggedIn = loggedIn,
                        avatar = avatar,
                        onClick = onNavigateToProfile,
                        size = 40.dp
                    )
                }
            }
        }

        ExpressivePullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (collapsibleHeader) Modifier.nestedScroll(headerScroll) else Modifier)
            ) {
                if (!wide) {
                    HomeCollapsibleHeader(
                        headerBarState = headerBarState,
                        showDivider = { collapsibleHeader && pageScroll.value > 0 },
                        content = compactHeader
                    )
                }
                when {
                    showRiskEmpty -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "当前网络已被风控", style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "联网已暂停，本地漫画仍可阅读。",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(Modifier.height(24.dp))
                        FilledTonalButton(onClick = onNavigateToDownloads) {
                            Text(
                                "查看本地下载",
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        TextButton(onClick = onRetryAfterRisk) {
                            Text("重试", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                showErrorEmpty -> {
                    val errorMsg = uiState.error
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "错误",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 32.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(Modifier.height(16.dp))
                        FilledTonalButton(
                            onClick = onRefresh,
                        ) { Text("重试", color = MaterialTheme.colorScheme.onSecondaryContainer) }
                    }
                }

                else -> {
                    HomeSectionList(
                        compact = compact,
                        topicCount = uiState.topics.size,
                        state = pageScroll,
                        modifier = Modifier
                            .fillMaxSize().startupLayout(trace, "home_list")
                            .padding(horizontal = outerHorizontalPadding),
                    ) { booksLayout, topicsLayout ->
                        val recommended = comicWindow(uiState.recComicList, uiState.refreshRevision, booksLayout.count) {
                            pageScroll.isScrollInProgress || recommendedScroll.isScrollInProgress
                        }
                        val hot = comicWindow(uiState.hotComics, uiState.refreshRevision, booksLayout.count) {
                            pageScroll.isScrollInProgress || hotScroll.isScrollInProgress
                        }
                        val newest = comicWindow(uiState.newComics, uiState.refreshRevision, booksLayout.count) {
                            pageScroll.isScrollInProgress || newestScroll.isScrollInProgress
                        }
                        val finished = comicWindow(uiState.finishComics, uiState.refreshRevision, booksLayout.count) {
                            pageScroll.isScrollInProgress || finishedScroll.isScrollInProgress
                        }
                        val visibleBooks = novelWindow(novels.books, novels.refreshRevision, booksLayout.count) {
                            pageScroll.isScrollInProgress || novelsScroll.isScrollInProgress
                        }
                        if (uiState.riskControl != null || uiState.error != null) {
                            key("home_refresh_error") {
                                val blocked = uiState.riskControl != null
                                Surface(
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            if (blocked) "已触发风控，联网已暂停"
                                            else "刷新失败 · ${uiState.error}",
                                            Modifier.weight(1f),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        TextButton(onClick = if (blocked) onRetryAfterRisk else onRefresh) {
                                            Text("重试")
                                        }
                                    }
                                }
                            }
                        }
                        uiState.filterWarning?.let { warning ->
                            key("filter_warning") {
                                Surface(
                                    shape = MaterialTheme.shapes.extraLarge,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            horizontal = if (compact) 0.dp else 8.dp,
                                            vertical = if (compact) 4.dp else 8.dp
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.Info, null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            warning, style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                        if (showHomeSection(
                                recommended.items.size,
                                awaitingComics,
                                uiState.paging[HomeShelf.RECOMMENDED]
                            )
                        ) key("recommended") {
                            HomeComicSection(
                                "漫画推荐",
                                recommended.items,
                                "home-recommended",
                                onComicClick,
                                listState = recommendedScroll,
                                rawComics = uiState.recComicList,
                                currentComics = recommended.current,
                                fallbackKeys = recommended.fallbackKeys,
                                revision = uiState.refreshRevision,
                                onMore = { onNavigateToExplore("recommended") },
                                shelf = HomeShelf.RECOMMENDED,
                                paging = uiState.paging[HomeShelf.RECOMMENDED],
                                initialLoading = awaitingComics && HomeShelf.RECOMMENDED !in uiState.readyShelves,
                                filterReady = HomeShelf.RECOMMENDED in uiState.readyShelves,
                                onViewportChanged = onViewportChanged,
                                onLoadMore = onLoadMore,
                                rowLayout = booksLayout,
                                compact = compact
                            )
                        }
                        key("novels") {
                            CompositionLocalProvider(LocalFallbackCards provides visibleBooks.fallbackKeys) {
                                HomeNovelSection(
                                    novels.copy(books = visibleBooks.items),
                                    onNovelClick,
                                    onMoreNovels,
                                    onNovelRetry,
                                    novelsScroll,
                                    rowLayout = booksLayout,
                                    compact = compact
                                )
                            }
                        }
                        if (showHomeSection(
                                hot.items.size,
                                awaitingComics
                            )
                        ) key("hot") {
                            HomeComicSection(
                                "热门更新",
                                hot.items,
                                "home-hot",
                                onComicClick,
                                listState = hotScroll,
                                rawComics = uiState.hotComics,
                                currentComics = hot.current,
                                fallbackKeys = hot.fallbackKeys,
                                revision = uiState.refreshRevision,
                                initialLoading = awaitingComics,
                                rowLayout = booksLayout,
                                compact = compact
                            )
                        }
                        if (showHomeSection(
                                newest.items.size,
                                awaitingComics,
                                uiState.paging[HomeShelf.NEWEST]
                            )
                        ) key("newest") {
                            HomeComicSection(
                                "最新上架",
                                newest.items,
                                "home-new",
                                onComicClick,
                                listState = newestScroll,
                                rawComics = uiState.newComics,
                                currentComics = newest.current,
                                fallbackKeys = newest.fallbackKeys,
                                revision = uiState.refreshRevision,
                                onMore = { onNavigateToExplore("newest") },
                                shelf = HomeShelf.NEWEST,
                                paging = uiState.paging[HomeShelf.NEWEST],
                                initialLoading = awaitingComics && HomeShelf.NEWEST !in uiState.readyShelves,
                                filterReady = HomeShelf.NEWEST in uiState.readyShelves,
                                onViewportChanged = onViewportChanged,
                                onLoadMore = onLoadMore,
                                rowLayout = booksLayout,
                                compact = compact
                            )
                        }
                        if (showHomeSection(
                                ranks.size,
                                awaitingComics,
                                uiState.paging[HomeShelf.RANKS]
                            )
                        ) key("ranks") {
                            HomeComicSection(
                                "排行榜",
                                ranks,
                                "home-ranks",
                                onComicClick,
                                listState = ranksScroll,
                                rawComics = uiState.rankComics,
                                revision = uiState.refreshRevision,
                                onMore = { onNavigateToExplore("ranks?audience=${uiState.rankAudience}&period=${uiState.rankPeriod}") },
                                shelf = HomeShelf.RANKS,
                                paging = uiState.paging[HomeShelf.RANKS],
                                initialLoading = awaitingComics && HomeShelf.RANKS !in uiState.readyShelves,
                                filterReady = HomeShelf.RANKS in uiState.readyShelves,
                                onViewportChanged = onViewportChanged,
                                onLoadMore = onLoadMore,
                                ranked = true,
                                rankPositions = uiState.rankPositions,
                                rankAudience = uiState.rankAudience,
                                rankPeriod = uiState.rankPeriod,
                                onRankAudienceSelected = onRankAudienceSelected,
                                onRankPeriodSelected = onRankPeriodSelected,
                                rowLayout = booksLayout,
                                compact = compact
                            )
                        }
                        if (showHomeSection(
                                uiState.topics.size,
                                awaitingComics,
                                uiState.topicPaging
                            )
                        ) key("topics") {
                            HomeTopicsSection(
                                listState = topicsScroll,
                                topics = uiState.topics,
                                paging = uiState.topicPaging,
                                initialLoading = awaitingComics,
                                refreshing = isRefreshing,
                                canLoadMore = uiState.error == null && uiState.riskControl == null,
                                onLoadMore = onLoadMoreTopics,
                                onTopicClick = { onNavigateToTopic(it.pathWord, it.title) },
                                onMore = { onNavigateToExplore("topics") },
                                rowLayout = topicsLayout,
                                compact = compact)
                        }
                        if (showHomeSection(
                                finished.items.size,
                                awaitingComics,
                                uiState.paging[HomeShelf.FINISHED]
                            )
                        ) key("finished") {
                            HomeComicSection(
                                "完结漫画",
                                finished.items,
                                "home-finished",
                                onComicClick,
                                listState = finishedScroll,
                                rawComics = uiState.finishComics,
                                currentComics = finished.current,
                                fallbackKeys = finished.fallbackKeys,
                                revision = uiState.refreshRevision,
                                onMore = { onNavigateToExplore("finished") },
                                shelf = HomeShelf.FINISHED,
                                paging = uiState.paging[HomeShelf.FINISHED],
                                initialLoading = awaitingComics && HomeShelf.FINISHED !in uiState.readyShelves,
                                filterReady = HomeShelf.FINISHED in uiState.readyShelves,
                                onViewportChanged = onViewportChanged,
                                onLoadMore = onLoadMore,
                                rowLayout = booksLayout,
                                compact = compact
                            )
                        }
                    }
                }
                }
            }
        }
    }
    finishContent?.invoke()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeCollapsibleHeader(
    headerBarState: TopAppBarState,
    showDivider: () -> Boolean,
    content: @Composable () -> Unit
) {
    val dividerColor = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
            .layout { measurable, constraints ->
                val bar = measurable.measure(constraints)
                val offset = headerBarState.heightOffset.roundToInt().coerceIn(-bar.height, 0)
                val visibleHeight = bar.height + offset
                layout(bar.width, visibleHeight) {
                    if (visibleHeight > 0) bar.placeRelative(0, offset)
                }
            }
            .onSizeChanged { headerBarState.heightOffsetLimit = -it.height.toFloat() }
            .drawWithContent {
                drawContent()
                if (showDivider()) {
                    val alpha = (1f - headerBarState.collapsedFraction).coerceIn(0f, 1f) * 0.5f
                    if (alpha > 0f) {
                        val strokeWidth = 0.5.dp.toPx()
                        drawLine(
                            color = dividerColor.copy(alpha = alpha),
                            start = Offset(0f, size.height - strokeWidth / 2f),
                            end = Offset(size.width, size.height - strokeWidth / 2f),
                            strokeWidth = strokeWidth
                        )
                    }
                }
            }
            .graphicsLayer {
                alpha = (1f - headerBarState.collapsedFraction).coerceIn(0f, 1f)
            }
    ) {
        content()
    }
}

@Composable
private fun SearchEntryBar(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    barHeight: Dp = 48.dp
) {
    val trace = LocalStartupTrace.current
    val finishSearch = trace.begin("search_entry_compose")
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier.height(barHeight).startupLayout(trace, "search_entry")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = if (compact) 14.dp else 16.dp)
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "搜索 & 探索",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
    finishSearch?.invoke()
}

@Composable
private fun HomeAvatarButton(
    loggedIn: Boolean,
    avatar: String?,
    onClick: () -> Unit,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val hasPhoto = loggedIn && !avatar.isNullOrBlank()
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier.size(size)
    ) {
        NavigationAvatar(
            loggedIn = loggedIn,
            avatar = avatar,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = if (hasPhoto) {
                Modifier.fillMaxSize().clip(CircleShape)
            } else {
                Modifier.padding(6.dp).fillMaxSize()
            }
        )
    }
}

/** 漫画、小说和专题共用分区表面与内容留白。 */
@Composable
private fun HomeSectionContainer(
    compact: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = if (compact) RoundedCornerShape(20.dp) else MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(vertical = if (compact) 12.dp else 16.dp),
            content = content
        )
    }
}

private fun homeOuterPadding(compact: Boolean, wide: Boolean = false): Dp = when {
    compact -> 8.dp
    wide -> 24.dp
    else -> 16.dp
}

private fun homeSectionHorizontalPadding(compact: Boolean): Dp =
    if (compact) 8.dp else 12.dp

private fun homeSectionCardSpacing(compact: Boolean): Dp =
    if (compact) 8.dp else 12.dp

private data class HomeRowLayout(val count: Int, val width: Dp)

@Composable
private fun HomeSectionList(
    compact: Boolean,
    topicCount: Int,
    state: ScrollState,
    modifier: Modifier,
    content: @Composable (HomeRowLayout, HomeRowLayout) -> Unit
) {
    BoxWithConstraints(modifier) {
        val padding = homeSectionHorizontalPadding(compact)
        val books = homeRowLayout(constraints.maxWidth, padding, homeSectionCardSpacing(compact), compact)
        val topics = homeRowLayout(constraints.maxWidth, padding, 12.dp, compact, topicCount)
        // 分区数量固定，纵向滚动时保留整行组合，横向仍按需加载卡片。
        Column(
            modifier = Modifier.fillMaxSize().verticalScrollWithMouse(state).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp)
        ) { content(books, topics) }
    }
}

@Composable
private fun homeRowLayout(
    sectionPx: Int,
    horizontalPadding: Dp,
    cardSpacing: Dp,
    compact: Boolean,
    topicCount: Int? = null
): HomeRowLayout {
    val density = LocalDensity.current
    val rail = LocalRailTransition.current
    fun layout(px: Int) = with(density) {
        val content = (px.toDp() - horizontalPadding * 2).coerceAtLeast(0.dp)
        val count = if (topicCount == null) homeBookColumns(content, cardSpacing, compact)
            else ((content + cardSpacing) / 280.dp).toInt().coerceAtLeast(1)
        val width = if (count == 1 && topicCount != null && topicCount > 1)
            (content * 0.9f).coerceAtMost(360.dp)
        else homeBookCardWidth(px, horizontalPadding, cardSpacing, count)
        HomeRowLayout(count, width)
    }
    if (rail == null) return layout(sectionPx)
    return with(density) {
        val total = rail.availablePx - 2 * homeOuterPadding(compact, wide = true).roundToPx()
        val startPx = total - rail.collapsed.roundToPx()
        val endPx = total - rail.expanded.roundToPx()
        val (start, end) = remember(startPx, endPx, density, compact, topicCount) {
            layout(startPx) to layout(endPx)
        }
        // LazyRow 可能晚一帧获得新约束，以实际让出的像素作为同一动画的进度。
        val fraction = ((startPx - sectionPx).toFloat() / (startPx - endPx)).coerceIn(0f, 1f)
        HomeRowLayout(if (rail.expanding) end.count else start.count, lerp(start.width, end.width, fraction))
    }
}

private fun Density.homeBookCardWidth(
    containerMaxWidthPx: Int,
    horizontalPadding: Dp,
    cardSpacing: Dp,
    visibleCards: Int
): Dp {
    val padPx = horizontalPadding.roundToPx()
    val gapPx = cardSpacing.roundToPx()
    val availablePx = (containerMaxWidthPx - padPx * 2 - gapPx * (visibleCards - 1)).coerceAtLeast(0)
    return ((availablePx + visibleCards - 1) / visibleCards).toDp()
}

/** 漫画和小说预览使用相同的封面尺寸与列数。 */
private fun homeBookColumns(width: Dp, spacing: Dp = 8.dp, compact: Boolean = false): Int =
    floor(((width + spacing) / (comicCardMinWidth(compact) + spacing)).toDouble()).toInt().coerceAtLeast(3)

/** 完成且无内容、无后续页的分区不保留空骨架；分页对象存在本身不代表还有内容。 */
private fun showHomeSection(
    count: Int,
    awaitingContent: Boolean,
    paging: HomeShelfPaging? = null
): Boolean =
    count > 0 || awaitingContent || paging?.nextOffset != null || paging?.isLoading == true || paging?.error != null

/** 分区容器将标题、跳转入口和首页预览统一包裹。 */
@Composable
private fun HomeComicSection(
    title: String,
    comics: List<ComicSummary>,
    transitionGroupKey: String,
    onComicClick: (String) -> Unit,
    listState: LazyListState = rememberLazyListState(),
    onMore: (() -> Unit)? = null,
    rawComics: List<ComicSummary> = comics,
    currentComics: List<ComicSummary> = comics,
    fallbackKeys: Set<String> = emptySet(),
    revision: Int = 0,
    shelf: HomeShelf? = null,
    paging: HomeShelfPaging? = null,
    filterReady: Boolean = true,
    onViewportChanged: (HomeShelf, Int) -> Unit = { _, _ -> },
    onLoadMore: (HomeShelf, Boolean, Int) -> Unit = { _, _, _ -> },
    ranked: Boolean = false,
    rankPositions: Map<String, Int> = emptyMap(),
    rankAudience: String = "male",
    rankPeriod: String = "day",
    onRankAudienceSelected: (String) -> Unit = {},
    onRankPeriodSelected: (String) -> Unit = {},
    initialLoading: Boolean = false,
    rowLayout: HomeRowLayout,
    compact: Boolean = false
) {
    val sectionHorizontalPadding = homeSectionHorizontalPadding(compact)
    HomeSectionContainer(compact = compact) {
        HomeSectionHeader(
            title,
            onMore,
            if (ranked) rankAudience else null,
            onRankAudienceSelected,
            modifier = Modifier.padding(horizontal = sectionHorizontalPadding)
        )
        if (ranked) {
            Spacer(Modifier.height(if (compact) 6.dp else 8.dp))
            RankPeriodButtonGroup(
                selectedPeriod = rankPeriod,
                onPeriodSelected = onRankPeriodSelected,
                compact = compact,
                unselectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .horizontalScrollWithMouse(rememberScrollState())
                    .padding(horizontal = sectionHorizontalPadding)
            )
            Spacer(Modifier.height(if (compact) 10.dp else 12.dp))
        } else {
            Spacer(Modifier.height(if (compact) 10.dp else 12.dp))
        }
        val cardSpacing = homeSectionCardSpacing(compact)
        val (visibleCards, cardWidth) = rowLayout
        val compactCard = isCompactComicCard(cardWidth, compact)
        ActiveRouteLaunchedEffect(shelf, visibleCards) {
            if (shelf != null) onViewportChanged(shelf, visibleCards)
        }
        val limit = rememberPageLimit(Triple(revision, rankPeriod, rankAudience), initialLoading)
        val paused = limit?.paused(rawComics, currentComics) == true
        val count = currentComics.size
        ActiveRouteLaunchedEffect(
            shelf, visibleCards, count, filterReady, paging, paused, limit
        ) {
            if (shelf == null || !filterReady || paging?.nextOffset == null ||
                paging.isLoading || paging.error != null || paused
            ) return@ActiveRouteLaunchedEffect
            if (count < maxOf(visibleCards + 1, paging.requiredCount)) {
                limit?.requested(rawComics.size)
                onLoadMore(shelf, true, count)
            } else {
                snapshotFlow {
                    listState.firstVisibleItemIndex > 0 &&
                        (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) >= count - 2
                }.first { it }
                limit?.requested(rawComics.size)
                onLoadMore(shelf, false, count)
            }
        }
        CompositionLocalProvider(LocalFallbackCards provides fallbackKeys) {
            ComicGrid(
                comics = comics,
                transitionGroupKey = transitionGroupKey,
                onComicClick = onComicClick,
                ranked = ranked,
                rankPositions = rankPositions,
                cardWidth = cardWidth,
                cardSpacing = cardSpacing,
                compactOverlay = compactCard,
                contentPadding = PaddingValues(horizontal = sectionHorizontalPadding),
                placeholderCount = if (!paused && (initialLoading || paging?.nextOffset != null || paging?.isLoading == true))
                    (visibleCards - comics.size).coerceAtLeast(0) else 0,
                state = listState,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (paging?.error != null || (paused && paging?.nextOffset != null && !paging.isLoading)) {
            TextButton(
                onClick = loadingAction {
                    limit?.reset()
                    if (shelf != null) onLoadMore(shelf, false, count)
                },
                modifier = Modifier.padding(horizontal = sectionHorizontalPadding)
            ) {
                Text(paging.error?.let { "$it，点击重试" } ?: "加载更多", color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun HomeSectionHeader(
    title: String,
    onMore: (() -> Unit)?,
    rankAudience: String? = null,
    onRankAudienceSelected: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    // 整行保留点击区域，但悬停/按下反馈只画在“查看更多”上，避免桌面端整行高亮。
    val moreInteraction = remember { MutableInteractionSource() }
    val labelPadding = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = moreInteraction,
                indication = null,
                enabled = onMore != null,
                role = Role.Button
            ) {
                onMore?.invoke()
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (rankAudience != null) {
                val nextAudience = if (rankAudience == "male") "female" else "male"
                Text(
                    if (rankAudience == "male") "男榜" else "女榜",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.small)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = if (nextAudience == "female") "切换至女榜" else "切换至男榜"
                        ) {
                            onRankAudienceSelected(nextAudience)
                        }
                        .then(labelPadding)
                )
            }
        }
        if (onMore != null) {
            Text(
                "查看更多  ›", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .indication(moreInteraction, ripple())
                    .then(labelPadding)
            )
        }
    }
}

/** 专题横向列表按窗口宽度展示，到达末尾时分页加载。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeTopicsSection(
    listState: LazyListState = rememberLazyListState(),
    topics: List<ComicTopic>,
    paging: HomeShelfPaging,
    onLoadMore: () -> Unit,
    onTopicClick: (ComicTopic) -> Unit,
    onMore: () -> Unit,
    initialLoading: Boolean = false,
    refreshing: Boolean = false,
    canLoadMore: Boolean = true,
    rowLayout: HomeRowLayout,
    compact: Boolean = false
) {
    val sectionHorizontalPadding = homeSectionHorizontalPadding(compact)
    HomeSectionContainer(compact = compact) {
        HomeSectionHeader(
            "漫画专题",
            onMore,
            modifier = Modifier.padding(horizontal = sectionHorizontalPadding)
        )
        Spacer(Modifier.height(if (compact) 10.dp else 12.dp))
        val (visibleCards, cardWidth) = rowLayout
        ActiveRouteLaunchedEffect(
            topics.size,
            canLoadMore,
            visibleCards,
            paging.nextOffset,
            paging.isLoading,
            paging.error
        ) {
            if (canLoadMore && paging.nextOffset != null && !paging.isLoading && paging.error == null) {
                snapshotFlow {
                    val layout = listState.layoutInfo
                    layout.visibleItemsInfo.isNotEmpty() &&
                            (topics.size <= visibleCards || listState.firstVisibleItemIndex > 0) &&
                            (layout.visibleItemsInfo.lastOrNull()?.index
                                ?: -1) >= topics.lastIndex - 1
                }.distinctUntilChanged().collect { nearEnd -> if (nearEnd) onLoadMore() }
            }
        }
        MouseDragLazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = sectionHorizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
        ) {
            if (topics.isEmpty() && (initialLoading || paging.nextOffset != null || paging.isLoading)) {
                items(visibleCards, key = { "topic-placeholder-$it" }) {
                    HomeBookPlaceholder(cardWidth, aspectRatio = 16f / 9f)
                }
            }
            items(topics, key = { it.pathWord }) { topic ->
                TopicCard(
                    topic,
                    onClick = { onTopicClick(topic) },
                    modifier = Modifier.width(cardWidth)
                )
            }
            if (!refreshing && (paging.isLoading || paging.error != null)) item(key = "topic-pagination") {
                Column(
                    Modifier
                        .width(128.dp)
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (paging.isLoading) LoadingIndicator(Modifier.size(28.dp))
                    else TextButton(onClick = loadingAction(onLoadMore)) {
                        Text("${paging.error}，重试", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

// LazyRow 默认按旧首项的 key 保持位置。位于行首时应展示新插入的作品，已横滑则保留锚点。
@Composable
private fun KeepRowStart(state: LazyListState, firstKey: String?) {
    var previous by remember(state) { mutableStateOf(firstKey) }
    SideEffect {
        if (previous != null && previous != firstKey && !state.isScrollInProgress &&
            state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0
        ) state.requestScrollToItem(0)
        previous = firstKey
    }
}

// 一行共用一个进度。只在数据变化时取上次布局的可见位置，不订阅滚动过程。
private class RowInsertion(val offsets: List<Int?>) {
    val progress = Animatable(0f)
    var finished by mutableStateOf(false)
}

@Composable
private fun <T> rememberRowInsertion(
    state: LazyListState, books: List<T>, key: (T) -> String
): RowInsertion? {
    val direction = LocalLayoutDirection.current
    val insertion = remember(state, books, direction) {
        Snapshot.withoutReadObservation {
            // 横滑后由 LazyRow 保持锚点，避免与用户手势争夺位置。
            if (state.isScrollInProgress || state.firstVisibleItemIndex != 0 ||
                state.firstVisibleItemScrollOffset != 0 || books.isEmpty()
            ) return@withoutReadObservation null
            val layout = state.layoutInfo
            val old = layout.visibleItemsInfo
            val first = old.firstOrNull() ?: return@withoutReadObservation null
            val stride = first.size + layout.mainAxisItemSpacing
            if (stride <= 0) return@withoutReadObservation null
            val slots = (layout.viewportEndOffset - layout.afterContentPadding - first.offset + stride - 1) / stride
            val count = minOf(books.size, slots.coerceAtLeast(0))
            val step = if (direction == LayoutDirection.Ltr) stride else -stride
            val offsets = List(count) { index ->
                val id = key(books[index])
                old.firstOrNull { it.key == id }?.let { (it.index - index) * step }
            }
            if (null in offsets) RowInsertion(offsets) else null
        }
    } ?: return null
    LaunchedEffect(insertion) {
        insertion.progress.animateTo(1f, tween(190))
        insertion.finished = true
    }
    return insertion.takeUnless { it.finished }
}

// null 表示新作品，先让旧卡让位再淡入。结束后去掉临时图层。
private fun Modifier.homeCardInsertion(insertion: RowInsertion?, index: Int): Modifier {
    if (insertion == null || index !in insertion.offsets.indices) return this
    val offset = insertion.offsets[index]
    if (offset == 0) return this
    return graphicsLayer {
        val progress = insertion.progress.value
        if (offset == null) alpha = ((progress - 0.2f) / 0.8f).coerceIn(0f, 1f)
        else translationX = offset * (1f - progress)
    }
}

@Composable
private fun ComicGrid(
    comics: List<ComicSummary>,
    transitionGroupKey: String,
    onComicClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    ranked: Boolean = false,
    rankPositions: Map<String, Int> = emptyMap(),
    cardWidth: Dp = 120.dp,
    cardSpacing: Dp = 8.dp,
    compactOverlay: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    placeholderCount: Int = 0,
    state: LazyListState = rememberLazyListState()
) {
    KeepRowStart(state, comics.firstOrNull()?.pathWord)
    val insertion = rememberRowInsertion(state, comics) { it.pathWord }
    // 首次加载只有一屏静态占位，不建立嵌套懒列表；真实内容仍保留原 LazyRow 和滚动状态。
    if (comics.isEmpty() && placeholderCount > 0) {
        HomePlaceholderRow(
            count = placeholderCount,
            cardWidth = cardWidth,
            cardSpacing = cardSpacing,
            compactOverlay = compactOverlay,
            modifier = modifier.padding(contentPadding)
        )
        return
    }
    val placeholderShape = if (compactOverlay) MaterialTheme.shapes.medium else MaterialTheme.shapes.large
    MouseDragLazyRow(
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(cardSpacing),
        state = state,
        modifier = modifier
    ) {
        itemsIndexed(
            items = comics,
            key = { _, comic -> comic.pathWord },
            contentType = { _, _ -> "comic_card" }
        ) { index, comic ->
            ComicCard(
                name = comic.name,
                cover = comic.cover,
                subtitle = comic.author?.firstOrNull()?.name,
                rank = if (ranked) rankPositions[comic.pathWord] ?: (index + 1) else null,
                sharedTransitionKey = "$transitionGroupKey:${comic.pathWord}",
                comicPathWord = comic.pathWord,
                enableExpansion = true,
                showExpandedCoverLabels = false,
                compactOverlay = compactOverlay,
                onClick = { onComicClick(comic.pathWord) },
                modifier = Modifier.width(cardWidth).homeCardInsertion(insertion, index)
            )
        }
        items(placeholderCount, key = { "placeholder-$it" }) {
            HomeBookPlaceholder(cardWidth, shape = placeholderShape)
        }
    }
}

@Composable
private fun HomePlaceholderRow(
    count: Int,
    cardWidth: Dp,
    cardSpacing: Dp = 8.dp,
    compactOverlay: Boolean = false,
    modifier: Modifier = Modifier
) {
    val shape = if (compactOverlay) MaterialTheme.shapes.medium else MaterialTheme.shapes.large
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(cardSpacing)) {
        repeat(count) { HomeBookPlaceholder(cardWidth, shape = shape) }
    }
}

@Composable
private fun HomeBookPlaceholder(
    cardWidth: Dp,
    aspectRatio: Float = 3f / 4f,
    shape: Shape = MaterialTheme.shapes.large
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .width(cardWidth)
            .aspectRatio(aspectRatio)
    ) {}
}

/** Preview 只传入静态状态，封面沿用 ComicCard 的本地预览资源。 */
@Composable
private fun rememberHomePreviewState(): HomeUiState {
    return remember {
        val comics = (1..8).map { index ->
            ComicSummary(
                name = when (index) {
                    1 -> "冒险者的奇幻旅途"
                    2 -> "都市灵异事件簿"
                    3 -> "剑与魔法的学院"
                    4 -> "星际迷航记"
                    5 -> "美食大冒险"
                    6 -> "异世界悠闲生活"
                    7 -> "暗影猎手传说"
                    else -> "机械纪元2077"
                },
                pathWord = "home-comic-$index",
                cover = null,
                author = listOf(Author("作者$index", "author-$index")),
                females = emptyList(),
                males = emptyList(),
                theme = emptyList(),
                popular = 1000 * index,
                authorAlias = "别名$index"
            )
        }
        HomeUiState(
            recComicList = comics.take(5),
            hotComics = comics.drop(2).take(5),
            newComics = comics.reversed().take(5),
            finishComics = comics.takeLast(5),
            rankComics = comics,
            filterReady = true,
            topics = listOf(
                ComicTopic("preview-summer", "夏番漫畫2026 必看熱門漫畫推薦第41期", null, null),
                ComicTopic(
                    "preview-awards",
                    "这本漫画真厉害2026获奖作品 必看热门漫画推荐第40期",
                    null,
                    null
                ),
                ComicTopic(
                    "preview-animation",
                    "最期待2026動畫化漫畫 必看热门漫画推荐第39期",
                    null,
                    null
                ),
                ComicTopic("preview-spring", "春番漫畫2026 必看熱門漫畫推薦第40期", null, null)
            )
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomePreviewContent(
    uiState: HomeUiState,
    novels: HomeNovelUiState = HomeNovelUiState(loading = false)
) {
    CopyManga_NeoTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            HomeContent(
                uiState = uiState,
                onComicClick = {},
                onNavigateToSearch = {},
                onRefresh = {},
                novels = novels
            )
            if (uiState.showRiskDialog) {
                HomeRiskControlDialog(
                    reason = uiState.riskControl?.reason.orEmpty(),
                    onDismiss = {},
                    onNavigateToDownloads = {}
                )
            }
        }
    }
}

@Preview(
    showBackground = true,
    showSystemUi = true,
    name = "首页 - 完整内容",
    widthDp = 411,
    heightDp = 891
)
@Composable
private fun HomeScreenPreview() {
    HomePreviewContent(rememberHomePreviewState())
}

@Preview(
    showBackground = true,
    showSystemUi = true,
    name = "首页 - 加载中",
    widthDp = 411,
    heightDp = 891
)
@Composable
private fun HomeLoadingPreview() {
    HomePreviewContent(HomeUiState(isLoading = true))
}

/** 小说先返回时，漫画分区从第一帧占据自己的位置。 */
@Preview(name = "首页 · 小说先加载完成", showBackground = true, widthDp = 1000, heightDp = 840)
@Composable
private fun HomeNovelReadyBeforeComicsPreview() {
    HomePreviewContent(
        HomeUiState(isLoading = true),
        homeLoadedNovelPreviewState()
    )
}

/** 网络已返回但过滤尚未就绪，推荐分区不能暂时消失。 */
@Preview(name = "首页 · 漫画过滤待定", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
private fun HomeFilteringPendingPreview() {
    HomePreviewContent(
        HomeUiState(isLoading = false, filterReady = false),
        homeLoadedNovelPreviewState()
    )
}

/** 已确认的空分区不留标题和骨架，也不挡住已返回的小说。 */
@Preview(name = "首页 · 漫画空结果", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
private fun HomeEmptyComicSectionsPreview() {
    HomePreviewContent(
        HomeUiState(
            filterReady = true,
            paging = HomeShelf.entries.associateWith { HomeShelfPaging() }),
        homeLoadedNovelPreviewState()
    )
}

private fun homeLoadedNovelPreviewState() = HomeNovelUiState(
    books = listOf(
        com.rchdliang.copymanga_neo.domain.model.NovelBook(
            "spice-and-wolf", "狼与香辛料", "preview://novel-cover",
            listOf(com.rchdliang.copymanga_neo.domain.model.NovelTag("支仓冻砂", ""))
        )
    ),
    loading = false
)

@Preview(
    showBackground = true,
    showSystemUi = true,
    name = "首页 - 加载失败",
    widthDp = 411,
    heightDp = 891
)
@Composable
private fun HomeErrorPreview() {
    HomePreviewContent(HomeUiState(error = "网络连接失败，请检查网络后重试"))
}

@Preview(
    showBackground = true,
    showSystemUi = true,
    name = "首页 - 标签暂不可用",
    widthDp = 411,
    heightDp = 891
)

@Composable
private fun HomeTagWarningPreview() {
    HomePreviewContent(
        rememberHomePreviewState().copy(
            filterWarning = "部分标签尚未加载，黑名单暂未完全生效。"
        )
    )
}

/** 独立预览首页中部，直接展示排行与专题，不需要从推荐区滚动。 */
@Preview(name = "首页中部 - 手机", showBackground = true, widthDp = 411, heightDp = 600)
@Preview(
    name = "首页中部 - 手机深色",
    showBackground = true,
    widthDp = 411,
    heightDp = 600,
    uiMode = 0x20
)
@Preview(name = "首页中部 - 横屏平板", showBackground = true, widthDp = 1200, heightDp = 600)
@Preview(
    name = "首页中部 - 横屏平板深色",
    showBackground = true,
    widthDp = 1200,
    heightDp = 600,
    uiMode = 0x20
)
@Composable
private fun HomeRanksAndTopicsPreview() {
    val state = rememberHomePreviewState()
    CopyManga_NeoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
            HomeSectionList(
                compact = false, topicCount = state.topics.size,
                state = rememberScrollState(), modifier = Modifier.fillMaxSize().padding(16.dp)
            ) { booksLayout, topicsLayout ->
                HomeComicSection(
                    rowLayout = booksLayout,
                    title = "排行榜",
                    comics = state.rankComics,
                    transitionGroupKey = "preview-ranks",
                    onComicClick = {},
                    onMore = {},
                    ranked = true,
                    rankAudience = "male",
                    rankPeriod = "week"
                )
                HomeTopicsSection(
                    rowLayout = topicsLayout,
                    topics = state.topics,
                    paging = HomeShelfPaging(),
                    onLoadMore = {},
                    onTopicClick = {},
                    onMore = {}
                )
            }
        }
    }
}

private fun homeRiskPreviewState(showDialog: Boolean = false) = HomeUiState(
    riskControl = RiskControlNotice(detectedAt = 1L, reason = "请求过于频繁，请稍后再试（code 210）"),
    showRiskDialog = showDialog
)

@Preview(
    showBackground = true,
    showSystemUi = true,
    name = "首页 - 风控暂停",
    widthDp = 411,
    heightDp = 891
)

@Composable
private fun HomeRiskControlPreview() {
    HomePreviewContent(homeRiskPreviewState())
}

@Preview(
    showBackground = true,
    showSystemUi = true,
    name = "首页 - 风控弹窗",
    widthDp = 411,
    heightDp = 891
)

@Composable
private fun HomeRiskDialogPreview() {
    HomePreviewContent(homeRiskPreviewState(showDialog = true))
}

/** 与漫画分区共用标题、间距和封面卡，不创建额外专题。 */
@Composable
private fun HomeNovelSection(
    state: HomeNovelUiState, onOpen: (String) -> Unit, onMore: () -> Unit, onRetry: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
    rowLayout: HomeRowLayout,
    compact: Boolean = false
) {
    KeepRowStart(listState, state.books.firstOrNull()?.path)
    val insertion = rememberRowInsertion(listState, state.books) { it.path }
    val sectionHorizontalPadding = homeSectionHorizontalPadding(compact)
    val rowContentPadding = PaddingValues(horizontal = sectionHorizontalPadding)
    HomeSectionContainer(compact = compact) {
        HomeSectionHeader(
            "轻小说",
            onMore,
            modifier = Modifier.padding(horizontal = sectionHorizontalPadding)
        )
        Spacer(Modifier.height(if (compact) 10.dp else 12.dp))
        when {
            state.books.isNotEmpty() || state.loading -> {
                val cardSpacing = homeSectionCardSpacing(compact)
                val (count, width) = rowLayout
                val compactCard = isCompactComicCard(width, compact)
                if (state.books.isEmpty()) HomePlaceholderRow(
                    count,
                    width,
                    cardSpacing,
                    compactCard,
                    modifier = Modifier.padding(rowContentPadding)
                )
                else MouseDragLazyRow(
                    state = listState,
                    contentPadding = rowContentPadding,
                    horizontalArrangement = Arrangement.spacedBy(cardSpacing),
                    modifier = Modifier
                ) {
                    itemsIndexed(state.books, key = { _, book -> book.path }) { index, book ->
                        NovelTransitionCard(
                            book = book, source = "home", showExpandedCoverLabels = false,
                            compactOverlay = compactCard,
                            modifier = Modifier.width(width).homeCardInsertion(insertion, index),
                            onClick = { onOpen(book.path) })
                    }
                }
            }

            state.error == null -> EmptyContent(
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                title = "暂无轻小说",
                modifier = Modifier.padding(horizontal = sectionHorizontalPadding)
            )
        }
        if (state.error != null) {
            TextButton(
                onClick = loadingAction(onRetry),
                modifier = Modifier.padding(horizontal = sectionHorizontalPadding)
            ) {
                Text("${state.error}，点击重试", color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Preview(name = "首页 · 轻小说", showBackground = true, widthDp = 840)
@Composable
private fun HomeNovelPreview() {
    CopyManga_NeoTheme {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            HomeNovelSection(
                HomeNovelUiState(
                    books = listOf(
                        com.rchdliang.copymanga_neo.domain.model.NovelBook(
                            "spice-and-wolf", "狼与香辛料", "preview://novel-cover",
                            listOf(com.rchdliang.copymanga_neo.domain.model.NovelTag("支仓冻砂", ""))
                        )
                    ), loading = false
                ), {}, {}, {},
                rowLayout = homeRowLayout(constraints.maxWidth, 12.dp, 12.dp, false)
            )
        }
    }
}
