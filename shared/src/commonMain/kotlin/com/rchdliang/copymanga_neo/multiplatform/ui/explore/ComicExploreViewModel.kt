package com.rchdliang.copymanga_neo.multiplatform.ui.explore

import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiLog
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.ComicFilterOptions
import com.rchdliang.copymanga_neo.domain.model.ComicSummary
import com.rchdliang.copymanga_neo.domain.model.ComicTopic
import com.rchdliang.copymanga_neo.domain.repository.ComicDiscoveryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ExploreSection(val route: String, val title: String) {
    RECOMMENDED("recommended", "漫画推荐"),
    RANKS("ranks", "排行榜"),
    NEWEST("newest", "最新上架"),
    FINISHED("finished", "完结漫画"),
    TOPICS("topics", "漫画专题"),
    FILTER("filter", "发现");

    companion object {
        fun fromRoute(route: String?): ExploreSection =
            entries.firstOrNull { it.route == route } ?: RANKS
    }
}

internal val RankPeriodOptions: List<Pair<String, String>> = listOf(
    "day" to "日榜",
    "week" to "周榜",
    "month" to "月榜",
    "total" to "总榜"
)

data class RankPeriodPageState(
    val comics: List<ComicSummary> = emptyList(),
    val nextOffset: Int? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val initialized: Boolean = false
)

data class ComicExploreUiState(
    val section: ExploreSection = ExploreSection.RANKS,
    val topic: ComicTopic? = null,
    val comics: List<ComicSummary> = emptyList(),
    val topics: List<ComicTopic> = emptyList(),
    val filters: ComicFilterOptions? = null,
    val rankPeriod: String = "day",
    val rankAudience: String = "male",
    val rankPages: Map<String, RankPeriodPageState> = emptyMap(),
    val theme: String? = null,
    val top: String? = null,
    val ordering: String = "-datetime_updated",
    val nextOffset: Int? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val filterError: String? = null
) {
    fun rankPage(period: String): RankPeriodPageState {
        rankPages[period]?.let { return it }
        return if (
            period == rankPeriod &&
            (comics.isNotEmpty() || isLoading || isRefreshing || isLoadingMore || error != null)
        ) {
            RankPeriodPageState(
                comics = comics,
                nextOffset = nextOffset,
                isLoading = isLoading,
                isRefreshing = isRefreshing,
                isLoadingMore = isLoadingMore,
                error = error,
                initialized = true
            )
        } else {
            RankPeriodPageState()
        }
    }
}

