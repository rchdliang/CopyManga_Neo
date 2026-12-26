package com.rchdliang.copymanga_neo.multiplatform.ui.favorites

import com.rchdliang.copymanga_neo.multiplatform.ui.components.PagerChangeHaptics
import com.rchdliang.copymanga_neo.multiplatform.ui.components.loadingAction

import com.rchdliang.copymanga_neo.multiplatform.ui.components.MetadataPill

import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppMultiSelectionMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppSelectionMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyVerticalGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import androidx.compose.runtime.*
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ConfirmRemovalDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import com.rchdliang.copymanga_neo.multiplatform.ui.components.mouseDragScroll
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.KeyboardArrowDown
import com.rchdliang.copymanga_neo.domain.model.FavoritesSort
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ExpressivePullToRefreshBox
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ShelfGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.isWideTopLevelPane
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.abs
import com.rchdliang.copymanga_neo.domain.model.Author
import com.rchdliang.copymanga_neo.domain.model.BrowseInfo
import com.rchdliang.copymanga_neo.domain.model.FavoriteComic
import com.rchdliang.copymanga_neo.domain.model.FavoriteItem
import com.rchdliang.copymanga_neo.domain.model.ShelfReadingRecord
import com.rchdliang.copymanga_neo.domain.model.ShelfReadingStatus
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicCard
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GridLoadMoreEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalToastHost
import com.rchdliang.copymanga_neo.multiplatform.ui.components.NovelTransitionCard
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme

/**
 * 收藏夹屏幕
 */
@Composable
fun FavoritesScreen(
    viewModel: FavoritesViewModel,
    onComicClick: (String) -> Unit,
    onNavigateToProfile: () -> Unit = {},
    onDiscover: () -> Unit = {},
    onNovelClick: (String) -> Unit = {}
) {
    ActiveRouteLaunchedEffect(viewModel) { viewModel.start() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onShelfResumed() }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var confirmRemoval by remember(uiState.selectedIds) { mutableStateOf(false) }
    if (confirmRemoval && LocalRouteActive.current) ConfirmRemovalDialog(
        "移出书架？", "将从当前书架移除 ${uiState.selectedIds.size} 部作品；此操作不会删除下载文件。",
        onConfirm = { confirmRemoval = false; viewModel.removeSelected() },
        onDismiss = { confirmRemoval = false }, confirmLabel = "移出书架"
    )
    val toastHost = LocalToastHost.current

    ActiveRouteLaunchedEffect(uiState.toastMessage, uiState.undoRemovedComics, uiState.undoRemovedNovels) {
        uiState.toastMessage?.let {
            val comics = uiState.undoRemovedComics
            val novels = uiState.undoRemovedNovels
            when {
                comics.isNotEmpty() -> toastHost.showSnackbar(it, "撤销") { viewModel.undoBatchRemoveComics(comics) }
                novels.isNotEmpty() -> toastHost.showSnackbar(it, "撤销") { viewModel.undoBatchRemoveNovels(novels) }
                else -> toastHost.showToast(it)
            }
            viewModel.clearToastMessage()
        }
    }

    FavoritesContent(
        uiState = uiState,
        onComicClick = onComicClick,
        onNavigateToProfile = onNavigateToProfile,
        onDiscover = onDiscover,
        onRefresh = viewModel::refreshSelectedShelf,
        onKindSelected = viewModel::selectKind,
        onSortSelected = viewModel::selectSort,
        onFilterToggled = viewModel::toggleFilter,
        onNovelClick = onNovelClick,
        onMoreNovels = viewModel::loadMoreNovels,
        onRetryMoreNovels = viewModel::retryMoreNovels,
        onExitSelectionMode = viewModel::exitSelectionMode,
        onSelectAll = viewModel::selectAll,
        onInvertSelection = viewModel::invertSelection,
        onToggleSelection = viewModel::toggleSelection,
        onEnterSelectionMode = viewModel::enterSelectionMode,
        onRemoveSelected = { confirmRemoval = true },
        onConsumePendingScroll = viewModel::clearPendingScroll
    )
}

