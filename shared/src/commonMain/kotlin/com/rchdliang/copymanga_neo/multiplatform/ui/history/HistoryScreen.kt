package com.rchdliang.copymanga_neo.multiplatform.ui.history

import com.rchdliang.copymanga_neo.multiplatform.ui.components.loadingAction

import com.rchdliang.copymanga_neo.multiplatform.ui.components.ConfirmationDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LabelWithPill
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyVerticalGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.TabContentPager
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText
import com.rchdliang.copymanga_neo.multiplatform.ui.components.verticalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.outlined.History
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ExpressivePullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.model.Author
import com.rchdliang.copymanga_neo.domain.model.BrowseHistoryItem
import com.rchdliang.copymanga_neo.domain.model.BrowseHistoryKind
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalToastHost
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme

@Composable
fun HistoryScreen(
    onNavigateBack: () -> Unit,
    onComicClick: (String) -> Unit,
    onNovelClick: (String) -> Unit,
    onLoginClick: () -> Unit,
    onHistoryCleared: () -> Unit,
    viewModel: HistoryViewModel
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val toastHost = LocalToastHost.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onScreenResumed() }
    ActiveRouteLaunchedEffect(state.toastMessage) {
        state.toastMessage?.let {
            toastHost.showToast(it)
            viewModel.clearToastMessage()
        }
    }
    ActiveRouteLaunchedEffect(state.clearCompleted) {
        if (state.clearCompleted) {
            onHistoryCleared()
            viewModel.consumeClearCompleted()
        }
    }
    HistoryContent(
        uiState = state,
        onNavigateBack = onNavigateBack,
        onComicClick = onComicClick,
        onNovelClick = onNovelClick,
        onLoginClick = onLoginClick,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onRequestClear = viewModel::requestClear,
        onDismissClear = viewModel::dismissClearConfirmation,
        onConfirmClear = viewModel::confirmClear
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HistoryContent(
    uiState: HistoryUiState,
    onNavigateBack: () -> Unit,
    onComicClick: (String) -> Unit,
    onNovelClick: (String) -> Unit,
    onLoginClick: () -> Unit,
    onRefresh: (BrowseHistoryKind) -> Unit,
    onLoadMore: (BrowseHistoryKind) -> Unit,
    onRequestClear: (BrowseHistoryKind) -> Unit,
    onDismissClear: () -> Unit,
    onConfirmClear: () -> Unit
) {
    val kinds = BrowseHistoryKind.entries
    val pager = rememberPagerState { kinds.size }
    val scope = rememberCoroutineScope()
    val currentKind = kinds[pager.currentPage]
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        TopAppBar(
            title = { Text("云端记录") },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            },
            actions = {
                if (uiState.isLoggedIn) IconButton(onClick = { onRequestClear(currentKind) },
                    enabled = !pager.isScrollInProgress && !uiState.isClearing && uiState.lists.getValue(currentKind).items.isNotEmpty()) {
                    Icon(Icons.Outlined.DeleteSweep, "清空${currentKind.label}浏览记录")
                }
            },
            windowInsets = WindowInsets(0, 0, 0, 0)
        )
        if (!uiState.isLoggedIn) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (uiState.isCheckingLogin) LoadingIndicator()
                else EmptyContent(
                    icon = Icons.AutoMirrored.Filled.Login, title = "登录后查看云端浏览记录",
                    modifier = Modifier.verticalScrollWithMouse(rememberScrollState())
                ) {
                    FilledTonalButton(onClick = onLoginClick) { Text("前往登录") }
                }
            }
        } else Column(Modifier.widthIn(max = 960.dp).fillMaxSize()) {
            PrimaryTabRow(selectedTabIndex = pager.currentPage, modifier = Modifier.padding(horizontal = 16.dp)) {
                kinds.forEachIndexed { index, kind ->
                    Tab(
                        selected = pager.currentPage == index,
                        onClick = { scope.launch { pager.animateScrollToPage(index) } },
                        selectedContentColor = MaterialTheme.colorScheme.primary,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        text = {
                            LabelWithPill(kind.label, uiState.lists.getValue(kind).total?.toString(),
                                style = MaterialTheme.typography.labelLarge, compact = true)
                        }
                    )
                }
            }
            TabContentPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
                val kind = kinds[page]
                HistoryPage(
                    kind = kind, state = uiState.lists.getValue(kind),
                    active = page == pager.settledPage, clearing = uiState.isClearing,
                    onRefresh = { onRefresh(kind) }, onLoadMore = { onLoadMore(kind) },
                    onOpen = if (kind == BrowseHistoryKind.COMIC) onComicClick else onNovelClick
                )
            }
        }
    }
    uiState.pendingClear?.let { kind ->
        ConfirmationDialog(
            title = "清空${kind.label}浏览记录？",
            description = "将清空当前账号的全部云端${kind.label}浏览记录，此操作无法撤销。",
            confirmLabel = "确认清空", onConfirm = onConfirmClear, onDismiss = onDismissClear,
            confirmEnabled = !uiState.isClearing, destructive = true
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryPage(
    kind: BrowseHistoryKind, state: HistoryListState, active: Boolean, clearing: Boolean,
    onRefresh: () -> Unit, onLoadMore: () -> Unit, onOpen: (String) -> Unit
) {
    if (kind == BrowseHistoryKind.COMIC && active) {
        com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicPreloadEffect(state.items.map { it.pathWord })
    }
    val refreshing = state.loading && state.nextOffset == 0
    ExpressivePullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { if (!clearing && !refreshing) onRefresh() },
        modifier = Modifier.fillMaxSize()
    ) {
        MouseDragLazyVerticalGrid(
            columns = GridCells.Adaptive(360.dp), modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.error != null && state.nextOffset == 0) item(span = { GridItemSpan(maxLineSpan) }) {
                TextButton(onClick = onRefresh, enabled = !clearing) { Text("${state.error}，点击重试") }
            }
            if (state.items.isEmpty() && !state.loading && state.error == null) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyContent(
                    icon = Icons.Outlined.History, title = "暂无云端${kind.label}浏览记录",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp)
                )
            }
            items(state.items, key = { it.key }) { item ->
                HistoryRow(item, kind, enabled = !clearing, onClick = { onOpen(item.pathWord) })
            }
            if (state.nextOffset != null && state.nextOffset > 0) item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                    when {
                        state.error != null -> TextButton(onClick = loadingAction(onLoadMore), enabled = !clearing) {
                            Text("${state.error}，重试加载更多")
                        }
                        state.loading -> LoadingIndicator()
                        active && !clearing -> ActiveRouteLaunchedEffect(state.nextOffset) { onLoadMore() }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(item: BrowseHistoryItem, kind: BrowseHistoryKind, enabled: Boolean, onClick: () -> Unit) {
    val unit = if (kind == BrowseHistoryKind.NOVEL) "分卷" else "章节"
    com.rchdliang.copymanga_neo.multiplatform.ui.components.ReadingHistoryRow(
        comicPathWord = if (kind == BrowseHistoryKind.COMIC) item.pathWord
            else com.rchdliang.copymanga_neo.multiplatform.ui.components.novelTransitionPath(item.pathWord),
        title = item.name,
        cover = item.cover,
        authors = item.authors.joinToString(" / ") { it.name },
        enabled = enabled,
        onClick = onClick
    ) {
        Text("上次读到：${metadataText(item.lastReadChapterName?.takeIf { it.isNotBlank() } ?: "暂无${unit}记录")}",
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        item.latestChapterName?.takeIf { it.isNotBlank() }?.let {
            Text(
                "最新${unit}：${metadataText(it)}", color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 740, name = "浏览记录 - 手机")
@Preview(showBackground = true, widthDp = 840, heightDp = 700, name = "浏览记录 - 平板")
@Composable
private fun HistoryPreview() {
    CopyManga_NeoTheme {
        HistoryContent(
            uiState = HistoryUiState(
                isCheckingLogin = false, isLoggedIn = true,
                lists = mapOf(BrowseHistoryKind.NOVEL to HistoryListState(total = 0),
                    BrowseHistoryKind.COMIC to HistoryListState(total = 31, items = listOf(
                    BrowseHistoryItem(
                        1, "示例漫画", "sample", null, listOf(Author("示例作者", null)),
                        "chapter-1", "第01话", "chapter-68", "第68话"
                    )
                )))
            ),
            onNavigateBack = {},
            onComicClick = {},
            onNovelClick = {},
            onLoginClick = {},
            onRefresh = {},
            onLoadMore = {},
            onRequestClear = {},
            onDismissClear = {},
            onConfirmClear = {}
        )
    }
}
