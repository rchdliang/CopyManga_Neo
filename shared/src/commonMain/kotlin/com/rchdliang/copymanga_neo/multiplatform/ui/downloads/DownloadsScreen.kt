package com.rchdliang.copymanga_neo.multiplatform.ui.downloads

import com.rchdliang.copymanga_neo.multiplatform.ui.components.LabelWithPill

import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyVerticalGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.verticalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import androidx.compose.runtime.*
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ConfirmRemovalDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.model.DownloadKind
import com.rchdliang.copymanga_neo.domain.model.DownloadProgressInfo
import com.rchdliang.copymanga_neo.domain.model.DownloadTaskStatus
import com.rchdliang.copymanga_neo.domain.model.DownloadedComicInfo
import com.rchdliang.copymanga_neo.domain.model.comicDownloadKey
import com.rchdliang.copymanga_neo.domain.model.displayBookTitle
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicCard
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalToastHost
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ShelfGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.novelTransitionPath
import com.rchdliang.copymanga_neo.multiplatform.ui.export.ComicExportDialogs
import com.rchdliang.copymanga_neo.multiplatform.ui.export.ComicExportProgress
import com.rchdliang.copymanga_neo.multiplatform.ui.export.ComicExportViewModel
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme

@Composable
fun DownloadsScreen(
    onComicClick: (String) -> Unit = {},
    viewModel: DownloadsViewModel,
    exportViewModel: ComicExportViewModel,
    onExportChapters: (List<String>) -> Unit,
    onDiscover: () -> Unit = {},
    onNovelClick: (String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var confirmRemoval by remember(uiState.selectedKeys, uiState.loadError) { mutableStateOf(false) }
    val selectedBooks = uiState.downloadedBooks.filter { it.key in uiState.selectedKeys }
    val selectedChapters = selectedBooks.filterIsInstance<DownloadedBookItem.Comic>().sumOf { it.info.downloadedChapters }
    val selectedVolumes = selectedBooks.filterIsInstance<DownloadedBookItem.Novel>().sumOf { it.info.volumes.size }
    if (confirmRemoval && LocalRouteActive.current) ConfirmRemovalDialog(
        "删除所选下载？", "将删除 ${uiState.selectedKeys.size} 部作品，共 $selectedChapters 章漫画、$selectedVolumes 卷小说的离线内容。再次离线阅读需要重新下载。",
        onConfirm = { confirmRemoval = false; viewModel.deleteSelected() },
        onDismiss = { confirmRemoval = false }
    )
    val exportState = exportViewModel.progress.collectAsStateWithLifecycle()
    val exportingComics by remember(exportState) {
        derivedStateOf {
            val state = exportState.value
            if (state.running) state.plan?.comics?.map { it.pathWord }?.toSet().orEmpty() else emptySet()
        }
    }
    val toast = LocalToastHost.current
    ActiveRouteLaunchedEffect(uiState.message) {
        uiState.message?.let { toast.showToast(it); viewModel.clearMessage() }
    }
    ComicExportDialogs(exportViewModel)

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (uiState.loadError == null) ComicExportProgress(
            exportViewModel.progress, exportViewModel::cancel,
            Modifier.widthIn(max = 1120.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )
        DownloadsContent(
            uiState = uiState,
            onReload = viewModel::reload,
            onDiscover = onDiscover,
            onComicClick = onComicClick,
            onNovelClick = onNovelClick,
            onExitSelectionMode = viewModel::exitSelectionMode,
            onSelectAll = viewModel::selectAll,
            onInvertSelection = viewModel::invertSelection,
            onPause = viewModel::pauseTask,
            onResume = viewModel::resumeTask,
            onCancel = viewModel::cancelTask,
            onToggleSelection = viewModel::toggleSelection,
            onEnterSelectionMode = viewModel::enterSelectionMode,
            onDeleteSelected = { confirmRemoval = true },
            onExportSelected = {
                val comics = uiState.selectedComicPathWords.toList()
                viewModel.exitSelectionMode()
                onExportChapters(comics)
            },
            exportingComics = exportingComics,
            onConsumePendingScroll = viewModel::clearPendingScroll,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * 下载页纯 UI 内容，Preview 可直接传入下载状态而无需初始化数据库和 Hilt。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadsContent(
    uiState: DownloadsUiState,
    onComicClick: (String) -> Unit,
    onExitSelectionMode: () -> Unit,
    onSelectAll: () -> Unit,
    onInvertSelection: () -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onToggleSelection: (String) -> Unit,
    onEnterSelectionMode: (String) -> Unit,
    onDeleteSelected: () -> Unit,
    onReload: () -> Unit = {},
    modifier: Modifier = Modifier,
    onExportSelected: () -> Unit = {},
    exportingComics: Set<String> = emptySet(),
    onDiscover: () -> Unit = {},
    onNovelClick: (String) -> Unit = {},
    onConsumePendingScroll: () -> Unit = {}
) {
    val activeDownloads = uiState.activeDownloads
    val downloadedCount = uiState.downloadedBooks.size
    val selectedComics = uiState.selectedComicPathWords
    val hasActive = activeDownloads.isNotEmpty()
    val hasDownloaded = downloadedCount > 0
    val gridState = rememberLazyGridState()
    LaunchedEffect(
        uiState.pendingScrollPath,
        activeDownloads,
        uiState.downloadedBooks,
        uiState.isSelectionMode,
        uiState.isLoading
    ) {
        val target = uiState.pendingScrollPath ?: return@LaunchedEffect
        val selectionOffset = if (uiState.isSelectionMode) 1 else 0
        val activeIndex = activeDownloads.entries.indexOfFirst { (key, info) ->
            info.comicPathWord == target || key == target
        }
        if (activeIndex >= 0) {
            gridState.animateScrollToItem(selectionOffset + 1 + activeIndex)
            onConsumePendingScroll()
            return@LaunchedEffect
        }
        val bookIndex = uiState.downloadedBooks.indexOfFirst { item ->
            when (item) {
                is DownloadedBookItem.Comic -> item.info.pathWord == target
                is DownloadedBookItem.Novel -> item.info.book.path == target
            }
        }
        if (bookIndex >= 0) {
            val activeBlock = if (hasActive) 1 + activeDownloads.size else 0
            gridState.animateScrollToItem(selectionOffset + activeBlock + 1 + bookIndex)
            onConsumePendingScroll()
        }
    }
    if (uiState.loadError != null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyContent(
                icon = Icons.Outlined.ErrorOutline,
                title = "下载记录读取失败",
                description = uiState.loadError,
                modifier = Modifier.verticalScrollWithMouse(rememberScrollState())
            ) {
                FilledTonalButton(onClick = onReload) { Text("重新读取") }
            }
        }
        return
    }
    if (uiState.isLoading && !hasActive && !hasDownloaded) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        return
    }
    val density = LocalDensity.current
    val windowWidth = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val isWide = windowWidth >= 840.dp
    val screenPadding = if (isWide) 24.dp else 16.dp
    // 下载任务与书架网格共用滚动容器，补足整行项目原有的边距和行距。
    val sectionInset = screenPadding - ShelfGrid.sidePadding
    val extraGap = (if (isWide) 16.dp else 12.dp) - ShelfGrid.spacing
    val sectionModifier = Modifier.padding(horizontal = sectionInset).padding(bottom = extraGap)
    val bottomPadding = if (uiState.isSelectionMode) 104.dp else 24.dp

    if (!hasActive && !hasDownloaded) {
        val emptyScroll = rememberScrollState()
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 1120.dp).fillMaxSize().padding(screenPadding)
            ) {
                DownloadsSectionHeader(title = "已下载", countText = "0 部")
                Box(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyDownloadSection(
                        onDiscover = onDiscover,
                        modifier = Modifier.verticalScrollWithMouse(emptyScroll)
                    )
                }
            }
        }
        return
    }

    com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicPreloadEffect(
        uiState.downloadedBooks.filterIsInstance<DownloadedBookItem.Comic>().map { it.info.pathWord } +
            activeDownloads.values.filter { it.kind == DownloadKind.COMIC }.map { it.comicPathWord })
    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val effectiveWidth = maxWidth.coerceAtMost(1120.dp)
        val compactCard = ShelfGrid.usesCompactOverlay(effectiveWidth)
        BackHandler(enabled = uiState.isSelectionMode, isTransient = true) {
            onExitSelectionMode()
        }

        MouseDragLazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(ShelfGrid.minWidth(effectiveWidth)),
            modifier = Modifier
                .widthIn(max = 1120.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = ShelfGrid.sidePadding,
                end = ShelfGrid.sidePadding,
                top = screenPadding,
                bottom = bottomPadding
            ),
            horizontalArrangement = Arrangement.spacedBy(ShelfGrid.spacing),
            verticalArrangement = Arrangement.spacedBy(ShelfGrid.spacing)
        ) {
            if (uiState.isSelectionMode) {
                stickyHeader(key = "selection_bar") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.large,
                        modifier = sectionModifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = onExitSelectionMode) {
                                Icon(
                                    Icons.Default.Close,
                                    "取消选择",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text("已选 ${uiState.selectedKeys.size} 部", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = onSelectAll) {
                                Icon(
                                    Icons.Default.SelectAll,
                                    "全选",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(onClick = onInvertSelection) {
                                Icon(
                                    Icons.Default.Deselect,
                                    "反选",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            if (hasActive) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "active_header") {
                    DownloadsSectionHeader(
                        title = "下载任务",
                        modifier = sectionModifier,
                        countText = "${activeDownloads.size} 个任务"
                    )
                }
                activeDownloads.entries.forEach { (pathWord, progressInfo) ->
                    val paused =
                        progressInfo.status == DownloadTaskStatus.PAUSED || progressInfo.status == DownloadTaskStatus.PAUSED_BY_RISK
                    val isError = progressInfo.status == DownloadTaskStatus.ERROR
                    item(span = { GridItemSpan(maxLineSpan) }, key = "active_$pathWord") {
                        Box(
                            modifier = sectionModifier.fillMaxWidth(),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            DownloadingCard(
                                name = "${if (progressInfo.kind == DownloadKind.NOVEL) "轻小说" else "漫画"} · ${progressInfo.name}",
                                cover = progressInfo.cover,
                                progressInfo = progressInfo,
                                unitLabel = if (progressInfo.kind == DownloadKind.NOVEL) "卷" else "章",
                                isPaused = paused,
                                onPauseResume = {
                                    if (paused) onResume(pathWord)
                                    else onPause(pathWord)
                                },
                                onCancel = { onCancel(pathWord) },
                                onRetry = if (isError) {
                                    { onResume(pathWord) }
                                } else null,
                                modifier = Modifier
//                                    .widthIn(max = 840.dp)
                                    .fillMaxWidth()
                            )
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "spacer") {
                    Spacer(Modifier.height(8.dp + extraGap))
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }, key = "downloaded_header") {
                DownloadsSectionHeader(
                    title = "已下载",
                    modifier = sectionModifier,
                    countText = if (uiState.isLoading && !hasDownloaded) null else "$downloadedCount 部",
                    loading = uiState.isLoading
                )
            }

            if (hasDownloaded) {
                items(uiState.downloadedBooks, key = { it.key }) { item ->
                    when (item) {
                        is DownloadedBookItem.Novel -> {
                            val downloaded = item.info
                            val book = downloaded.book
                            ComicCard(
                                name = displayBookTitle(book.path, book.name),
                                compactOverlay = compactCard,
                                cover = book.cover,
                                subtitle = "${downloaded.volumes.size} 卷", coverKind = DownloadKind.NOVEL,
                                isSelected = item.key in uiState.selectedKeys,
                                sharedTransitionKey = if (uiState.isSelectionMode) null else "novel:downloads:${book.path}",
                                comicPathWord = novelTransitionPath(book.path),
                                onClick = {
                                    if (uiState.isSelectionMode) onToggleSelection(item.key)
                                    else onNovelClick(book.path)
                                },
                                onLongClick = { onEnterSelectionMode(item.key) }
                            )
                        }

                        is DownloadedBookItem.Comic -> {
                            val comic = item.info
                            ComicCard(
                                name = comic.name, cover = comic.cover,
                                compactOverlay = compactCard,
                                subtitle = "${comic.downloadedChapters} 章", coverKind = DownloadKind.COMIC,
                                isSelected = item.key in uiState.selectedKeys,
                                sharedTransitionKey = if (uiState.isSelectionMode) null else "downloads:${comic.pathWord}",
                                comicPathWord = comic.pathWord,
                                allowPendingContent = true,
                                onClick = {
                                    if (uiState.isSelectionMode) onToggleSelection(item.key)
                                    else onComicClick(comic.pathWord)
                                },
                                onLongClick = { onEnterSelectionMode(item.key) }
                            )
                        }
                    }
                }
            } else if (!uiState.isLoading) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "downloaded_empty") {
                    EmptyDownloadSection(onDiscover = onDiscover, modifier = Modifier.padding(horizontal = sectionInset))
                }
            }
        }

        if (uiState.isSelectionMode) {
            BottomAppBar(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 1120.dp)
                    .fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                actions = {
                    if (selectedComics.isNotEmpty()) Button(
                        onClick = onExportSelected,
                        enabled = exportingComics.isEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 16.dp, end = 4.dp)
                    ) {
                        Icon(Icons.Default.Save, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "导出 ${selectedComics.size} 部漫画",
                            color = LocalContentColor.current
                        )
                    }
                    Button(
                        onClick = onDeleteSelected,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp, end = 16.dp),
                        enabled = uiState.selectedKeys.isNotEmpty() && selectedComics.none { it in exportingComics },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "删除 ${uiState.selectedKeys.size} 部",
                            color = LocalContentColor.current
                        )
                    }
                }
            )
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun DownloadsSectionHeader(
    title: String,
    countText: String?,
    modifier: Modifier = Modifier,
    loading: Boolean = false
) {
    Row(
        modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LabelWithPill(title, countText, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        if (loading) LoadingIndicator(Modifier.size(24.dp))
    }
}

@Composable
private fun EmptyDownloadSection(
    onDiscover: () -> Unit,
    modifier: Modifier = Modifier
) {
    EmptyContent(
        icon = Icons.Outlined.Download,
        title = "还没有下载的作品",
        description = "在作品详情页下载漫画章节或小说分卷，即可离线阅读。",
        modifier = modifier
    ) {
        FilledTonalButton(onClick = onDiscover) {
            Text("去找作品", color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

private fun previewDownloadsUiState(selectionMode: Boolean = false): DownloadsUiState {
    val active = DownloadProgressInfo(
        comicPathWord = "preview-active",
        name = "异世界冒险手册",
        cover = null,
        completedChapters = 3,
        totalChapters = 12,
        overallProgress = 0.32f,
        currentChapterIndex = 4,
        currentChapterName = "第 4 话",
        currentChapterProgress = 0.68f,
        status = DownloadTaskStatus.DOWNLOADING,
        statusText = "正在下载图片 21/32",
        downloadedImages = 21,
        totalImages = 32,
        speedBytesPerSecond = 780 * 1024L
    )
    val downloaded = (1..6).map { index ->
        DownloadedComicInfo(
            pathWord = "preview-downloaded-${index}",
            name = listOf(
                "星海漫游指南",
                "雨夜侦探社",
                "魔法学院日常",
                "机械纪元",
                "山海食堂",
                "月下旅人"
            )[index - 1],
            cover = null,
            authorNames = "示例作者 $index",
            statusDisplay = if (index % 2 == 0) "已完结" else "连载中",
            lastUpdate = "2026-08-${10 + index}",
            lastChapterName = "第 ${40 + index} 话",
            brief = "用于 Android Studio Preview 的本地示例数据",
            totalChapters = 48,
            downloadedChapters = 8 * index,
            downloadAt = index.toLong()
        )
    }
    return DownloadsUiState(
        downloadedBooks = downloaded.map { DownloadedBookItem.Comic(it) },
        activeDownloads = mapOf(active.comicPathWord to active),
        isSelectionMode = selectionMode,
        selectedKeys = if (selectionMode) {
            downloaded.take(2).map { comicDownloadKey(it.pathWord) }.toSet()
        } else {
            emptySet()
        }
    )
}

@Preview(
    showBackground = true,
    name = "下载 - 手机",
    widthDp = 411,
    heightDp = 891
)
@Composable
private fun DownloadsScreenPreview() {
    CopyManga_NeoTheme {
        DownloadsContent(
            uiState = previewDownloadsUiState(),
            onComicClick = {},
            onExitSelectionMode = {},
            onSelectAll = {},
            onInvertSelection = {},
            onPause = {},
            onResume = {},
            onCancel = {},
            onToggleSelection = {},
            onEnterSelectionMode = {},
            onDeleteSelected = {}
        )
    }
}

@Preview(showBackground = true, name = "下载 - 空状态手机", widthDp = 411, heightDp = 891)
@Preview(showBackground = true, name = "下载 - 空状态桌面", widthDp = 1280, heightDp = 800)
@Composable
private fun DownloadsEmptyPreview() {
    CopyManga_NeoTheme(dynamicColor = false) {
        DownloadsContent(
            uiState = DownloadsUiState(isLoading = false),
            onComicClick = {},
            onExitSelectionMode = {},
            onSelectAll = {},
            onInvertSelection = {},
            onPause = {},
            onResume = {},
            onCancel = {},
            onToggleSelection = {},
            onEnterSelectionMode = {},
            onDeleteSelected = {}
        )
    }
}

@Preview(
    showBackground = true,
    name = "下载 - 平板横屏",
    widthDp = 1280,
    heightDp = 800
)
@Composable
private fun DownloadsTabletPreview() {
    CopyManga_NeoTheme {
        DownloadsContent(
            uiState = previewDownloadsUiState(),
            onComicClick = {},
            onExitSelectionMode = {},
            onSelectAll = {},
            onInvertSelection = {},
            onPause = {},
            onResume = {},
            onCancel = {},
            onToggleSelection = {},
            onEnterSelectionMode = {},
            onDeleteSelected = {}
        )
    }
}

@Preview(showBackground = true, name = "下载 - 多选管理", widthDp = 411, heightDp = 891)
@Composable
private fun DownloadsSelectionPreview() {
    CopyManga_NeoTheme {
        DownloadsContent(
            uiState = previewDownloadsUiState(selectionMode = true),
            onComicClick = {},
            onExitSelectionMode = {},
            onSelectAll = {},
            onInvertSelection = {},
            onPause = {},
            onResume = {},
            onCancel = {},
            onToggleSelection = {},
            onEnterSelectionMode = {},
            onDeleteSelected = {}
        )
    }
}
