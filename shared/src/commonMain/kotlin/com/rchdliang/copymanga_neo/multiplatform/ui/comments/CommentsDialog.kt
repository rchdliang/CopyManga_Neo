package com.rchdliang.copymanga_neo.multiplatform.ui.comments

import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppDropdownMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppCommandMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MenuCommand
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MenuCommandGroup
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.mouseDragScroll
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import com.rchdliang.copymanga_neo.multiplatform.ui.components.verticalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BackHandler
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ExpressivePullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import com.rchdliang.copymanga_neo.multiplatform.ui.components.rememberTextClipboard
import com.rchdliang.copymanga_neo.multiplatform.ui.components.copyText
import kotlinx.coroutines.CoroutineStart
import androidx.compose.ui.text.AnnotatedString
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalToastHost
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppToastHost
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.multiplatform.ui.components.edgeToEdgeDialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.model.CommentKind
import com.rchdliang.copymanga_neo.domain.model.CommentTarget
import com.rchdliang.copymanga_neo.domain.model.CommentText
import com.rchdliang.copymanga_neo.domain.model.MangaComment
import com.rchdliang.copymanga_neo.multiplatform.ui.preview.PreviewAwareAsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

/** 手机底部弹层、平板右侧面板共用评论状态，不退出当前阅读章节。 */
@Composable
fun CommentsDialog(
    target: CommentTarget,
    title: String,
    onDismiss: () -> Unit,
    postingAllowed: Boolean = true,
    onLogin: (() -> Unit)? = null,
    comicPathWord: String? = null,
    viewModel: CommentsViewModel,
    initialReport: MangaComment? = null,
    onFeedChanged: (CommentFeed) -> Unit = {}
) {
    CommentsPanel(
        target, title, onDismiss, postingAllowed, onLogin, comicPathWord, viewModel, initialReport,
        onFeedChanged = onFeedChanged
    )
}

