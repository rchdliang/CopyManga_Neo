package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.CommentKind
import com.rchdliang.copymanga_neo.domain.model.CommentPage
import com.rchdliang.copymanga_neo.domain.model.CommentTarget
import com.rchdliang.copymanga_neo.domain.repository.CommentClosedException
import com.rchdliang.copymanga_neo.domain.repository.CommentRepository
import com.rchdliang.copymanga_neo.domain.repository.RiskControlException
import com.rchdliang.copymanga_neo.multiplatform.ui.comments.CommentFeed
import com.rchdliang.copymanga_neo.multiplatform.ui.comments.CommentsPanel
import com.rchdliang.copymanga_neo.multiplatform.ui.comments.CommentsViewModel
import com.rchdliang.copymanga_neo.multiplatform.ui.comments.EMBEDDED_COMMENT_MAX_WIDTH
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalUiPlatform
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ReaderChapterCommentsUiState(
    val page: CommentPage? = null, val loading: Boolean = false,
    val closed: Boolean = false, val localOnly: Boolean = false, val error: String? = null, val rateLimited: Boolean = false
)

/** 底栏与章末评论共用状态，首次显示任一入口时加载；禁评响应移除章末评论页。 */
class ReaderChapterCommentsViewModel(private val repository: CommentRepository) :
    ViewModel() {
    private val state = MutableStateFlow(ReaderChapterCommentsUiState())
    val uiState = state.asStateFlow()
    private var chapter: String? = null
    private var job: Job? = null
    private val handler = CoroutineExceptionHandler { _, _ ->
        state.value = state.value.copy(loading = false, error = "评论加载失败")
    }

    /** 完整评论区刷新、分页或发表后同步底栏总数，避免保留旧角标。 */
    fun updateFeed(uuid: String, feed: CommentFeed) {
        job?.cancel()
        chapter = uuid
        state.value = ReaderChapterCommentsUiState(
            page = CommentPage(feed.items, feed.total, feed.nextOffset), localOnly = feed.localOnly
        )
    }

    fun load(uuid: String, more: Boolean = false, refresh: Boolean = false) {
        if (chapter != uuid) {
            job?.cancel()
            job = null
            chapter = uuid
            state.value = ReaderChapterCommentsUiState()
        }
        // 展开工具栏、重组及返回评论页都不是重试；失败仅由明确刷新操作恢复。
        if (job?.isActive == true || state.value.closed || state.value.localOnly || (!refresh && state.value.error != null) ||
            (!more && !refresh && state.value.page != null)
        ) return
        val old = state.value.page
        val offset = if (more) old?.nextOffset ?: return else 0
        state.value = state.value.copy(loading = true, error = null)
        job = viewModelScope.launch(handler) {
            if (!more && old == null) {
                val cached = repository.getDownloadedChapterComments(uuid).getOrNull()
                val downloaded = cached != null || repository.hasDownloadedChapter(uuid).getOrNull() == true
                ensureActive()
                if (downloaded) {
                    state.value = ReaderChapterCommentsUiState(
                        page = CommentPage(cached?.comments.orEmpty(), cached?.total ?: 0, null),
                        localOnly = true
                    )
                    return@launch
                }
            }
            repository.getComments(CommentTarget(CommentKind.CHAPTER, uuid), offset).fold(
                onSuccess = { page ->
                    ensureActive()
                    state.value = ReaderChapterCommentsUiState(
                        page = if (more && old != null)
                            page.copy(comments = (old.comments + page.comments).distinctBy { it.id }) else page
                    )
                },
                onFailure = { error ->
                    ensureActive()
                    state.value = state.value.copy(
                        loading = false, closed = error is CommentClosedException,
                        rateLimited = error is RiskControlException,
                        error = when (error) {
                            is CommentClosedException -> null
                            is RiskControlException -> "请求过于频繁（210），已暂停自动加载，请稍后重试"
                            else -> "评论暂时不可用，点击重试"
                        }
                    )
                }
            )
        }
    }
}


/** 章末直接提供完整评论内容及输入框，不再经过另一个评论入口。 */
@Composable
fun ReaderChapterComments(
    page: ReaderPageEntry,
    comicPathWord: String,
    onClosed: () -> Unit,
    onShowControls: () -> Unit,
    modifier: Modifier = Modifier,
    refreshVersion: Int = 0,
    viewModel: ReaderChapterCommentsViewModel,
    commentsViewModel: CommentsViewModel,
    paged: Boolean = false,
    rtl: Boolean = false,
    onForward: () -> Unit = {},
    onBackward: () -> Unit = {}
) {
    LaunchedEffect(refreshVersion) {
        if (refreshVersion > 0 && commentsViewModel.uiState.value.target?.id == page.chapterUuid &&
            !viewModel.uiState.value.localOnly) {
            commentsViewModel.load(refresh = true)
        }
    }
    BoxWithConstraints(modifier) {
        val phonePortrait = LocalUiPlatform.current?.isPhone() == true && maxHeight > maxWidth
        val sidePadding = if (phonePortrait) 0.dp else READER_COMMENT_EDGE_WIDTH
        val edgeWidth = maxOf(sidePadding, (maxWidth - EMBEDDED_COMMENT_MAX_WIDTH) / 2)
        CommentsPanel(
            target = CommentTarget(CommentKind.CHAPTER, page.chapterUuid),
            title = page.chapterName,
            comicPathWord = comicPathWord,
            onDismiss = onShowControls,
            viewModel = commentsViewModel,
            embedded = true,
            modifier = Modifier,
            onFeedChanged = { viewModel.updateFeed(page.chapterUuid, it) },
            onClosed = onClosed,
            navigationModifier = { list, blocked, canLeaveEnd ->
                if (paged) Modifier
                    .readerCommentMouseNavigation(list, rtl, blocked, onForward, onBackward, edgeWidth, canLeaveEnd)
                    .padding(horizontal = sidePadding)
                else Modifier
            }
        )
    }
}