/**
 * 收藏页纯 UI 内容，Preview 可覆盖登录、空态、列表和多选状态。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun FavoritesContent(
    uiState: FavoritesUiState,
    onComicClick: (String) -> Unit,
    onNavigateToProfile: () -> Unit,
    onRefresh: () -> Unit,
    onExitSelectionMode: () -> Unit,
    onSelectAll: () -> Unit,
    onInvertSelection: () -> Unit,
    onToggleSelection: (Int) -> Unit,
    onEnterSelectionMode: (Int) -> Unit,
    onRemoveSelected: () -> Unit,
    modifier: Modifier = Modifier,
    onKindSelected: (FavoritesKind) -> Unit = {},
    onDiscover: () -> Unit = {},
    onNovelClick: (String) -> Unit = {},
    onMoreNovels: () -> Unit = {},
    onRetryMoreNovels: () -> Unit = {},
    onSortSelected: (FavoritesSort, FavoritesKind) -> Unit = { _, _ -> },
    onFilterToggled: (FavoritesFilter, FavoritesKind) -> Unit = { _, _ -> },
    onConsumePendingScroll: () -> Unit = {}
) {
    val visibleComics = remember(uiState.favorites, uiState.comicReadingStates, uiState.comicFilters) {
        uiState.visibleFavorites
    }
    val visibleNovels = remember(uiState.novels, uiState.novelReadingStates, uiState.novelReadingProgress, uiState.novelFilters) {
        uiState.visibleNovels
    }
    val comicCounts = remember(uiState.favorites, uiState.comicReadingStates) {
        FavoritesFilter.entries.associateWith { filter ->
            uiState.favorites.count { filter.matches(uiState.comicStatus(it)) }
        }
    }
    val novelCounts = remember(uiState.novels, uiState.novelReadingStates, uiState.novelReadingProgress) {
        FavoritesFilter.entries.associateWith { filter ->
            uiState.novels.count { filter.matches(uiState.novelStatus(it)) }
        }
    }
    com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicPreloadEffect(visibleComics.map { it.comic.pathWord })
    BackHandler(enabled = uiState.isSelectionMode, isTransient = true, onBack = onExitSelectionMode)
    val pager = rememberPagerState(initialPage = uiState.selectedKind.ordinal) { FavoritesKind.entries.size }
    PagerChangeHaptics(pager)
    val canSwitchKind = !uiState.isSelectionMode && !uiState.isDeleting
    val selectKind by rememberUpdatedState(onKindSelected)
    LaunchedEffect(pager, uiState.selectedKind, canSwitchKind) {
        val selectedPage = uiState.selectedKind.ordinal
        // 上次滑动的选中状态可能在回滑途中才送达，此时不能重置正在拖动的页面。
        if (pager.settledPage != selectedPage || (!canSwitchKind && pager.currentPageOffsetFraction != 0f)) {
            pager.scrollToPage(selectedPage)
        }
        if (canSwitchKind) {
            snapshotFlow { pager.settledPage }.collect { page ->
                if (page != selectedPage) selectKind(FavoritesKind.entries[page])
            }
        }
    }
    val comicGrid = key(uiState.comicSort) { rememberLazyGridState() }
    val novelGrid = key(uiState.novelSort) { rememberLazyGridState() }
    val comicSortBar = key(uiState.comicSort, uiState.isLoggedIn, uiState.favorites.isEmpty()) { rememberTopAppBarState() }
    val novelSortBar = key(uiState.novelSort, uiState.isLoggedIn, uiState.novels.isEmpty()) { rememberTopAppBarState() }
    val scrollScope = rememberCoroutineScope()
    LaunchedEffect(
        uiState.pendingScrollKind,
        uiState.pendingScrollPath,
        uiState.selectedKind,
        visibleComics,
        visibleNovels,
        uiState.isLoading,
        uiState.novelsLoading,
        uiState.novelsLoadingMore,
        uiState.novelsHaveMore,
        uiState.error,
        uiState.novelsError
    ) {
        val targetPath = uiState.pendingScrollPath ?: return@LaunchedEffect
        if (uiState.pendingScrollKind != uiState.selectedKind) return@LaunchedEffect
        val showingNovels = uiState.selectedKind == FavoritesKind.NOVEL
        val headerOffset = if ((if (showingNovels) uiState.novelsError else uiState.error) != null) 1 else 0
        if (showingNovels) {
            val index = visibleNovels.indexOfFirst { it.book.path == targetPath }
            if (index >= 0) {
                novelGrid.animateScrollToItem(headerOffset + index)
                onConsumePendingScroll()
            } else if (!uiState.novelsLoading && !uiState.novelsLoadingMore && !uiState.novelsHaveMore) {
                onConsumePendingScroll()
            }
        } else {
            val index = visibleComics.indexOfFirst { it.comic.pathWord == targetPath }
            if (index >= 0) {
                comicGrid.animateScrollToItem(headerOffset + index)
                onConsumePendingScroll()
            } else if (!uiState.isLoading) {
                onConsumePendingScroll()
            }
        }
    }
    GridLoadMoreEffect(
        novelGrid,
        uiState.selectedKind == FavoritesKind.NOVEL && uiState.isLoggedIn && uiState.novelsHaveMore &&
                !uiState.novelsLoading && !uiState.novelsLoadingMore && !uiState.isDeleting &&
                uiState.novelsError == null && uiState.novelLoadMoreError == null,
        uiState.novels.size, onMoreNovels
    )

    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = isWideTopLevelPane(maxWidth)
        val topBarHeight = 48.dp
        val horizontalPadding = ShelfGrid.horizontalPadding(wide)
        val controlEndPadding = (horizontalPadding - 10.dp).coerceAtLeast(4.dp)
        val activeKind = FavoritesKind.entries[pager.currentPage]
        val activeShowingNovels = activeKind == FavoritesKind.NOVEL
        val activeIsEmpty = if (activeShowingNovels) uiState.novels.isEmpty() else uiState.favorites.isEmpty()
        val activeIsLoading = if (activeShowingNovels) uiState.novelsLoading else uiState.isLoading
        val activeError = if (activeShowingNovels) uiState.novelsError else uiState.error
        val showActiveSortBar = uiState.isLoggedIn && (!activeIsEmpty || activeIsLoading || activeError != null)
        val headerEndPadding = if (wide && showActiveSortBar) controlEndPadding else horizontalPadding

        Column(Modifier.fillMaxSize()) {
            // 宽屏与窄屏下多选栏和顶栏共享顶部留白与固定高度，保证进入多选时网格位置零偏移。
            Spacer(Modifier.height(if (wide) 14.dp else 4.dp))
            if (uiState.isSelectionMode) {
                SelectionTopBar(
                    selectedCount = uiState.selectedIds.size,
                    enabled = !uiState.isDeleting,
                    horizontalPadding = controlEndPadding,
                    height = topBarHeight,
                    onClose = onExitSelectionMode,
                    onSelectAll = onSelectAll,
                    onInvert = onInvertSelection
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(topBarHeight)
                        .padding(start = horizontalPadding, end = headerEndPadding),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "书架",
                        style = if (wide) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.padding(bottom = if (wide) 2.dp else 0.dp)
                    )
                    if (wide) Spacer(Modifier.width(28.dp)) else Spacer(Modifier.weight(1f))
                    val tabBounds = remember { mutableStateMapOf<FavoritesKind, Rect>() }
                    val indicatorColor = MaterialTheme.colorScheme.primary
                    Row(
                        modifier = Modifier.selectableGroup().fillMaxHeight().drawBehind {
                            val comic = tabBounds[FavoritesKind.COMIC] ?: return@drawBehind
                            val novel = tabBounds[FavoritesKind.NOVEL] ?: return@drawBehind
                            // 在绘制阶段读取偏移，拖动和点击动画都跟随同一份分页进度。
                            val progress = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                            val bounds = lerp(comic, novel, progress)
                            val height = 3.dp.toPx()
                            drawRoundRect(indicatorColor, Offset(bounds.left, size.height - height),
                                Size(bounds.width, height), CornerRadius(height))
                        },
                        horizontalArrangement = Arrangement.spacedBy(if (wide) 24.dp else 20.dp)
                    ) {
                        FavoritesKind.entries.forEach { kind ->
                            val selected = pager.currentPage == kind.ordinal
                            val updates = if (kind == FavoritesKind.COMIC) uiState.updatedComicCount else uiState.updatedNovelCount
                            FavoritesKindTab(
                                label = kind.label,
                                updates = updates,
                                selected = selected,
                                enabled = !uiState.isDeleting,
                                wide = wide,
                                modifier = Modifier.onPlaced { tabBounds[kind] = it.boundsInParent() },
                                onClick = { scrollScope.launch { pager.animateScrollToPage(kind.ordinal) } }
                            )
                        }
                    }
                    if (wide && showActiveSortBar) {
                        Spacer(Modifier.weight(1f))
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
                            FavoritesSortControl(
                                sort = uiState.sortFor(activeKind),
                                enabled = !uiState.isDeleting,
                                onSortSelected = { onSortSelected(it, activeKind) },
                                filters = uiState.filtersFor(activeKind),
                                filterCounts = if (activeShowingNovels) novelCounts else comicCounts,
                                filterEnabled = !uiState.isDeleting && !uiState.isSelectionMode,
                                onFilterToggled = { onFilterToggled(it, activeKind) },
                                fillWidth = false
                            )
                        }
                    }
                }
            }
            HorizontalDivider(
                modifier = if (wide) Modifier.padding(horizontal = horizontalPadding) else Modifier,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
            val flingBehavior = PagerDefaults.flingBehavior(pager)
        HorizontalPager(
            state = pager,
            userScrollEnabled = canSwitchKind,
            flingBehavior = flingBehavior,
            modifier = Modifier.weight(1f).fillMaxWidth()
                .mouseDragScroll(pager, Orientation.Horizontal, enabled = canSwitchKind, flingBehavior = flingBehavior)
        ) { page ->
            val kind = FavoritesKind.entries[page]
            val showingNovels = kind == FavoritesKind.NOVEL
            val pageSort = uiState.sortFor(kind)
            val pageFilters = uiState.filtersFor(kind)
            val activePageFilters = FavoritesFilter.statusFilters.filter { it in pageFilters }
            val isLoading = if (showingNovels) uiState.novelsLoading else uiState.isLoading
            val error = if (showingNovels) uiState.novelsError else uiState.error
            val isEmpty = if (showingNovels) uiState.novels.isEmpty() else uiState.favorites.isEmpty()
            val visibleEmpty = if (showingNovels) visibleNovels.isEmpty() else visibleComics.isEmpty()
            val activeGrid = if (showingNovels) novelGrid else comicGrid
            val sortBarState = if (showingNovels) novelSortBar else comicSortBar
            FavoritesRefreshLayout(
                isRefreshing = isLoading,
                onRefresh = onRefresh,
                showSortBar = !wide && uiState.isLoggedIn && (!isEmpty || isLoading || error != null),
                sortBarState = sortBarState,
                horizontalPadding = controlEndPadding,
                sortBar = {
                    FavoritesSortControl(
                        sort = pageSort,
                        enabled = !uiState.isDeleting,
                        onSortSelected = { onSortSelected(it, kind) },
                        filters = pageFilters,
                        filterCounts = if (showingNovels) novelCounts else comicCounts,
                        filterEnabled = !uiState.isDeleting && !uiState.isSelectionMode,
                        onFilterToggled = { onFilterToggled(it, kind) }
                    )
                },
                modifier = Modifier.fillMaxSize()
            ) {
                when {
                    !uiState.isLoggedIn -> {
                        NotLoggedInContent(onNavigateToProfile = onNavigateToProfile)
                    }

                    error != null && isEmpty -> {
                        ErrorContent(
                            error = error,
                            onRetry = onRefresh
                        )
                    }

                    isEmpty && isLoading -> Unit

                    isEmpty -> {
                        EmptyContent(
                            icon = Icons.Outlined.FavoriteBorder,
                            title = "还没有收藏",
                            description = if (showingNovels) "收藏喜欢的轻小说，就能在这里继续阅读。" else "收藏喜欢的漫画，就能在这里继续阅读。",
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            FilledTonalButton(onClick = onDiscover) {
                                Text("去发现${kind.label}", color = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }
                    }

                    visibleEmpty && activePageFilters.isNotEmpty() -> {
                        val canLoadMoreNovels = showingNovels && uiState.novelsHaveMore
                        EmptyContent(
                            icon = Icons.Default.FilterList,
                            title = favoritesFilterEmptyTitle(pageFilters, kind.label),
                            description = if (canLoadMoreNovels) "书架还有未加载的作品" else "换个筛选条件看看",
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            if (canLoadMoreNovels) {
                                if (uiState.novelsLoadingMore) {
                                    LoadingIndicator(Modifier.size(28.dp))
                                } else {
                                    FilledTonalButton(onClick = loadingAction(onMoreNovels)) {
                                        Text("继续加载", color = MaterialTheme.colorScheme.onSecondaryContainer)
                                    }
                                }
                            } else {
                                FilledTonalButton(onClick = { onFilterToggled(FavoritesFilter.ALL, kind) }) {
                                    Text("显示全部", color = MaterialTheme.colorScheme.onSecondaryContainer)
                                }
                            }
                        }
                    }

                    else -> {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val gridSpacing = ShelfGrid.spacing(maxWidth)
                            val columns = ShelfGrid.columns(maxWidth, wide)
                            val compactCard = ShelfGrid.usesCompactOverlay(maxWidth, wide)
                            MouseDragLazyVerticalGrid(
                                state = activeGrid,
                                columns = GridCells.Fixed(columns),
                                contentPadding = PaddingValues(
                                    start = horizontalPadding,
                                    end = horizontalPadding,
                                    top = if (wide) 18.dp else 8.dp,
                                    bottom = if (uiState.isSelectionMode) 104.dp else 24.dp
                                ),
                                horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                                verticalArrangement = Arrangement.spacedBy(gridSpacing),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                if (error != null) item(
                                    span = { GridItemSpan(maxLineSpan) },
                                    key = "refresh_error"
                                ) {
                                    TextButton(onClick = onRefresh) {
                                        Text(
                                            "$error，点击重试",
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                if (showingNovels) {
                                    items(visibleNovels, key = { "novel:${it.collectId}" }) { entry ->
                                        val book = entry.book
                                        val progress = uiState.novelReadingProgress[book.path]
                                        val status = rememberReadingStatus(
                                            tracking = uiState.novelReadingStates[book.path],
                                            lastReadChapterId = progress?.chapter.orEmpty(),
                                            lastReadChapterName = progress?.name.orEmpty(),
                                            latestChapterId = entry.lastChapterId,
                                            latestChapterName = entry.lastChapterName
                                        )
                                        NovelTransitionCard(
                                            book = book, source = "bookshelf",
                                            statusText = status.text,
                                            statusColor = status.color,
                                            statusContainerColor = status.containerColor,
                                            isSelected = entry.collectId in uiState.selectedIds,
                                            selectionMode = uiState.isSelectionMode,
                                            compactOverlay = compactCard,
                                            onClick = {
                                                if (uiState.isSelectionMode) onToggleSelection(entry.collectId)
                                                else onNovelClick(book.path)
                                            },
                                            onLongClick = { onEnterSelectionMode(entry.collectId) }
                                        )
                                    }
                                    if (uiState.novelsLoadingMore || uiState.novelLoadMoreError != null) {
                                        item(
                                            span = { GridItemSpan(maxLineSpan) },
                                            key = "novel_pagination"
                                        ) {
                                            Box(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .padding(16.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (uiState.novelsLoadingMore) LoadingIndicator(
                                                    Modifier.size(28.dp)
                                                )
                                                else TextButton(onClick = loadingAction(onRetryMoreNovels)) {
                                                    Text(
                                                        "加载更多失败，点击重试",
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else items(
                                    items = visibleComics,
                                    key = { it.comic.pathWord }
                                ) { favorite ->
                                    val isSelected = favorite.uuid in uiState.selectedIds
                                    val comic = favorite.comic
                                    val status = rememberReadingStatus(comic, uiState.comicReadingStates[comic.pathWord])
                                    ComicCard(
                                        name = comic.name,
                                        cover = comic.cover,
                                        subtitle = comic.author?.firstOrNull()?.name,
                                        statusText = status.text,
                                        statusColor = status.color,
                                        statusContainerColor = status.containerColor,
                                        isSelected = isSelected,
                                        sharedTransitionKey = if (uiState.isSelectionMode) null else "bookshelf:${comic.pathWord}",
                                        comicPathWord = comic.pathWord,
                                        compactOverlay = compactCard,
                                        onClick = {
                                            if (uiState.isSelectionMode) {
                                                onToggleSelection(favorite.uuid)
                                            } else {
                                                onComicClick(comic.pathWord)
                                            }
                                        },
                                        onLongClick = { onEnterSelectionMode(favorite.uuid) }
                                    )
                                }
                            }

                            val showReturnToTop = rememberReturnToTopVisibility(activeGrid, sortBarState)
                            val fabBottomPadding = 16.dp
                            val fabBottomInset = with(LocalDensity.current) { fabBottomPadding.roundToPx() }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = showReturnToTop && !uiState.isDeleting,
                                modifier = Modifier.align(Alignment.BottomEnd)
                                    .padding(end = 16.dp, bottom = fabBottomPadding),
                                enter = slideInVertically(tween(250, easing = LinearOutSlowInEasing)) { it + fabBottomInset },
                                exit = slideOutVertically(tween(200, easing = FastOutLinearInEasing)) { it + fabBottomInset }
                            ) {
                                FloatingActionButton(
                                    onClick = {
                                        sortBarState.heightOffset = 0f
                                        scrollScope.launch { activeGrid.animateScrollToItem(0) }
                                    }
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "返回顶部")
                                }
                            }

                            // 删除中遮罩
                            if (uiState.isDeleting) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary)
                                }
                            }

                        }
                    }
                }
            }
        }
        val hasItems = if (uiState.selectedKind == FavoritesKind.NOVEL) uiState.novels.isNotEmpty() else uiState.favorites.isNotEmpty()
        if (uiState.isSelectionMode && uiState.isLoggedIn && hasItems) {
            SelectionBottomBar(
                selectedCount = uiState.selectedIds.size,
                enabled = uiState.selectedIds.isNotEmpty() && !uiState.isDeleting,
                onDelete = onRemoveSelected
            )
        }
    }
    }
}

@Composable
private fun FavoritesKindTab(
    label: String,
    updates: Int,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .width(IntrinsicSize.Max)
            .fillMaxHeight()
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.Tab,
                onClick = onClick
            )
            .semantics {
                if (updates > 0) stateDescription = "$updates 部${label}有新内容"
            }
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = if (wide) 2.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = if (wide) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (updates > 0) Badge {
                Text(if (updates > 99) "99+" else updates.toString(), color = MaterialTheme.colorScheme.onError)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberReturnToTopVisibility(grid: LazyGridState, sortBar: TopAppBarState): Boolean {
    val threshold = with(LocalDensity.current) { 8.dp.roundToPx() }
    var visible by remember(grid, sortBar) { mutableStateOf(false) }
    LaunchedEffect(grid, sortBar, threshold) {
        // 排序栏先消费拖动距离，把它的偏移计入书架的实际滚动位置。
        fun scrollOffset() = grid.firstVisibleItemScrollOffset - sortBar.heightOffset.roundToInt()
        var lastIndex = grid.firstVisibleItemIndex
        var lastOffset = scrollOffset()
        snapshotFlow { Triple(grid.firstVisibleItemIndex, scrollOffset(), grid.isScrollInProgress) }
            .collect { (index, offset, scrolling) ->
                if (index == 0 && offset == 0) {
                    visible = false
                } else if (scrolling) {
                    if (index == lastIndex && abs(offset - lastOffset) < threshold) return@collect
                    visible = index < lastIndex || (index == lastIndex && offset < lastOffset)
                }
                lastIndex = index
                lastOffset = offset
            }
    }
    return visible
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FavoritesRefreshLayout(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    showSortBar: Boolean,
    sortBarState: TopAppBarState,
    sortBar: @Composable () -> Unit,
    modifier: Modifier,
    horizontalPadding: Dp = 4.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val sortScroll = remember(sortBarState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val previous = sortBarState.heightOffset
                sortBarState.heightOffset = previous + available.y
                return Offset(0f, sortBarState.heightOffset - previous)
            }
        }
    }
    ExpressivePullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
    ) {
        Column(Modifier.fillMaxSize().then(if (showSortBar) Modifier.nestedScroll(sortScroll) else Modifier)) {
            if (showSortBar) {
                Box(
                    Modifier.clipToBounds()
                        .layout { measurable, constraints ->
                            val bar = measurable.measure(constraints)
                            val offset = sortBarState.heightOffset.roundToInt().coerceIn(-bar.height, 0)
                            val visibleHeight = bar.height + offset
                            layout(bar.width, visibleHeight) {
                                if (visibleHeight > 0) bar.placeRelative(0, offset)
                            }
                        }
                        .onSizeChanged { sortBarState.heightOffsetLimit = -it.height.toFloat() }
                        .padding(horizontal = horizontalPadding)
                ) {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
                        sortBar()
                    }
                }
            }
            Box(Modifier.fillMaxSize(), content = content)
        }
    }
}

@Composable
internal fun FavoritesSortControl(
    sort: FavoritesSort,
    enabled: Boolean,
    onSortSelected: (FavoritesSort) -> Unit,
    filters: Set<FavoritesFilter> = emptySet(),
    filterCounts: Map<FavoritesFilter, Int>? = null,
    filterEnabled: Boolean = enabled,
    onFilterToggled: (FavoritesFilter) -> Unit = {},
    fillWidth: Boolean = true
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var filterMenuExpanded by remember { mutableStateOf(false) }
    val direction = if (sort.descending) "降序" else "升序"
    val controlColors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
    val buttonPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
    val actionTextStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium)
        Row(
            modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (fillWidth) Arrangement.Start else Arrangement.spacedBy(2.dp)
        ) {
            Box {
                TextButton(
                    onClick = { menuExpanded = true },
                    enabled = enabled,
                    colors = controlColors,
                    shape = androidx.compose.foundation.shape.CircleShape,
                    contentPadding = buttonPadding,
                    modifier = Modifier
                        .height(36.dp)
                        .semantics { contentDescription = "排序方式"; stateDescription = sort.label }
                ) {
                    Text(sort.label, style = actionTextStyle)
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
                val fields = listOf(FavoritesSort.ADDED, FavoritesSort.UPDATED, FavoritesSort.READ)
                AppSelectionMenu(
                    expanded = menuExpanded && enabled && LocalRouteActive.current, onDismissRequest = { menuExpanded = false },
                    choices = fields.map { it.withDescending(sort.descending) }, selected = sort, label = { it.label },
                    onSelect = onSortSelected
                )
            }
            if (fillWidth) Spacer(Modifier.weight(1f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
            if (filterCounts != null) {
                val activeFilters = FavoritesFilter.statusFilters.filter { it in filters }
                val isFiltered = activeFilters.isNotEmpty()
                val matchedCount = activeFilters.sumOf { filterCounts[it] ?: 0 }
                val summary = summarizeFavoritesFilters(filters)
                val filterLabel = if (isFiltered) summary else "筛选"
                Box {
                    TextButton(
                        onClick = { filterMenuExpanded = true },
                        enabled = filterEnabled,
                        shape = androidx.compose.foundation.shape.CircleShape,
                        colors = if (isFiltered) ButtonDefaults.textButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ) else controlColors,
                        contentPadding = buttonPadding,
                        modifier = Modifier
                            .height(36.dp)
                            .semantics {
                                contentDescription = "筛选状态"
                                stateDescription = summary
                            }
                    ) {
                        Icon(
                            Icons.Default.FilterList,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(filterLabel, style = actionTextStyle)
                        if (isFiltered) {
                            Spacer(Modifier.width(6.dp))
                            MetadataPill(
                                matchedCount.toString(),
                                compact = true,
                                enabled = filterEnabled,
                                onSelectedContainer = true
                            )
                        }
                    }
                    AppMultiSelectionMenu(
                        expanded = filterMenuExpanded && filterEnabled && LocalRouteActive.current,
                        onDismissRequest = { filterMenuExpanded = false },
                        choices = FavoritesFilter.entries,
                        isSelected = { entry -> if (entry == FavoritesFilter.ALL) !isFiltered else entry in activeFilters },
                        label = { it.label },
                        trailing = { entry, selected ->
                            Box(Modifier.padding(start = 12.dp)) {
                                MetadataPill(
                                    (filterCounts[entry] ?: 0).toString(),
                                    compact = true,
                                    onSelectedContainer = selected
                                )
                            }
                        },
                        onToggle = onFilterToggled
                    )
                }
            }
            TextButton(
                onClick = { onSortSelected(sort.withDescending(!sort.descending)) },
                enabled = enabled,
                colors = controlColors,
                shape = androidx.compose.foundation.shape.CircleShape,
                contentPadding = buttonPadding,
                modifier = Modifier
                    .height(36.dp)
                    .semantics {
                        contentDescription = if (sort.descending) "切换为升序" else "切换为降序"
                        stateDescription = direction
                    }
            ) {
                Icon(if (sort.descending) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                    contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(direction, style = actionTextStyle)
            }
            }
        }
}

@Composable
private fun NotLoggedInContent(onNavigateToProfile: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.Login,
            contentDescription = "未登录",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "登录后查看书架",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "漫画与轻小说收藏将在这里显示",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        FilledTonalButton(onClick = onNavigateToProfile) {
            Text("前往登录", color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun ErrorContent(error: String, onRetry: () -> Unit) {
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
            text = error,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 32.dp),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        FilledTonalButton(onClick = loadingAction(onRetry)) {
            Text(
                "重试",
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun SelectionTopBar(
    selectedCount: Int,
    enabled: Boolean,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onInvert: () -> Unit,
    horizontalPadding: Dp = 4.dp,
    height: Dp = 48.dp
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .height(height)
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClose, enabled = enabled) {
            Icon(
                Icons.Default.Close,
                "取消选择",
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
        MetadataPill("已选 $selectedCount 部")
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onSelectAll, enabled = enabled) {
            Icon(
                Icons.Default.SelectAll,
                "全选",
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
        IconButton(onClick = onInvert, enabled = enabled) {
            Icon(
                Icons.Default.Deselect,
                "反选",
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun SelectionBottomBar(
    selectedCount: Int,
    enabled: Boolean,
    onDelete: () -> Unit
) {
    Box(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Button(
            onClick = onDelete,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError
            )
        ) {
            Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("移除 $selectedCount 部")
        }
    }
}

private data class ShelfCardStatus(
    val text: String,
    val color: Color,
    val containerColor: Color
)

/**
 * 计算漫画的阅读状态文本、字色与底色胶囊
 */