/** 评论弹层和章末完整评论区共用加载、发表、举报及分页逻辑。 */
@Composable
internal fun CommentsPanel(
    target: CommentTarget,
    title: String,
    onDismiss: () -> Unit,
    postingAllowed: Boolean = true,
    onLogin: (() -> Unit)? = null,
    comicPathWord: String? = null,
    viewModel: CommentsViewModel,
    initialReport: MangaComment? = null,
    embedded: Boolean = false,
    modifier: Modifier = Modifier,
    onFeedChanged: (CommentFeed) -> Unit = {},
    onClosed: () -> Unit = {},
    // 由嵌入宿主协调翻页与评论滚动；弹层默认不接管任何手势。
    navigationModifier: (list: ScrollableState, blocked: Boolean, canLeaveEnd: () -> Boolean) -> Modifier = { _, _, _ -> Modifier }
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentTime by produceState(initialValue = CommentMoment.now()) {
        while (true) {
            value = CommentMoment.now()
            delay(60_000.milliseconds)
        }
    }
    var confirmDiscard by remember(target) { mutableStateOf(false) }
    var loginAfterDiscard by remember(target) { mutableStateOf(false) }
    var composerOpen by remember(target) { mutableStateOf(false) }
    var fabVisible by remember(target, state.parent?.id) { mutableStateOf(true) }
    val keyboard = LocalSoftwareKeyboardController.current
    val dismiss = {
        if (!state.posting && !state.deleting) {
            loginAfterDiscard = false
            if (viewModel.hasDraft()) confirmDiscard = true else onDismiss()
        }
    }
    val closeComposer = {
        if (!state.posting) {
            keyboard?.hide()
            composerOpen = false
        }
    }
    val back = {
        when {
            state.posting || state.reporting || state.deleting -> Unit
            state.reportTarget != null -> viewModel.closeReport()
            composerOpen -> closeComposer()
            state.parent != null -> viewModel.backToComments()
            else -> dismiss()
        }
    }
    val routeActive = LocalRouteActive.current
    DisposableEffect(routeActive, target, viewModel, comicPathWord) {
        if (routeActive && (!embedded || viewModel.uiState.value.target != target)) {
            viewModel.open(target, postingAllowed, comicPathWord)
        }
        // 章末页离开视口后仍保留草稿；请求随阅读器的 ViewModel 生命周期结束。
        onDispose { if (routeActive && !embedded) viewModel.close() }
    }
    ActiveRouteLaunchedEffect(state.feed, state.target) {
        if (state.target == target && !state.feed.loading && state.feed.error == null) {
            onFeedChanged(state.feed)
        }
    }
    ActiveRouteLaunchedEffect(state.closed) { if (state.closed) onClosed() }
    ActiveRouteLaunchedEffect(target, initialReport?.id, state.target) {
        if (state.target == target && initialReport != null) viewModel.openReport(initialReport)
    }
    val rootList = rememberLazyStaggeredGridState()
    val replyList = rememberLazyStaggeredGridState()
    LaunchedEffect(target) {
        rootList.requestScrollToItem(0)
        replyList.requestScrollToItem(0)
    }
    val listState = if (state.parent == null) rootList else replyList
    LaunchedEffect(state.parent?.id) {
        if (state.parent != null) replyList.scrollToItem(0)
    }
    val scrollThreshold = with(LocalDensity.current) { 8.dp.roundToPx() }
    LaunchedEffect(listState) {
        var lastIndex = listState.firstVisibleItemIndex
        var lastOffset = listState.firstVisibleItemScrollOffset
        snapshotFlow {
            Triple(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                listState.isScrollInProgress
            )
        }.distinctUntilChanged().collect { (index, offset, scrolling) ->
            if (!scrolling) {
                if (index == 0 && offset == 0) fabVisible = true
                lastIndex = index
                lastOffset = offset
                return@collect
            }
            val atStart = index == 0 && offset == 0
            if (!atStart && index == lastIndex && abs(offset - lastOffset) < scrollThreshold) return@collect
            fabVisible = atStart || index < lastIndex || (index == lastIndex && offset < lastOffset)
            lastIndex = index
            lastOffset = offset
        }
    }
    // 数据变更必须完成布局后才判断触底，避免分页结果回来时连续抢跑下一页。
    ActiveRouteLaunchedEffect(listState, target, state.parent?.id) {
        snapshotFlow {
            val feed = state.feed
            val layout = listState.layoutInfo
            val expectedItems =
                feed.items.size + 1 + if (state.parent != null) 1 else 0
            val atEnd = layout.totalItemsCount == expectedItems &&
                    layout.visibleItemsInfo.any { it.key == "footer:${feed.items.size}" }
            feed.nextOffset.takeIf {
                state.target == target && atEnd && !feed.loading && feed.error == null && !state.posting
            }
        }.distinctUntilChanged().collect { offset ->
            if (offset != null) viewModel.load(refresh = false)
        }
    }
    ActiveRouteLaunchedEffect(state.posting, state.message) {
        if (!state.posting && state.message == "发表成功") {
            keyboard?.hide()
            composerOpen = false
        }
    }
    CommentsHost(embedded = embedded, onBack = back, posting = state.posting || state.deleting) {
        // Resolve the host inside the dialog window. An activity-level toast is covered
        // by this full-window dialog, so report feedback must be displayed here.
        val toast = LocalToastHost.current
        ActiveRouteLaunchedEffect(state.message) {
            state.message?.takeIf { it.contains("举报") || it.contains("删除") }?.let {
                toast.showToast(it)
                viewModel.clearMessage()
            }
        }
        BackHandler(
            isTransient = true,
            enabled = state.deleting || (!state.posting && (!embedded || state.reportTarget != null || composerOpen || state.parent != null)),
            onBack = back
        )
        CommentsContent(
            target = target, title = title, state = state, currentTime = currentTime,
            listState = listState, fabVisible = fabVisible, composerOpen = composerOpen,
            onCompose = { reply ->
                if (reply == null) viewModel.startComment() else viewModel.startReply(reply)
                composerOpen = true
            },
            onCloseComposer = closeComposer,
            onDismiss = if (embedded) onDismiss else dismiss,
            onBackToComments = viewModel::backToComments,
            onRefresh = { viewModel.load(refresh = true, fromPullToRefresh = true) },
            onRetry = { viewModel.load(refresh = state.feed.items.isEmpty() || state.feed.refreshFailed) },
            onRetryPermission = viewModel::retryPermission,
            onLoadReplyPreview = viewModel::loadReplyPreview,
            onShowReplies = viewModel::showReplies,
            onDraftChange = viewModel::setDraft, onPost = viewModel::post,
            onReport = viewModel::openReport,
            canDelete = viewModel::canDelete,
            onDelete = viewModel::delete,
            modifier = modifier.then(navigationModifier(
                listState,
                composerOpen || state.reportTarget != null || state.posting || state.reporting || state.deleting || confirmDiscard,
                {
                    val feed = state.feed
                    val layout = listState.layoutInfo
                    val expectedItems = feed.items.size + 1 + if (state.parent != null) 1 else 0
                    // 加载前的调度间隙、加载中和新数据尚未布局时都不是正文的真实末尾。
                    // 失败后仍允许明确离开，避免错误游标把用户困在评论页。
                    state.target == target && !feed.loading && !feed.refreshing &&
                        (feed.nextOffset == null || feed.error != null) &&
                        layout.totalItemsCount == expectedItems &&
                        layout.visibleItemsInfo.any { it.key == "footer:${feed.items.size}" }
                }
            )),
            embedded = embedded,
            onLogin = if (onLogin != null) ({
                if (viewModel.hasDraft()) {
                    loginAfterDiscard = true
                    confirmDiscard = true
                } else {
                    onDismiss()
                    onLogin()
                }
            }) else null
        )
        if (state.reportTarget != null) CommentReportDialog(
            state = state, onDismiss = viewModel::closeReport,
            onRetry = { state.reportTarget?.let(viewModel::openReport) },
            onSubmit = viewModel::report
        )
        if (confirmDiscard) if (LocalRouteActive.current) AlertDialog(
            onDismissRequest = { confirmDiscard = false; loginAfterDiscard = false },
            title = { Text("放弃未发表的内容？", color = MaterialTheme.colorScheme.onSurface) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onDismiss()
                    if (loginAfterDiscard) onLogin?.invoke()
                }) {
                    Text("放弃并关闭", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmDiscard = false; loginAfterDiscard = false; composerOpen = true
                }) {
                    Text("继续编辑", color = MaterialTheme.colorScheme.primary)
                }
            }
        )
    }
}

