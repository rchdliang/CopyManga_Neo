package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.rchdliang.copymanga_neo.domain.model.Theme
import com.rchdliang.copymanga_neo.domain.model.blocks
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ConfirmationDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.model.CommentKind
import com.rchdliang.copymanga_neo.domain.model.CommentTarget
import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import com.rchdliang.copymanga_neo.domain.model.NovelBook
import com.rchdliang.copymanga_neo.domain.model.NovelTag
import com.rchdliang.copymanga_neo.domain.model.NovelVolume
import com.rchdliang.copymanga_neo.domain.model.ShareTarget
import com.rchdliang.copymanga_neo.domain.model.displayBookTitle
import com.rchdliang.copymanga_neo.multiplatform.ui.comments.CommentsDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.comments.CommentsViewModel
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BackHandler
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BookDetailActions
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BookDetailAuthor
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BookDetailBrief
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BookDetailCatalogueHeader
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BookDetailHeader
import com.rchdliang.copymanga_neo.multiplatform.ui.components.rememberDetailCoverOriginal
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BookDetailLayout
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BookDetailRefresh
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BookDetailStatus
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BookDetailSurface
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BookDetailTag
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BookDetailTags
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BookDetailToolbar
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ChapterTitleItem
import com.rchdliang.copymanga_neo.multiplatform.ui.components.DownloadManageBottomBar
import com.rchdliang.copymanga_neo.multiplatform.ui.components.DownloadSelectionTopBar
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalToastHost
import com.rchdliang.copymanga_neo.multiplatform.ui.components.comicCoverSharedElement
import com.rchdliang.copymanga_neo.multiplatform.ui.components.currentComicTransitionData
import com.rchdliang.copymanga_neo.multiplatform.ui.components.isComicSharedTransitionActive
import com.rchdliang.copymanga_neo.multiplatform.ui.components.novelTransitionPath
import com.rchdliang.copymanga_neo.multiplatform.ui.components.toCompactLocale

@Composable
internal fun NovelDetailScreen(
    viewModel: NovelDetailViewModel, comments: CommentsViewModel,
    onVolume: (String, LocalReadingRecord?, NovelReaderSeed) -> Unit, onAuthor: (NovelTag) -> Unit, onTheme: (NovelTag) -> Unit,
    onBack: () -> Unit,
    onNavigateToFavorites: (String) -> Unit = {},
    onNavigateToDownloads: (String) -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val toast = LocalToastHost.current
    ActiveRouteLaunchedEffect(viewModel) { viewModel.start() }
    ActiveRouteLaunchedEffect(state.notice, state.noticeAction) {
        state.notice?.let { message ->
            when (val action = state.noticeAction) {
                is NovelDetailNoticeAction.OpenNovelShelf -> toast.showSnackbar(message, "查看") { onNavigateToFavorites(action.path) }
                NovelDetailNoticeAction.UndoRemoveFromShelf -> toast.showSnackbar(message, "撤销", viewModel::toggleShelf)
                is NovelDetailNoticeAction.OpenDownloads -> toast.showSnackbar(message, "查看") { onNavigateToDownloads(action.path) }
                is NovelDetailNoticeAction.UndoBlock -> toast.showSnackbar(message, "撤销") {
                    viewModel.setBlocked(action.title, action.tag, false)
                }
                null -> toast.showToast(message)
            }
            viewModel.clearNotice()
        }
    }
    val local by viewModel.localData.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshShelfState() }
    NovelPageBody(state.error, state.busy, viewModel::retry) {
        NovelDetailContent(state, local.records, commentsViewModel = comments, onVolume = { id, anchor ->
            onVolume(id, anchor, NovelReaderSeed(state.owner, state.mode, state.book,
                state.volumes.takeUnless { state.volumesLoading || state.volumesError != null }.orEmpty()))
        },
            onAuthor = onAuthor, onTheme = onTheme, onAddToShelf = viewModel::toggleShelf,
            onBlock = viewModel::setBlocked,
            onEnterDownloadMode = viewModel::enterDownloadManagement, onExitDownloadMode = viewModel::exitDownloadManagement,
            onToggleVolumeSelection = viewModel::toggleVolumeSelection, onSelectAllVolumes = viewModel::selectAllVolumes,
            onInvertVolumeSelection = viewModel::invertVolumeSelection, onClearVolumeSelection = viewModel::clearVolumeSelection, onSelectVolumeRange = viewModel::selectVolumeRange,
            onApplyVolumeChanges = viewModel::applyVolumeDownloadChanges,
            onRetryInfo = viewModel::retryBookInfo, onRetryVolumes = viewModel::retryVolumes,
            onBack = onBack, onRefresh = viewModel::retry)
    }
}