@Composable
private fun rememberReadingStatus(comic: FavoriteComic, tracking: ShelfReadingRecord? = null): ShelfCardStatus {
    return rememberReadingStatus(
        tracking = tracking,
        lastReadChapterId = comic.browse?.chapterUuid.orEmpty(),
        lastReadChapterName = comic.browse?.chapterName.orEmpty(),
        latestChapterId = comic.lastChapterId,
        latestChapterName = comic.lastChapterName
    )
}

@Composable
private fun rememberReadingStatus(
    tracking: ShelfReadingRecord?,
    lastReadChapterId: String,
    lastReadChapterName: String,
    latestChapterId: String,
    latestChapterName: String = ""
): ShelfCardStatus {
    val result = favoritesReadingStatus(
        tracking, lastReadChapterId, lastReadChapterName,
        latestChapterId, latestChapterName
    )
    val colors = MaterialTheme.colorScheme
    val (textColor, containerColor) = when (result.status) {
        ShelfReadingStatus.UPDATED -> colors.onPrimary to colors.primary
        ShelfReadingStatus.UNREAD -> colors.onTertiaryContainer to colors.tertiaryContainer
        ShelfReadingStatus.READING -> {
            if (result.emphasized) colors.onPrimaryContainer to colors.primaryContainer
            else colors.onSurfaceVariant to colors.surfaceContainerHighest
        }
        ShelfReadingStatus.CAUGHT_UP -> colors.onSurfaceVariant to colors.surfaceContainerHighest
    }
    return ShelfCardStatus(result.text, textColor, containerColor)
}