@Composable
private fun CommentsHost(
    embedded: Boolean,
    onBack: () -> Unit,
    posting: Boolean,
    content: @Composable () -> Unit
) {
    if (embedded) content() else if (LocalRouteActive.current) AppDialog(
        onDismissRequest = onBack,
        properties = edgeToEdgeDialogProperties(
            dismissOnBackPress = !posting,
            dismissOnClickOutside = false
        ),
        content = { AppToastHost(content = content) }
    )
}

internal val EMBEDDED_COMMENT_MAX_WIDTH = 1040.dp

/** 纯界面组件：运行时与静态 Preview 共用，不创建 ViewModel 或发起网络请求。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CommentsContent(
    target: CommentTarget,
    title: String,
    state: CommentsUiState,
    currentTime: CommentMoment,
    listState: LazyStaggeredGridState,
    fabVisible: Boolean,
    composerOpen: Boolean,
    onCompose: (MangaComment?) -> Unit,
    onCloseComposer: () -> Unit,
    onDismiss: () -> Unit,
    onBackToComments: () -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onRetryPermission: () -> Unit,
    onLoadReplyPreview: (MangaComment) -> Unit,
    onShowReplies: (MangaComment) -> Unit,
    onDraftChange: (String) -> Unit,
    onPost: () -> Unit,
    modifier: Modifier = Modifier,
    onReport: (MangaComment) -> Unit = {},
    onLogin: (() -> Unit)? = null,
    embedded: Boolean = false,
    canDelete: (MangaComment) -> Boolean = { false },
    onDelete: (MangaComment) -> Unit = {}
) {
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .then(
                if (embedded) Modifier
                    .navigationBarsPadding()
                    .imePadding() else Modifier.systemBarsPadding()
            )
    ) {
        val landscape = maxWidth > maxHeight
        val wide = maxWidth >= 840.dp
        val fullChapterPanel = target.kind == CommentKind.CHAPTER && wide && landscape
        val columnCount = if (fullChapterPanel) 2 else 1
        val fabBottomInset = with(LocalDensity.current) {
            (if (wide) 32.dp else 16.dp).roundToPx()
        } + WindowInsets.navigationBars.getBottom(LocalDensity.current)
        val panelAlignment =
            if (embedded || fullChapterPanel) Alignment.BottomCenter else if (wide) Alignment.BottomEnd else Alignment.BottomCenter
        val panelModifier = if (embedded) {
            Modifier
                .widthIn(max = EMBEDDED_COMMENT_MAX_WIDTH)
                .fillMaxSize()
        } else if (fullChapterPanel) {
            Modifier
                .padding(16.dp)
                .widthIn(max = 1040.dp)
                .fillMaxSize()
        } else if (wide) {
            Modifier
                .padding(16.dp)
                .width(480.dp)
                .fillMaxHeight()
        } else {
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
        }
        // 全屏 Dialog 的窗口外没有可点击区域，在面板背后提供独立的关闭区域。
        if (!embedded) Box(
            Modifier
                .matchParentSize()
                .clickable(
                    enabled = !state.posting && !state.reporting && !state.deleting,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )
        Surface(
            modifier = Modifier
                .align(panelAlignment)
                .then(panelModifier),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column {
                if (!wide && !embedded) Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .size(32.dp, 4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.parent != null) IconButton(
                        onClick = onBackToComments,
                        enabled = !state.posting && !state.deleting
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回评论") }
                    Column(Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                if (state.parent != null) "评论回复" else if (target.kind != CommentKind.CHAPTER) "作品评论" else "章节评论",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.titleLarge
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    state.feed.total.toString(),
                                    Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                        Text(
                            if (state.feed.localOnly) "$title · 离线评论" else title,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (embedded) TextButton(onClick = onDismiss, enabled = !state.posting && !state.deleting) {
                        Text("阅读菜单", color = MaterialTheme.colorScheme.primary)
                    } else IconButton(onClick = onDismiss, enabled = !state.posting && !state.deleting) {
                        Icon(Icons.Default.Close, "关闭")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (state.target != target) {
                        LoadingIndicator(Modifier.align(Alignment.Center))
                    } else {
                        ExpressivePullToRefreshBox(
                            isRefreshing = state.feed.refreshing,
                            onRefresh = {
                                if (!state.posting && !state.reporting && !state.feed.loading && !composerOpen) onRefresh()
                            },
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            LazyVerticalStaggeredGrid(
                                columns = StaggeredGridCells.Fixed(columnCount),
                                state = listState, modifier = Modifier.fillMaxSize().mouseDragScroll(listState, Orientation.Vertical),
                                contentPadding = PaddingValues(bottom = if (embedded) 16.dp else 96.dp)
                            ) {
                                state.parent?.let { parent ->
                                    item(key = "parent", span = StaggeredGridItemSpan.FullLine) {
                                        Column {
                                            CommentCard(
                                                comment = parent,
                                                currentTime = currentTime,
                                                onReport = onReport,
                                                onlineActions = !state.feed.localOnly,
                                                canDelete = canDelete,
                                                onDelete = onDelete,
                                                onReply = if (state.postingAllowed) ({
                                                    onCompose(parent)
                                                }) else null,
                                                enabled = !state.posting && !state.deleting
                                            )
                                            CommentDivider()
                                            Text(
                                                if (state.feed.totalExact) "共 ${state.feed.total} 条回复" else "已加载 ${state.feed.items.size} 条回复",
                                                Modifier.padding(
                                                    start = 68.dp,
                                                    top = 16.dp,
                                                    bottom = 8.dp
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        }
                                    }
                                }
                                // 每条评论独立测量高度，两栏共享一个滚动容器。
                                items(state.feed.items, key = { "comment:${it.id}" }) { comment ->
                                    Column(Modifier.fillMaxWidth()) {
                                        val preview = state.replyPreviews[comment.id]
                                        if (state.parent == null && comment.replyCount > 0 && target.kind != CommentKind.CHAPTER) {
                                            ActiveRouteLaunchedEffect(
                                                comment.id,
                                                state.previewGeneration
                                            ) {
                                                onLoadReplyPreview(comment)
                                            }
                                        }
                                        CommentCard(
                                            comment = comment,
                                            currentTime = currentTime,
                                            previews = preview?.comments.orEmpty(),
                                            previewTotal = preview?.total,
                                            threadUsername = state.parent?.username,
                                            onReport = onReport,
                                            onlineActions = !state.feed.localOnly,
                                            canDelete = canDelete,
                                            onDelete = onDelete,
                                            onClick = if (state.parent == null && target.kind != CommentKind.CHAPTER &&
                                                (preview?.total ?: comment.replyCount) > 0
                                            ) ({
                                                onShowReplies(comment)
                                            }) else null,
                                            onReply = if (target.kind != CommentKind.CHAPTER && state.postingAllowed) ({
                                                onCompose(comment)
                                            }) else null,
                                            onShowReplies = if (state.parent == null && target.kind != CommentKind.CHAPTER && preview?.comments?.isNotEmpty() == true) ({
                                                onShowReplies(comment)
                                            }) else null,
                                            enabled = !state.posting && !state.deleting
                                        )
                                        CommentDivider()
                                    }
                                }
                                // 固定页脚不能成为首屏或分页加载的滚动锚点。
                                item(key = "footer:${state.feed.items.size}", span = StaggeredGridItemSpan.FullLine) {
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        when {
                                            state.feed.refreshing -> Unit
                                            state.feed.loading -> LoadingIndicator()

                                            state.feed.localOnly -> {
                                                Text(
                                                    when {
                                                        state.feed.error != null -> state.feed.error
                                                        state.feed.downloadClosed -> "下载时该章节已关闭评论"
                                                        !state.feed.downloaded -> "该章节尚未保存离线评论"
                                                        !state.feed.downloadComplete -> "离线评论未完整保存，当前可查看 ${state.feed.items.size} 条"
                                                        state.feed.items.isEmpty() -> "下载时还没有评论"
                                                        else -> "已显示全部已保存评论"
                                                    },
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                                TextButton(onClick = onRefresh, enabled = !state.feed.loading) {
                                                    Text("联网查看最新评论", color = MaterialTheme.colorScheme.primary)
                                                }
                                            }

                                            state.feed.error != null -> {
                                                Text(
                                                    state.feed.error,
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                                TextButton(
                                                    onClick = onRetry,
                                                    enabled = !state.posting
                                                ) {
                                                    Text(
                                                        "重试",
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }

                                            state.feed.items.isEmpty() -> EmptyContent(
                                                icon = Icons.Outlined.ChatBubbleOutline,
                                                title = if (state.parent == null) "还没有评论" else "暂无可见回复"
                                            )

                                        }
                                        state.message?.let {
                                            Text(
                                                it,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !embedded && fabVisible && !composerOpen && !state.posting && state.postingAllowed && state.target == target,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp),
                        enter = slideInVertically(
                            initialOffsetY = { it + fabBottomInset },
                            animationSpec = tween(250, easing = LinearOutSlowInEasing)
                        ),
                        exit = slideOutVertically(
                            targetOffsetY = { it + fabBottomInset },
                            animationSpec = tween(200, easing = FastOutLinearInEasing)
                        )
                    ) {
                        FloatingActionButton(
                            onClick = { onCompose(null) },
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Reply,
                                if (state.parent == null) "写评论" else "回复评论"
                            )
                        }
                    }
                }
                if ((embedded || (!state.postingAllowed && !composerOpen)) && state.target == target) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    CommentComposer(
                        state = state,
                        onDraftChange = onDraftChange,
                        onPost = onPost,
                        onClose = onCloseComposer,
                        onLogin = onLogin,
                        onRetryPermission = onRetryPermission,
                        compact = true
                    )
                }
            }
        }
        if (composerOpen && !embedded) {
            // 关闭输入面板仅收起键盘；草稿和回复对象保留在 ViewModel 中。
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f))
                    .clickable(enabled = !state.posting, onClick = onCloseComposer)
            )
            val composerModifier = if (wide) Modifier
                .padding(horizontal = 16.dp)
                .width(480.dp) else Modifier.fillMaxWidth()
            Surface(
                modifier = Modifier
                    .align(panelAlignment)
                    .imePadding()
                    .then(composerModifier)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {},
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                CommentComposer(
                    state = state,
                    onDraftChange = onDraftChange,
                    onPost = onPost,
                    onClose = onCloseComposer,
                    onLogin = onLogin,
                    onRetryPermission = onRetryPermission
                )
            }
        }
    }
}

@Composable
private fun CommentDivider() {
    HorizontalDivider(
        Modifier.padding(start = 68.dp, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

@Composable
internal fun CommentCard(
    comment: MangaComment,
    currentTime: CommentMoment,
    previews: List<MangaComment> = emptyList(),
    previewTotal: Int? = null,
    threadUsername: String? = null,
    onReply: (() -> Unit)? = null,
    onShowReplies: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onReport: (MangaComment) -> Unit = {},
    enabled: Boolean = true,
    onlineActions: Boolean = true,
    canDelete: (MangaComment) -> Boolean = { false },
    onDelete: (MangaComment) -> Unit = {}
) {
    val clipboard = rememberTextClipboard()
    val toast = LocalToastHost.current
    val scope = rememberCoroutineScope()
    var menuComment by remember(comment.id) { mutableStateOf(comment) }
    var menuOpen by remember(comment.id) { mutableStateOf(false) }
    val longPress: (MangaComment) -> Unit = { menuComment = it; menuOpen = true }
    fun copy(target: MangaComment) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            clipboard.copyText(AnnotatedString(target.content))
                .onFailure { toast.showToast("复制失败，请检查剪贴板权限") }
        }
    }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    enabled = enabled, onClick = { onClick?.invoke() },
                    onLongClickLabel = "评论操作",
                    onLongClick = { longPress(comment) }
                )
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (comment.avatar.isNullOrBlank() || !onlineActions) {
                Icon(
                    Icons.Default.AccountCircle,
                    null,
                    Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                PreviewAwareAsyncImage(
                    model = comment.avatar, contentDescription = null,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape), contentScale = ContentScale.Crop
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    comment.username.ifBlank { "匿名用户" },
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    CommentTime.format(comment.createdAt, currentTime),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    commentText(comment, showUsername = false, threadUsername = threadUsername),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge
                )
                if (onReply != null) Row(
                    Modifier
                        .heightIn(min = 20.dp)
                        .combinedClickable(
                            enabled = enabled, role = Role.Button,
                            onClick = onReply, onLongClick = { longPress(comment) }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Reply,
                        null,
                        Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "回复",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (onShowReplies != null) ReplyPreviewContainer(
                    previews = previews, total = previewTotal, threadUsername = comment.username,
                    enabled = enabled, onClick = onShowReplies,
                    onLongPress = longPress, onContainerLongPress = { longPress(comment) }
                )
            }
        }
        if (LocalRouteActive.current) {
            if (onlineActions) Box(Modifier.matchParentSize().padding(horizontal = 16.dp)) {
                AppCommandMenu(menuOpen, onDismissRequest = { menuOpen = false }) {
                    val target = menuComment
                    buildList {
                        add(MenuCommandGroup(listOf(
                            MenuCommand("复制", Icons.Outlined.ContentCopy) { copy(target) },
                            MenuCommand("举报", Icons.Outlined.Flag) { onReport(target) }
                        )))
                        if (canDelete(target)) add(MenuCommandGroup(listOf(
                            MenuCommand("删除", Icons.Outlined.DeleteOutline, destructive = true) { onDelete(target) }
                        )))
                    }
                }
            } else AppDropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }) {
                if (canDelete(menuComment)) DropdownMenuItem(
                    text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                    onClick = { menuOpen = false; onDelete(menuComment) })
                DropdownMenuItem(text = { Text("复制", color = MaterialTheme.colorScheme.onSurface) },
                    onClick = { menuOpen = false; copy(menuComment) })
            }
        }
    }
}

/** 在首帧按实际可用宽度测量截断，静态 Preview 不依赖排版回调后的重组。 */
@Composable
private fun ReplyPreviewContainer(
    previews: List<MangaComment>,
    total: Int?,
    threadUsername: String,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongPress: (MangaComment) -> Unit,
    onContainerLongPress: () -> Unit
) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyMedium
    val texts = previews.take(2)
        .map { commentText(it, showUsername = true, threadUsername = threadUsername) }
    Surface(
        modifier = Modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            val textConstraints = Constraints(maxWidth = constraints.maxWidth)
            val truncated = texts.any { text ->
                measurer.measure(
                    text = text, style = style, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, constraints = textConstraints
                ).hasVisualOverflow
            }
            val showCount = total == null || total > texts.size || truncated
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                texts.forEachIndexed { index, text ->
                    Text(
                        text, modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                enabled = enabled, onClick = onClick,
                                onLongClick = { onLongPress(previews[index]) },
                                onLongClickLabel = "复制或举报"
                            ), color = MaterialTheme.colorScheme.onSurface,
                        style = style, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
                if (showCount) Row(
                    Modifier
                        .heightIn(min = 24.dp)
                        .combinedClickable(
                            enabled = enabled, onClick = onClick, onLongClick = onContainerLongPress
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        total?.let { "查看 $it 条回复" } ?: "查看回复",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge
                    )
                    Icon(
                        Icons.Default.ChevronRight, null, Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

/** 回复预览使用连续富文本，不引入头像、时间、表格列或内部分隔线。 */
@Composable
private fun commentText(
    comment: MangaComment,
    showUsername: Boolean,
    threadUsername: String? = null
) = buildAnnotatedString {
    val nameStyle =
        SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
    if (showUsername) withStyle(nameStyle) { append(comment.username.ifBlank { "匿名用户" }) }
    val parentUsername = comment.parentUsername?.takeIf { it.isNotBlank() && it != threadUsername }
    parentUsername?.let { parent ->
        append(if (showUsername) " 回复 " else "回复 ")
        withStyle(nameStyle) { append("@$parent") }
    }
    if (showUsername || parentUsername != null) append("：")
    append(comment.content)
}

@Composable
private fun CommentComposer(
    state: CommentsUiState,
    onDraftChange: (String) -> Unit,
    onPost: () -> Unit,
    onClose: () -> Unit,
    onLogin: (() -> Unit)?,
    onRetryPermission: () -> Unit,
    compact: Boolean = false
) {
    val reply = state.replyTo ?: state.parent
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val inspectionMode = LocalInspectionMode.current
    ActiveRouteLaunchedEffect(state.loggedIn, state.postingAllowed, state.feed.localOnly, inspectionMode) {
        if (!compact && !inspectionMode && !state.feed.localOnly && state.loggedIn && state.postingAllowed) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScrollWithMouse(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!compact) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (reply == null) "写评论" else "回复 ${reply.username.ifBlank { "匿名用户" }}",
                Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
//            IconButton(onClick = onClose, enabled = !state.posting) {
//                Icon(
//                    Icons.Default.Close,
//                    "收起输入框，保留草稿"
//                )
//            }
        }
        val length = CommentText.length(state.draft)
        val canEdit = !state.feed.localOnly && state.loggedIn && state.postingAllowed && !state.checkingPermission && state.permissionError == null
        val canPost = canEdit && !state.posting && CommentText.isValid(state.draft)
        val placeholderText = when {
            state.feed.localOnly -> "正在查看离线评论，联网刷新后可发表评论"
            state.checkingPermission -> "正在确认评论权限…"
            state.permissionError != null -> state.permissionError
            !state.postingAllowed -> if (state.target?.kind == CommentKind.NOVEL)
                "该小说暂不允许发表评论" else "这部漫画已关闭评论发表"
            !state.loggedIn -> if (onLogin == null) "请先在“我的”登录后再发表评论" else "登录后可以发表评论"
            else -> "说说你的看法…（${CommentText.MIN_LENGTH}–${CommentText.MAX_LENGTH} 字）"
        }
        TextField(
            value = state.draft, onValueChange = onDraftChange,
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            enabled = canEdit && !state.posting,
            minLines = if (compact) 1 else 3,
            maxLines = if (compact) 3 else 4,
            shape = MaterialTheme.shapes.medium,
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent
            ),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            placeholder = {
                Text(
                    placeholderText,
                    color = if (state.permissionError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            supportingText = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        "$length / ${CommentText.MAX_LENGTH}",
                        color = if (length > CommentText.MAX_LENGTH) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            trailingIcon = {
                IconButton(
                    onClick = onPost,
                    enabled = canPost,
                    modifier = Modifier.semantics {
                        contentDescription = if (state.posting) "正在发表" else "发表评论"
                    }
                ) {
                    if (state.posting || state.checkingPermission) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            tint = if (canPost) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        )
                    }
                }
            },
            isError = state.permissionError != null || length > CommentText.MAX_LENGTH,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default)
        )
        if (!state.feed.localOnly && ((state.permissionError != null && !state.checkingPermission) || (!state.loggedIn && onLogin != null))) Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.permissionError != null && !state.checkingPermission) TextButton(onClick = onRetryPermission) {
                Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("重试", color = MaterialTheme.colorScheme.primary)
            }
            if (!state.loggedIn && onLogin != null) TextButton(onClick = onLogin) {
                Text("去登录", color = MaterialTheme.colorScheme.primary)
            }
        }
        state.message?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