@Composable
private fun NovelDetailContent(
    state: NovelDetailState, records: List<LocalReadingRecord>,
    commentsViewModel: CommentsViewModel? = null,
    onAuthor: (NovelTag) -> Unit = {}, onTheme: (NovelTag) -> Unit = {},
    onBlock: (String, Theme?, Boolean) -> Unit = { _, _, _ -> },
    onVolume: (String, LocalReadingRecord?) -> Unit = { _, _ -> },
    onAddToShelf: () -> Unit = {},
    onEnterDownloadMode: (String?) -> Unit = {},
    onExitDownloadMode: () -> Unit = {},
    onToggleVolumeSelection: (String) -> Unit = {},
    onSelectAllVolumes: () -> Unit = {},
    onInvertVolumeSelection: () -> Unit = {},
    onClearVolumeSelection: () -> Unit = {},
    onSelectVolumeRange: (List<String>, Boolean, Boolean, Boolean) -> Unit = { _, _, _, _ -> },
    onApplyVolumeChanges: () -> Unit = {},
    onRetryInfo: () -> Unit = {}, onRetryVolumes: () -> Unit = {},
    onBack: () -> Unit = {}, onRefresh: () -> Unit = {}
) {
    val book = state.book
    val originalCover = rememberDetailCoverOriginal(book?.cover)
    val path = book?.path ?: state.detailPath
    val blockedBook = state.blockedBook
    var confirmBook by remember(path) { mutableStateOf(false) }
    var pendingTag by remember(path) { mutableStateOf<Theme?>(null) }
    if (confirmBook || pendingTag != null) {
        val tag = pendingTag
        val name = tag?.name ?: displayBookTitle(path, book?.name)
        val blocked = if (tag == null) blockedBook else state.blockedThemes.blocks(tag)
        val kind = if (tag == null) "轻小说" else "标签"
        val dismiss = { confirmBook = false; pendingTag = null }
        ConfirmationDialog(
            title = if (blocked) "取消屏蔽$kind" else "屏蔽$kind",
            description = when {
                blocked -> "将「${metadataText(name)}」移出${kind}黑名单？"
                tag == null -> "将跳过「${metadataText(name)}」的详情预载。浏览和搜索时，按黑名单设置模糊封面或隐藏作品。"
                else -> "含「${metadataText(name)}」的漫画和轻小说将按黑名单设置模糊封面或隐藏。按需加载仅过滤详情横卡，关闭详情加载时暂停标签过滤。"
            },
            confirmLabel = if (blocked) "取消屏蔽" else "屏蔽",
            confirmEnabled = !state.savingBlock,
            onConfirm = { onBlock(name, tag, !blocked); dismiss() },
            onDismiss = dismiss
        )
    }
    val grid = rememberLazyGridState()
    val commentsFeatureEnabled = com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalCommentsEnabled.current
    var showComments by rememberSaveable(path) { mutableStateOf(false) }
    LaunchedEffect(commentsFeatureEnabled) {
        if (!commentsFeatureEnabled) showComments = false
    }
    val isInBatchMode = state.selectedVolumeIds != null
    val density = LocalDensity.current
    var bottomBarHeight by remember(path) { mutableIntStateOf(0) }
    var ascending by rememberSaveable(path) { mutableStateOf(true) }
    val volumes = remember(
        state.volumes,
        ascending
    ) { if (ascending) state.volumes else state.volumes.reversed() }
    val displayedIds = volumes.map { it.id }
    val selectedIndices =
        displayedIds.indices.filter { displayedIds[it] in state.selectedVolumeIds.orEmpty() }
    val canSelectBetween = selectedIndices.size >= 2 &&
            selectedIndices.last() - selectedIndices.first() + 1 > selectedIndices.size
    val statuses = novelVolumeStatuses(state)
    val changes = novelDownloadChanges(state)
    BackHandler(enabled = isInBatchMode, isTransient = true, onBack = onExitDownloadMode)
    val platform = novelReaderPlatform()
    val saved = records.filter { it.owner == state.owner && it.kind == "novel" && it.path == path }
        .maxByOrNull { it.updatedAt }
    val target = saved?.let { record -> state.volumes.firstOrNull { it.id == record.chapter } }
        ?: state.volumes.firstOrNull()
    val onContinue: () -> Unit = { target?.let { onVolume(it.id, saved?.takeIf { record -> record.chapter == it.id }) } }
    val readingAction =
        if (saved?.chapter == target?.id && saved != null) "继续阅读" else "开始阅读"
    val readingLabel = target?.let { "$readingAction：${it.name}" } ?: readingAction
    if (commentsFeatureEnabled && showComments && book != null) {
        CommentsDialog(
            target = CommentTarget(CommentKind.NOVEL, book.uuid),
            title = book.name,
            postingAllowed = true,
            viewModel = requireNotNull(commentsViewModel) { "Provide CommentsViewModel to the novel route" },
            onDismiss = { showComments = false }
        )
    }
    val transitionPath = novelTransitionPath(path)
    val transition = currentComicTransitionData(transitionPath)
    val transitionKey = transition?.transitionKey ?: transitionPath
    val transitioning = isComicSharedTransitionActive(transitionPath)
    val headerBook = book ?: transition?.let {
        NovelBook(
            path, it.name, it.cover.orEmpty(),
            it.subtitle?.takeIf { subtitle -> subtitle.isNotBlank() }
                ?.let { subtitle -> listOf(NovelTag(subtitle, "")) }.orEmpty()
        )
    }
    val refreshingDetail = state.busy && book != null
    BookDetailSurface(transitionKey, Modifier.fillMaxSize()) {
        BookDetailRefresh(
            refreshingDetail,
            onRefresh = { if (!state.busy && !state.applyingDownloads) onRefresh() }) {
            BookDetailLayout(
                bookKey = path, title = displayBookTitle(path, headerBook?.name),
                onBack = onBack, readingLabel = readingLabel,
                readingTargetName = target?.name?.takeIf { book != null }, onRead = onContinue,
                modifier = Modifier.fillMaxSize(), gridState = grid,
                topBar = if (isInBatchMode) {
                    {
                        DownloadSelectionTopBar(
                            selectedCount = state.selectedVolumeIds.orEmpty()
                                .intersect(state.managedVolumeIds).size,
                            canSelectBetween = canSelectBetween,
                            onExit = onExitDownloadMode,
                            onSelectAll = onSelectAllVolumes,
                            onInvertSelection = onInvertVolumeSelection,
                            onSelectToLatest = {
                                onSelectVolumeRange(
                                    displayedIds,
                                    true,
                                    true,
                                    true
                                )
                            },
                            onUnselectToLatest = {
                                onSelectVolumeRange(
                                    displayedIds,
                                    true,
                                    true,
                                    false
                                )
                            },
                            onSelectToFirst = {
                                onSelectVolumeRange(
                                    displayedIds,
                                    false,
                                    false,
                                    true
                                )
                            },
                            onUnselectToFirst = {
                                onSelectVolumeRange(
                                    displayedIds,
                                    false,
                                    false,
                                    false
                                )
                            },
                            onSelectBetween = {
                                onSelectVolumeRange(
                                    displayedIds,
                                    true,
                                    false,
                                    true
                                )
                            },
                            onUnselectBetween = {
                                onSelectVolumeRange(
                                    displayedIds,
                                    true,
                                    false,
                                    false
                                )
                            },
                            onClearSelection = onClearVolumeSelection,
                            unitLabel = "卷"
                        )
                    }
                } else null,
                bottomPaddingOverride = if (isInBatchMode)
                    with(density) { bottomBarHeight.toDp() } + 16.dp else null,
                bottomBar = if (isInBatchMode) {
                    {
                        DownloadManageBottomBar(
                            changes.download.size, changes.delete.size, changes.cancel.size,
                            onApplyVolumeChanges,
                            Modifier
                                .align(Alignment.BottomCenter)
                                .onSizeChanged { bottomBarHeight = it.height },
                            unitLabel = "卷"
                        )
                    }
                } else null,
                actions = {
                    if (book != null) IconButton({ confirmBook = true }, enabled = !state.savingBlock) {
                        Icon(Icons.Outlined.Block, if (blockedBook) "取消屏蔽轻小说" else "屏蔽轻小说",
                            tint = if (blockedBook) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    }
                    BookDetailToolbar(
                        ShareTarget.novel(path, displayBookTitle(path, headerBook?.name)),
                        onComments = if (commentsFeatureEnabled) ({ showComments = true }) else null,
                        commentsEnabled = !book?.uuid.isNullOrBlank(),
                        onDownload = {
                            onEnterDownloadMode(null)
                        }.takeIf { state.volumes.isNotEmpty() && book != null && !state.applyingDownloads }
                    )
                },
                header = { titleModifier ->
                    if (headerBook != null) BookDetailHeader(
                        title = displayBookTitle(path, headerBook.name),
                        comicPathWord = transitionPath,
                        cover = if (transitioning && transition != null) transition.cover else headerBook.cover,
                        prefetchedCover = originalCover,
                        coverModifier = Modifier.comicCoverSharedElement(transitionKey),
                        titleModifier = titleModifier,
                        authors = headerBook.authors.map { BookDetailAuthor(it.name, it.path) },
                        status = headerBook.status,
                        updated = headerBook.updated,
                        popularity = headerBook.popular?.toCompactLocale() ?: "--",
                        onAuthor = { authorPath ->
                            headerBook.authors.firstOrNull { it.path == authorPath }
                                ?.let(onAuthor)
                        }
                    )
                    if (book == null) BookDetailStatus(
                        loading = state.bookLoading,
                        message = state.bookError
                            ?: if (state.bookLoading) "正在加载作品详情…" else "作品信息暂缺",
                        onRetry = onRetryInfo, retryEnabled = !state.busy
                    )
                    if (book != null) {
                        BookDetailActions(
                            readingLabel, target != null, onContinue,
                            state.isInShelf,
                            state.isLoggedIn && !state.shelfLoading && book.uuid.isNotBlank(),
                            onAddToShelf
                        )
                        state.bookError?.let { error ->
                            Text(
                                error, color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        if (state.applyingDownloads) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(
                                "正在应用下载更改…",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        BookDetailTags(
                            book.themes.map {
                                BookDetailTag(
                                    it.name,
                                    it.path,
                                    blocked = state.blockedThemes.blocks(Theme(it.name, it.path)),
                                    enabled = it.name.isNotBlank()
                                )
                            },
                            onClick = { if (it.key.isNotBlank()) onTheme(NovelTag(it.name, it.key)) },
                            onLongClick = { pendingTag = Theme(it.name, it.key) })
                        val brief = remember(book.brief) {
                            platform?.plainTextFromHtml(book.brief) ?: book.brief
                        }
                        BookDetailBrief(book.path, brief)
                    }
                }
            ) {
                item(key = "volumes", span = { GridItemSpan(maxLineSpan) }) {
                    BookDetailCatalogueHeader(
                        "分卷列表",
                        "${state.volumes.size} 卷",
                        ascending
                    ) { ascending = !ascending }
                }
                val showVolumesLoading = state.volumesLoading && volumes.isEmpty() &&
                        !refreshingDetail && !(book == null && state.bookLoading)
                if (showVolumesLoading || (!state.volumesLoading && state.volumesError != null)) {
                    item(key = "volumes_status", span = { GridItemSpan(maxLineSpan) }) {
                        BookDetailStatus(
                            state.volumesLoading, state.volumesError ?: "正在加载分卷目录…",
                            onRetryVolumes, retryEnabled = !state.busy
                        )
                    }
                } else if (volumes.isEmpty()) {
                    item(key = "volumes_empty", span = { GridItemSpan(maxLineSpan) }) {
                        EmptyContent(
                            icon = Icons.AutoMirrored.Outlined.MenuBook,
                            title = "暂时没有可阅读的分卷"
                        )
                    }
                }
                items(volumes, key = { it.id }, contentType = { "chapter" }) { volume ->
                    val completed = records.any {
                        it.owner == state.owner && it.kind == "novel" &&
                                it.path == path && it.chapter == volume.id && it.completed
                    }
                    ChapterTitleItem(
                        name = volume.name, isReadCompleted = completed,
                        isSelected = volume.id in state.selectedVolumeIds.orEmpty(),
                        isSelectionMode = isInBatchMode,
                        downloadStatus = statuses[volume.id],
                        downloadProgress = state.downloadTask?.volumes?.firstOrNull { it.volume.id == volume.id }?.progress
                            ?: 0f,
                        onClick = {
                            if (isInBatchMode) onToggleVolumeSelection(volume.id) else onVolume(volume.id, null)
                        },
                        onLongPress = { onEnterDownloadMode(volume.id) }.takeIf { book != null && !state.applyingDownloads },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}


@Preview(name = "小说详情", showBackground = true, widthDp = 412, heightDp = 860)
@Preview(
    name = "小说详情 · 平板深色", showBackground = true, widthDp = 840, heightDp = 900,
    uiMode = 0x20 // Android-compatible preview NIGHT_YES metadata, without an Android dependency.
)
@Composable
private fun NovelDetailPreview() {
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme(dynamicColor = false) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                NovelDetailContent(
                    NovelDetailState(
                        book = NovelBook(
                            "a",
                            "狼与香辛料",
                            "preview://novel-cover",
                            listOf(NovelTag("支仓冻砂", "author")),
                            brief = "旅行商人与贤狼的旅途。示例简介用于检查单行截断与点击展开后的布局。",
                            status = "连载中",
                            updated = "2026-10-11"
                        ),
                        volumes = listOf(
                            NovelVolume("1", "第一卷 · 旅途的起点", 1, null, "2"),
                            NovelVolume("2", "第二卷 · 遥远的灯火", 2, "1", null)
                        )
                    ), emptyList()
                )
            }
        }
    }
}

@Preview(name = "小说详情 · 加载", showBackground = true, widthDp = 412, heightDp = 860)
@Composable
private fun NovelDetailLoadingPreview() {
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme {
        NovelDetailContent(
            NovelDetailState(
                busy = true,
                bookLoading = true, volumesLoading = true
            ), emptyList()
        )
    }
}

@Preview(
    name = "小说详情 · 信息缺失与目录失败",
    showBackground = true,
    widthDp = 412,
    heightDp = 860
)
@Composable
private fun NovelDetailMissingPreview() {
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme {
        NovelDetailContent(
            NovelDetailState(
                book = NovelBook("missing-pathword", "missing-pathword", "", emptyList()),
                volumesError = "分卷目录加载失败"
            ), emptyList()
        )
    }
}

@Preview(
    name = "小说详情 · 详情失败且目录可用",
    showBackground = true,
    widthDp = 412,
    heightDp = 860
)
@Composable
private fun NovelDetailPartialPreview() {
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme {
        NovelDetailContent(
            NovelDetailState(
                detailPath = "sample",
                bookError = "作品详情加载失败",
                volumes = listOf(NovelVolume("1", "第一卷", 1, null, null))
            ), emptyList()
        )
    }
}