// region Previews

@Preview(showBackground = true, showSystemUi = false, name = "收藏 - 收藏卡片")
@Composable
private fun FavoriteCardPreview() {
    CopyManga_NeoTheme {
        val mockFavorite = remember {
            FavoriteItem(
                uuid = 1,
                name = null,
                bFolder = false,
                folderId = null,
                comic = FavoriteComic(
                    uuid = "fav-uuid-1",
                    bDisplay = true,
                    name = "示例漫画：冒险者的旅途",
                    pathWord = "adventure-journey",
                    author = listOf(Author("山田太郎", "yamada-taro")),
                    theme = emptyList(),
                    cover = "https://example.com/cover.jpg",
                    status = 0,
                    popular = 10000,
                    datetimeUpdated = "2025-03-15",
                    lastChapterId = "ch-128",
                    lastChapterName = "第 128 话",
                    browse = BrowseInfo(
                        comicUuid = "fav-uuid-1",
                        pathWord = "adventure-journey",
                        chapterUuid = "ch-120",
                        chapterName = "第 120 话"
                    )
                )
            )
        }

        val (statusText, statusColor) = rememberReadingStatus(mockFavorite.comic)
        ComicCard(
            name = mockFavorite.comic.name,
            cover = mockFavorite.comic.cover,
            subtitle = mockFavorite.comic.author?.firstOrNull()?.name,
            statusText = statusText,
            statusColor = statusColor,
            isSelected = false,
            onClick = {}
        )
    }
}