/** 漫画发现页面的分页、筛选及专题状态。 */
class ComicExploreViewModel(
    private val repository: ComicDiscoveryRepository,
    private val savedStateHandle: SavedStateHandle,
    autoStart: Boolean = true
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        ComicExploreUiState(
            section = ExploreSection.fromRoute(savedStateHandle["section"]),
            topic = savedStateHandle.get<String>("topic")?.takeIf(String::isNotBlank)?.let { path ->
                ComicTopic(path, savedStateHandle.get<String>("topicTitle").orEmpty(),
                    savedStateHandle["topicCover"], savedStateHandle["topicBrief"])
            },
            filters = repository.cachedFilterOptions(),
            theme = savedStateHandle.get<String>("theme")?.takeIf { it.isNotBlank() },
            top = savedStateHandle.get<String>("top")?.takeIf { it.isNotBlank() },
            ordering = savedStateHandle.get<String>("ordering") ?: "-datetime_updated",
            rankAudience = savedStateHandle.get<String>("audience")
                ?.takeIf { it in setOf("male", "female") } ?: "male",
            rankPeriod = savedStateHandle.get<String>("period")
                ?.takeIf { it in setOf("day", "week", "month", "total") } ?: "day"
        )
    )
    val uiState: StateFlow<ComicExploreUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null
    private val rankLoadJobs = mutableMapOf<String, Job>()
    private var topicJob: Job? = null
    private var filterJob: Job? = null
    private var filterOptionsLoaded = false
    private val exceptionHandler = CoroutineExceptionHandler { _, error ->
        UiLog.e("ComicExplore", "加载漫画发现页失败", error)
        _uiState.update {
            it.copy(
                isLoading = false,
                isRefreshing = false,
                isLoadingMore = false,
                error = error.message ?: "加载失败"
            )
        }
    }

    private fun cancelRankJobs() {
        rankLoadJobs.values.forEach { it.cancel() }
        rankLoadJobs.clear()
    }

    private fun ComicExploreUiState.syncActiveRankMirror(): ComicExploreUiState {
        if (section != ExploreSection.RANKS || topic != null) return this
        val active = rankPages[rankPeriod] ?: RankPeriodPageState()
        return copy(
            comics = active.comics,
            nextOffset = active.nextOffset,
            isLoading = active.isLoading,
            isRefreshing = active.isRefreshing,
            isLoadingMore = active.isLoadingMore,
            error = active.error
        )
    }

    private fun rankExceptionHandler(period: String, audience: String, append: Boolean) =
        CoroutineExceptionHandler { _, error ->
            UiLog.e("ComicExplore", "加载排行榜周期($period/$audience)失败", error)
            _uiState.update { state ->
                if (state.section != ExploreSection.RANKS || state.topic != null || state.rankAudience != audience) {
                    return@update state
                }
                val current = state.rankPages[period] ?: RankPeriodPageState()
                val updatedPage = current.copy(
                    isLoading = false,
                    isRefreshing = false,
                    isLoadingMore = false,
                    error = error.message ?: if (append) "加载更多失败" else "加载失败",
                    initialized = true
                )
                state.copy(rankPages = state.rankPages + (period to updatedPage))
                    .syncActiveRankMirror()
            }
        }

    private var started = false
    init { if (autoStart) start() }

    fun start() {
        if (started) return
        started = true
        refresh()
    }

    fun selectSection(section: ExploreSection) {
        if (_uiState.value.section == section && _uiState.value.topic == null) return
        savedStateHandle["section"] = section.route
        savedStateHandle["topic"] = ""
        _uiState.update { it.copy(section = section, topic = null) }
        refresh()
    }

    fun selectRankPeriod(period: String) {
        if (_uiState.value.rankPeriod == period || period !in setOf(
                "day",
                "week",
                "month",
                "total"
            )
        ) return
        savedStateHandle["period"] = period
        _uiState.update { it.copy(rankPeriod = period).syncActiveRankMirror() }
        val current = _uiState.value
        if (current.section == ExploreSection.RANKS && current.topic == null) {
            val page = current.rankPages[period]
            if (page == null || (!page.initialized && !page.isLoading) || (page.error != null && page.comics.isEmpty())) {
                refreshRankPeriod(period, keepContent = false)
            }
        } else {
            refresh()
        }
    }

    fun selectRankAudience(audience: String) {
        if (_uiState.value.rankAudience == audience || audience !in setOf("male", "female")) return
        cancelRankJobs()
        savedStateHandle["audience"] = audience
        _uiState.update {
            it.copy(
                rankAudience = audience,
                rankPages = emptyMap()
            ).syncActiveRankMirror()
        }
        refresh()
    }

    fun selectTheme(theme: String?) {
        if (_uiState.value.filters?.themes?.firstOrNull { it.pathWord == theme }?.enabled == false) return
        if (_uiState.value.theme == theme) return
        savedStateHandle["theme"] = theme.orEmpty()
        _uiState.update { it.copy(theme = theme) }
        refresh()
    }

    fun selectTop(top: String?) {
        if (_uiState.value.top == top) return
        savedStateHandle["top"] = top.orEmpty()
        _uiState.update { it.copy(top = top) }
        refresh()
    }

    fun selectOrdering(ordering: String) {
        if (_uiState.value.ordering == ordering) return
        savedStateHandle["ordering"] = ordering
        _uiState.update { it.copy(ordering = ordering) }
        refresh()
    }

    fun refresh() {
        refreshContent(keepContent = false)
    }

    /** 下拉刷新保留当前内容，完成后再替换首屏数据。 */
    fun pullToRefresh() {
        val state = _uiState.value
        val activeLoading = if (state.section == ExploreSection.RANKS && state.topic == null) {
            state.rankPage(state.rankPeriod).isLoading
        } else {
            state.isLoading
        }
        if (activeLoading) return
        refreshContent(keepContent = true)
    }

    private fun refreshContent(keepContent: Boolean) {
        if (_uiState.value.section == ExploreSection.RANKS && _uiState.value.topic == null) {
            topicJob?.cancel()
            loadJob?.cancel()
            refreshRankPeriod(_uiState.value.rankPeriod, keepContent = keepContent)
            return
        }
        cancelRankJobs()
        if (_uiState.value.section == ExploreSection.FILTER &&
            _uiState.value.topic == null && (!filterOptionsLoaded || keepContent)
        ) refreshFilterOptions()
        topicJob?.cancel()
        _uiState.value.topic?.let { topic ->
            topicJob = viewModelScope.launch {
                try {
                    val updated = repository.getTopic(topic.pathWord).getOrThrow()
                    currentCoroutineContext().ensureActive()
                    if (updated.pathWord == topic.pathWord) _uiState.update { it.copy(topic = updated) }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    UiLog.w("ComicExplore", "专题简介暂不可用", error)
                }
            }
        }
        loadJob?.cancel()
        _uiState.update {
            it.copy(
                comics = if (keepContent) it.comics else emptyList(),
                topics = if (keepContent) it.topics else emptyList(),
                nextOffset = null,
                isLoading = true, isRefreshing = keepContent,
                isLoadingMore = false, error = null
            )
        }
        loadJob = viewModelScope.launch(exceptionHandler) {
            loadPage(0, append = false)
        }
    }

    private fun refreshRankPeriod(period: String, keepContent: Boolean) {
        rankLoadJobs.remove(period)?.cancel()
        val audience = _uiState.value.rankAudience
        _uiState.update { state ->
            val previous = state.rankPages[period] ?: RankPeriodPageState()
            val updatedPage = previous.copy(
                comics = if (keepContent) previous.comics else emptyList(),
                nextOffset = null,
                isLoading = true,
                isRefreshing = keepContent,
                isLoadingMore = false,
                error = null
            )
            state.copy(rankPages = state.rankPages + (period to updatedPage))
                .syncActiveRankMirror()
        }
        rankLoadJobs[period] = viewModelScope.launch(rankExceptionHandler(period, audience, append = false)) {
            loadRankPeriodPage(period, audience, offset = 0, append = false)
        }
    }

    private fun refreshFilterOptions() {
        if (filterJob?.isActive == true) return
        filterOptionsLoaded = true
        filterJob = viewModelScope.launch(exceptionHandler) {
            repository.getFilterOptions().fold(
                onSuccess = { options ->
                    val selected = _uiState.value.theme
                    val updated = selected?.takeIf { path ->
                        options.themes.any { it.pathWord == path && it.enabled }
                    }
                    _uiState.update {
                        it.copy(
                            filters = options,
                            theme = updated,
                            filterError = null
                        )
                    }
                    if (selected != null && updated == null) savedStateHandle["theme"] = ""
                    if (selected != null && updated == null &&
                        _uiState.value.section == ExploreSection.FILTER && _uiState.value.topic == null
                    ) refresh()
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(filterError = error.message ?: "标签数量暂不可用")
                    }
                }
            )
        }
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.section == ExploreSection.RANKS && state.topic == null) {
            val period = state.rankPeriod
            val page = state.rankPages[period] ?: return
            val offset = page.nextOffset ?: return
            if (page.isLoading || page.isLoadingMore) return
            val audience = state.rankAudience
            _uiState.update { current ->
                val target = current.rankPages[period] ?: return@update current
                current.copy(
                    rankPages = current.rankPages + (period to target.copy(isLoadingMore = true, error = null))
                ).syncActiveRankMirror()
            }
            rankLoadJobs[period] = viewModelScope.launch(rankExceptionHandler(period, audience, append = true)) {
                loadRankPeriodPage(period, audience, offset = offset, append = true)
            }
            return
        }
        val offset = state.nextOffset ?: return
        if (state.isLoading || state.isLoadingMore) return
        _uiState.update { it.copy(isLoadingMore = true, error = null) }
        loadJob = viewModelScope.launch(exceptionHandler) { loadPage(offset, append = true) }
    }

    private suspend fun loadRankPeriodPage(
        period: String,
        audience: String,
        offset: Int,
        append: Boolean
    ) {
        val result = repository.getRankings(period, audience, offset)
        currentCoroutineContext().ensureActive()
        result.fold(
            onSuccess = { page ->
                _uiState.update { state ->
                    if (state.section != ExploreSection.RANKS || state.topic != null || state.rankAudience != audience) {
                        return@update state
                    }
                    val current = state.rankPages[period] ?: RankPeriodPageState()
                    val merged = (if (append) current.comics + page.comics else page.comics)
                        .distinctBy { comic -> comic.pathWord }
                    val updatedPage = current.copy(
                        comics = merged,
                        nextOffset = page.nextOffset?.takeIf { next -> next > offset },
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        error = null,
                        initialized = true
                    )
                    state.copy(rankPages = state.rankPages + (period to updatedPage))
                        .syncActiveRankMirror()
                }
            },
            onFailure = { error ->
                _uiState.update { state ->
                    if (state.section != ExploreSection.RANKS || state.topic != null || state.rankAudience != audience) {
                        return@update state
                    }
                    val current = state.rankPages[period] ?: RankPeriodPageState()
                    val updatedPage = current.copy(
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        error = error.message ?: if (append) "加载更多失败" else "加载失败",
                        initialized = true
                    )
                    state.copy(rankPages = state.rankPages + (period to updatedPage))
                        .syncActiveRankMirror()
                }
            }
        )
    }

    private suspend fun loadPage(offset: Int, append: Boolean) {
        val state = _uiState.value
        if (state.section == ExploreSection.TOPICS && state.topic == null) {
            val result = repository.getTopics(offset)
            currentCoroutineContext().ensureActive()
            result.fold(
                onSuccess = { page ->
                    _uiState.update {
                        it.copy(
                            topics = (if (append) it.topics + page.topics else page.topics).distinctBy { topic -> topic.pathWord },
                            nextOffset = page.nextOffset?.takeIf { next -> next > offset },
                            isLoading = false,
                            isRefreshing = false,
                            isLoadingMore = false,
                            error = null
                        )
                    }
                },
                onFailure = { publishError(it, append) }
            )
            return
        }
        val result = when {
            state.topic != null -> repository.getTopicComics(state.topic.pathWord, offset)
            state.section == ExploreSection.RANKS -> repository.getRankings(
                state.rankPeriod,
                state.rankAudience,
                offset
            )

            state.section == ExploreSection.NEWEST -> repository.getNewest(offset)
            state.section == ExploreSection.RECOMMENDED -> repository.getRecommendations(offset)
            state.section == ExploreSection.FINISHED -> repository.getFinished(offset)
            else -> repository.filterComics(state.theme, state.top, state.ordering, offset)
        }
        currentCoroutineContext().ensureActive()
        result.fold(
            onSuccess = { page ->
                _uiState.update {
                    it.copy(
                        comics = (if (append) it.comics + page.comics else page.comics).distinctBy { comic -> comic.pathWord },
                        nextOffset = page.nextOffset?.takeIf { next -> next > offset },
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        error = null
                    )
                }
            },
            onFailure = { publishError(it, append) }
        )
    }

    private fun publishError(error: Throwable, append: Boolean) {
        _uiState.update {
            it.copy(
                isLoading = false, isRefreshing = false, isLoadingMore = false,
                error = error.message ?: if (append) "加载更多失败" else "加载失败"
            )
        }
    }
}
