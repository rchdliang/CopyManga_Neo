package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.NovelBook
import com.rchdliang.copymanga_neo.domain.model.NovelTag
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import com.rchdliang.copymanga_neo.domain.repository.NovelRepository
import com.rchdliang.copymanga_neo.domain.repository.ReadingSessionRepository
import com.rchdliang.copymanga_neo.multiplatform.ui.components.userFacingError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class NovelDiscoveryState(
    val mode: RequestMode = RequestMode.WEB,
    val busy: Boolean = false,
    val error: String? = null,
    val books: List<NovelBook> = emptyList(),
    val total: Int? = null,
    val tags: List<NovelTag> = emptyList(),
    val tagsLoading: Boolean = false,
    val tagsError: String? = null,
    val hasMore: Boolean = false,
    val loadingMore: Boolean = false,
    val loadMoreError: String? = null,
    val browseRevision: Int = 0,
    val query: String = "",
    val searchType: String = "",
    val ordering: String = NovelDefaultOrder,
    val theme: String = "",
    val promotedTheme: NovelTag? = null,
    val author: String = "",
)

internal class NovelDiscoveryViewModel(
    entry: NovelEntry.Discovery,
    private val repository: NovelRepository,
    private val auth: ReadingSessionRepository,
    private val saved: SavedStateHandle
) : ViewModel() {
    private val mutable = MutableStateFlow(NovelDiscoveryState(
        busy = true,
        query = saved["query"] ?: entry.authorName,
        searchType = saved["searchType"] ?: if (entry.authorName.isEmpty()) "" else "author",
        ordering = saved["ordering"] ?: entry.ordering,
        theme = saved["theme"] ?: entry.tag?.path.orEmpty(),
        author = saved["author"] ?: "",
        promotedTheme = entry.tag
    ))
    val state = mutable.asStateFlow()
    private var sessionOwner: String? = null
    private var sessionJob: Job? = null
    private var job: Job? = null
    private var tagsJob: Job? = null
    private var offset = 0
    private val errors = CoroutineExceptionHandler { _, error ->
        mutable.update { it.copy(busy = false, error = userFacingError(error, "小说列表加载失败")) }
    }

    fun start() {
        if (sessionJob?.isActive == true) return
        sessionJob = viewModelScope.launch(errors) {
            auth.observeNovelSession { session ->
                job?.cancel()
                tagsJob?.cancel()
                sessionOwner = session?.owner
                val mode = session?.mode ?: mutable.value.mode
                mutable.update {
                    it.copy(mode = mode, books = emptyList(), total = null, hasMore = false,
                        tags = (repository.cachedTags(mode) + listOfNotNull(it.promotedTheme)).distinctBy { tag -> tag.path },
                        tagsLoading = false, tagsError = null, loadingMore = false, loadMoreError = null,
                        busy = sessionOwner != null, error = if (sessionOwner == null) "阅读会话尚未就绪" else null)
                }
                if (sessionOwner != null) refresh()
            }
        }
    }

    private fun current(owner: String, mode: RequestMode) =
        auth.getReadingSessionSync()?.let { it.owner == owner && it.mode == mode } == true

    fun retry() {
        if (sessionJob?.isActive == true && sessionOwner != null) refresh() else {
            sessionJob?.cancel()
            start()
        }
    }

    fun filter(
        query: String, type: String, order: String, theme: String,
        author: String = ""
    ) {
        saved["query"] = query
        saved["searchType"] = type
        saved["ordering"] = order
        saved["theme"] = theme
        saved["author"] = author
        val previous = mutable.value
        val changed = previous.query != query || previous.searchType != type ||
                previous.ordering != order || previous.theme != theme || previous.author != author
        mutable.update {
            it.copy(
                query = query,
                searchType = type,
                ordering = order,
                theme = theme,
                author = author,
                books = if (changed) emptyList() else it.books,
                total = if (changed) null else it.total
            )
        }
        refresh()
    }


    fun sortDiscovery(order: String) {
        val selected = mutable.value
        filter("", "", order, selected.theme, selected.author)
    }

    fun refresh() {
        offset = 0
        mutable.update { it.copy(browseRevision = it.browseRevision + 1) }
        loadPage(false)
    }

    fun loadMore() {
        val state = mutable.value
        if (state.hasMore && !state.busy &&
            !state.loadingMore && state.loadMoreError == null
        ) loadPage(true)
    }

    fun retryPage() {
        if (mutable.value.loadMoreError != null) {
            mutable.update { it.copy(loadMoreError = null) }
            loadMore()
        } else refresh()
    }

    /** 目录刷新独立于作品分页，打开全部题材或选择条件不会取消数量请求。 */
    fun refreshTags() {
        val owner = sessionOwner ?: return
        val mode = mutable.value.mode
        if (tagsJob?.isActive == true) return
        mutable.update { it.copy(tagsLoading = true, tagsError = null) }
        tagsJob = viewModelScope.launch(errors) {
            val result = repository.tags(mode, owner)
            ensureActive()
            if (!current(owner, mode)) return@launch
            result.fold(
                onSuccess = { tags ->
                    mutable.update {
                        it.copy(
                            tags = (tags + listOfNotNull(it.promotedTheme)).distinctBy { tag -> tag.path },
                            tagsLoading = false, tagsError = null
                        )
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    mutable.update {
                        it.copy(
                            tagsLoading = false,
                            tagsError = userFacingError(error, "题材数量更新失败")
                        )
                    }
                }
            )
        }
    }

    private fun loadPage(append: Boolean) {
        val selected = mutable.value
        val owner = sessionOwner ?: return
        val requestedOffset = if (append) offset else 0
        job?.cancel()
        mutable.update {
            it.copy(
                busy = !append, loadingMore = append, loadMoreError = null,
                error = null,
                hasMore = append && it.hasMore
            )
        }
        if (!append && selected.query.isBlank() && selected.author.isBlank()) refreshTags()
        job = viewModelScope.launch(errors) {
            val result = if (selected.query.isBlank()) repository.discover(
                selected.mode,
                owner,
                requestedOffset,
                selected.ordering,
                selected.theme,
                selected.author
            ) else repository.search(
                selected.mode, owner, requestedOffset, selected.query, selected.searchType
            )
            ensureActive()
            if (!current(owner, selected.mode)) return@launch
            result.fold(
                onSuccess = { page ->
                    offset = page.nextOffset
                    mutable.update {
                        it.copy(
                            busy = false, loadingMore = false,
                            books = (if (append) it.books + page.books else page.books).distinctBy { book -> book.path },
                            total = page.total,
                            hasMore = page.hasMore && page.nextOffset > requestedOffset
                        )
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    mutable.update {
                        it.copy(
                            busy = false, loadingMore = false,
                            error = if (append) null else userFacingError(error, "小说列表加载失败"),
                            loadMoreError = if (append) userFacingError(error, "后续作品加载失败") else null
                        )
                    }
                }
            )
        }
    }
}