@Preview(showBackground = true, showSystemUi = true, name = "书架 - 完整列表")
@Composable
private fun FavoriteGridPreview() {
    CopyManga_NeoTheme {
        val mockFavorites = remember {
            (1..6).map { index ->
                FavoriteItem(
                    uuid = index,
                    name = null,
                    bFolder = false,
                    folderId = null,
                    comic = FavoriteComic(
                        uuid = "fav-uuid-$index",
                        bDisplay = true,
                        name = when (index) {
                            1 -> "冒险者的奇幻旅途"
                            2 -> "都市灵异事件簿"
                            3 -> "剑与魔法的学院"
                            4 -> "星际迷航记"
                            5 -> "美食大冒险"
                            else -> "异世界悠闲生活"
                        },
                        pathWord = "comic-$index",
                        author = listOf(Author("作者$index", "author-$index")),
                        theme = emptyList(),
                        cover = "https://example.com/cover$index.jpg",
                        status = index % 2,
                        popular = 1000 * index,
                        datetimeUpdated = "2025-03-${10 + index}",
                        lastChapterId = "ch-$index",
                        lastChapterName = "第 ${100 + index} 话",
                        browse = BrowseInfo(
                            comicUuid = "fav-uuid-$index",
                            pathWord = "comic-$index",
                            chapterUuid = when (index % 3) {
                                0 -> "ch-$index"
                                1 -> "ch-${index - 1}"
                                else -> null
                            },
                            chapterName = when (index % 3) {
                                0 -> "第 ${90 + index} 话"
                                1 -> "第 ${80 + index} 话"
                                else -> null
                            }
                        )
                    )
                )
            }
        }

        FavoritesContent(
            uiState = FavoritesUiState(
                favorites = mockFavorites,
                isLoggedIn = true
            ),
            onComicClick = {},
            onNavigateToProfile = {},
            onRefresh = {},
            onExitSelectionMode = {},
            onSelectAll = {},
            onInvertSelection = {},
            onToggleSelection = {},
            onEnterSelectionMode = {},
            onRemoveSelected = {}
        )
    }
}

@Preview(showBackground = true, showSystemUi = true, name = "书架 - 未登录")
@Composable
private fun FavoritesNotLoggedInPreview() {
    CopyManga_NeoTheme {
        FavoritesContent(
            uiState = FavoritesUiState(isLoggedIn = false),
            onComicClick = {},
            onNavigateToProfile = {},
            onRefresh = {},
            onExitSelectionMode = {},
            onSelectAll = {},
            onInvertSelection = {},
            onToggleSelection = {},
            onEnterSelectionMode = {},
            onRemoveSelected = {}
        )
    }
}

// endregion
