package com.rchdliang.copymanga_neo.multiplatform.ui.home

import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiLog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.userFacingError
import com.rchdliang.copymanga_neo.data.local.portable.HomePageCache
import com.rchdliang.copymanga_neo.domain.repository.RiskControlException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.ComicSummary
import com.rchdliang.copymanga_neo.domain.model.ComicTopic
import com.rchdliang.copymanga_neo.domain.model.HomeComicsData
import com.rchdliang.copymanga_neo.domain.model.HomeRankPreferences
import com.rchdliang.copymanga_neo.domain.repository.AppSettingsRepository
import com.rchdliang.copymanga_neo.domain.repository.ComicDiscoveryRepository
import com.rchdliang.copymanga_neo.domain.repository.MangaRepository
import com.rchdliang.copymanga_neo.domain.repository.RiskControlNotice
import com.rchdliang.copymanga_neo.domain.repository.RiskControlRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.rchdliang.copymanga_neo.multiplatform.app.StartupTrace
import com.rchdliang.copymanga_neo.multiplatform.app.measure
import kotlin.math.max

enum class HomeShelf { RECOMMENDED, NEWEST, FINISHED, RANKS }

data class HomeShelfPaging(
    val nextOffset: Int? = null,
    val isLoading: Boolean = false,
    val requiredCount: Int = 0,
    val error: String? = null
)

/**
 * 首页 UI 状态
 */
data class HomeUiState(
    val recComicList: List<ComicSummary> = emptyList(),
    val hotComics: List<ComicSummary> = emptyList(),
    val newComics: List<ComicSummary> = emptyList(),
    val finishComics: List<ComicSummary> = emptyList(),
    val rankComics: List<ComicSummary> = emptyList(),
    val rankPositions: Map<String, Int> = emptyMap(),
    val topics: List<ComicTopic> = emptyList(),
    val topicPaging: HomeShelfPaging = HomeShelfPaging(),
    val paging: Map<HomeShelf, HomeShelfPaging> = emptyMap(),
    val rankAudience: String = "male",
    val rankPeriod: String = "day",
    val filterReady: Boolean = false,
    val readyShelves: Set<HomeShelf> = emptySet(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val toastMessage: String? = null,
    val filterWarning: String? = null,
    val riskControl: RiskControlNotice? = null,
    val showRiskDialog: Boolean = false,
    val refreshRevision: Int = 0
) {
    val hasComics: Boolean get() = recComicList.isNotEmpty() || hotComics.isNotEmpty() ||
        newComics.isNotEmpty() || finishComics.isNotEmpty() || rankComics.isNotEmpty() || topics.isNotEmpty()
}

/**
 * 首页 ViewModel
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val mangaRepository: MangaRepository,
    private val discoveryRepository: ComicDiscoveryRepository,
    private val riskControl: RiskControlRepository,
    private val appSettings: AppSettingsRepository,
    autoStart: Boolean = true,
    private val startupTrace: StartupTrace = StartupTrace.None,
    private val homeCache: HomePageCache? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState(isLoading = true))
    private var rankPreferencesReady = false
    private var started = autoStart
    fun start() {
        if (started) return
        started = true
        if (rankPreferencesReady) loadComics()
    }
    private val rankPreferenceWrites = Channel<HomeRankPreferences>(Channel.UNLIMITED)
    private val dismissedRisk = MutableStateFlow<Long?>(null)

    // 黑名单只改变封面呈现，列表保持原始顺序和分页数量。
    val uiState: StateFlow<HomeUiState> = combine(
        _uiState, riskControl.notice, dismissedRisk
    ) { state, risk, dismissed ->
        state.copy(
            isLoading = risk == null && state.isLoading,
            filterReady = risk == null && !state.isLoading,
            readyShelves = if (risk == null && !state.isLoading && state.error == null) HomeShelf.entries.toSet() else emptySet(),
            rankPositions = state.rankComics.mapIndexed { index, comic -> comic.pathWord to index + 1 }
                .toMap(),
            filterWarning = null,
            riskControl = risk,
            showRiskDialog = risk != null && risk.detectedAt != dismissed
        )
    }.stateIn(viewModelScope, SharingStarted.Lazily, HomeUiState(isLoading = true))

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        UiLog.e("HomeViewModel", "Unhandled coroutine exception", throwable)
        _uiState.update {
            it.copy(
                isLoading = false,
                error = userFacingError(throwable, "首页加载失败"),
                toastMessage = null
            )
        }
    }

    fun clearToastMessage() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun dismissRiskDialog() {
        dismissedRisk.value = riskControl.notice.value?.detectedAt
    }

    fun retryAfterRiskControl() {
        // 先停止旧列表的补全；闸门解除后统一由 notice 观察者加载一次首页。
        _uiState.update { it.copy(isLoading = true, error = null) }
        riskControl.resumeByUser()
    }

    private var loadJob: Job? = null
    private var topicJob: Job? = null
    private val pageJobs = mutableMapOf<HomeShelf, Job>()
    private val desiredCounts = mutableMapOf<HomeShelf, Int>()

    init {
        viewModelScope.launch {
            var wasBlocked = false
            riskControl.notice.collect { notice ->
                if (notice != null) {
                    pageJobs.values.forEach { it.cancel() }
                    topicJob?.cancel()
                }
                if (started && wasBlocked && notice == null) loadComics()
                wasBlocked = notice != null
            }
        }
        viewModelScope.launch(exceptionHandler) {
            appSettings.getHomeRankPreferences().fold(
                onSuccess = { saved ->
                    _uiState.update {
                        it.copy(
                            rankAudience = saved.audience,
                            rankPeriod = saved.period
                        )
                    }
                },
                onFailure = { error ->
                    UiLog.w("HomeViewModel", "读取首页榜单偏好失败", error)
                    _uiState.update { it.copy(toastMessage = "榜单偏好读取失败，暂时使用男榜日榜") }
                }
            )
            rankPreferencesReady = true
            if (started) loadComics()
        }
        viewModelScope.launch(exceptionHandler) {
            // 串行保存快速连续的选择，避免较早的写入覆盖最后一次选择。
            for (selection in rankPreferenceWrites) {
                appSettings.setHomeRankPreferences(selection).fold(
                    onSuccess = {},
                    onFailure = { error ->
                        UiLog.w("HomeViewModel", "保存首页榜单偏好失败", error)
                        _uiState.update { it.copy(toastMessage = "榜单偏好保存失败，请重试") }
                    }
                )
            }
        }
    }

    private var summary: HomeComicsData? = null
    private var summarySource: String? = null

    fun loadComics() {
        if (!rankPreferencesReady || riskControl.notice.value != null) return
        loadJob?.cancel()
        topicJob?.cancel()
        pageJobs.values.forEach { it.cancel() }
        pageJobs.clear()
        val source = homeCache?.source()
        loadJob = viewModelScope.launch(exceptionHandler) {
            _uiState.update {
                it.copy(
                    isLoading = true, error = null,
                    paging = it.paging.mapValues { (_, page) -> page.copy(isLoading = false) },
                    topicPaging = it.topicPaging.copy(isLoading = false)
                )
            }
            val result = withContext(Dispatchers.Default) {
                startupTrace.mark("home_requests_start")
                startupTrace.measure("home_comics_response") { mangaRepository.getHomeComics() }
            }
            startupTrace.mark("home_comics_result_main")
            ensureActive()
            val current = _uiState.value
            result.fold(
                onSuccess = { data ->
                    val customRank = current.rankAudience != "male" || current.rankPeriod != "day"
                    // 自选榜单独立刷新，结果返回前保留同一榜单的旧内容。
                    val page = data.copy(
                        recComics = if (data.recFailure != null) current.recComicList.ifEmpty { data.recComics } else data.recComics,
                        finishComics = if (data.finishFailure != null) current.finishComics.ifEmpty { data.finishComics } else data.finishComics,
                        rankComics = if (customRank) current.rankComics else data.rankComics,
                        rankNextOffset = if (customRank) 0 else data.rankNextOffset
                    )
                    _uiState.value = current.withComics(page)
                    summary = page
                    summarySource = source
                    if (customRank) loadMore(HomeShelf.RANKS)
                    saveSummary()
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    val saved = if (!current.hasComics && source != null && error !is RiskControlException)
                        homeCache.read(source, current.rankAudience, current.rankPeriod) else null
                    ensureActive()
                    _uiState.update {
                        val restore = saved != null && source == homeCache?.source() &&
                            it.rankPeriod == current.rankPeriod && it.rankAudience == current.rankAudience
                        val retained = if (restore) it.withComics(requireNotNull(saved)) else it
                        retained.copy(isLoading = false, error = userFacingError(error, "首页加载失败"))
                    }
                    UiLog.e("HomeViewModel", "首页加载失败", error)
                }
            )
        }
    }

    private suspend fun saveSummary() {
        val page = summary ?: return
        val source = summarySource ?: return
        val current = _uiState.value
        homeCache?.save(source, current.rankAudience, current.rankPeriod, page)
    }

    /** 首页横向列表按可见卡片数取数；每个分区维护独立的服务端 offset。 */
    fun onShelfViewportChanged(shelf: HomeShelf, visibleCards: Int) {
        desiredCounts[shelf] = max(visibleCards + 1, desiredCounts[shelf] ?: 0)
    }

    fun loadMore(shelf: HomeShelf, automatic: Boolean = false, displayedCount: Int? = null) {
        if (riskControl.notice.value != null) return
        val state = _uiState.value
        val paging = state.paging[shelf] ?: return
        val offset = paging.nextOffset ?: return
        if (state.isLoading || paging.isLoading || automatic && (paging.error != null || shelf !in uiState.value.readyShelves)) return
        val visibleCount = if (offset == 0) 0
        else displayedCount ?: uiState.value.comicsFor(shelf).size
        val viewportTarget = desiredCounts[shelf] ?: 4
        val targetCount = if (automatic) max(viewportTarget, paging.requiredCount)
        else max(max(viewportTarget, paging.requiredCount), visibleCount + viewportTarget - 1)
        if (automatic && visibleCount >= targetCount) return
        val limit = max(6, targetCount - visibleCount).coerceAtMost(21)
        val rankAudience = state.rankAudience
        val rankPeriod = state.rankPeriod
        _uiState.update {
            it.copy(
                paging = it.paging + (shelf to paging.copy(
                    isLoading = true,
                    requiredCount = targetCount,
                    error = null
                ))
            )
        }
        pageJobs[shelf] = viewModelScope.launch(exceptionHandler) {
            val result = when (shelf) {
                HomeShelf.RECOMMENDED -> discoveryRepository.getRecommendations(offset, limit)
                HomeShelf.NEWEST -> discoveryRepository.getNewest(offset, limit)
                HomeShelf.FINISHED -> discoveryRepository.getFinished(offset, limit)
                HomeShelf.RANKS -> discoveryRepository.getRankings(
                    rankPeriod,
                    rankAudience,
                    offset,
                    limit
                )
            }
            ensureActive()
            if (shelf == HomeShelf.RANKS &&
                (_uiState.value.rankAudience != rankAudience || _uiState.value.rankPeriod != rankPeriod)
            ) return@launch
            result.fold(
                onSuccess = { page ->
                    _uiState.update { current ->
                        val nextPaging = current.paging[shelf]?.copy(
                            nextOffset = page.nextOffset?.takeIf { it > offset },
                            isLoading = false,
                            error = null
                        ) ?: paging
                        current.withShelf(
                            shelf,
                            (if (offset == 0) page.comics else current.comicsFor(shelf) + page.comics).distinctBy { it.pathWord }
                        ).copy(paging = current.paging + (shelf to nextPaging))
                    }
                    if (offset == 0) {
                        summary = summary?.let {
                            when (shelf) {
                                HomeShelf.RANKS -> it.copy(rankComics = page.comics, rankNextOffset = page.nextOffset)
                                HomeShelf.RECOMMENDED -> it.copy(recComics = page.comics, recNextOffset = page.nextOffset, recFailure = null)
                                HomeShelf.FINISHED -> it.copy(finishComics = page.comics, finishNextOffset = page.nextOffset, finishFailure = null)
                                HomeShelf.NEWEST -> it.copy(newComics = page.comics, newNextOffset = page.nextOffset)
                            }
                        }
                        saveSummary()
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    _uiState.update { current ->
                        val nextPaging = current.paging[shelf]?.copy(
                            isLoading = false,
                            error = userFacingError(error, "加载更多失败")
                        ) ?: paging
                        current.copy(paging = current.paging + (shelf to nextPaging))
                    }
                }
            )
        }
    }

    /** 首页专题从列表接口的第一页开始合并，不假定首页摘要与分页 offset 一致。 */
    fun loadMoreTopics() {
        if (riskControl.notice.value != null) return
        val current = _uiState.value
        val offset = current.topicPaging.nextOffset ?: return
        if (current.isLoading || current.topicPaging.isLoading) return
        _uiState.update {
            it.copy(
                topicPaging = it.topicPaging.copy(
                    isLoading = true,
                    error = null
                )
            )
        }
        topicJob = viewModelScope.launch(exceptionHandler) {
            val result = discoveryRepository.getTopics(offset)
            ensureActive()
            result.fold(
                onSuccess = { page ->
                    _uiState.update {
                        it.copy(
                            topics = (it.topics + page.topics).distinctBy { topic -> topic.pathWord },
                            topicPaging = HomeShelfPaging(nextOffset = page.nextOffset?.takeIf { next -> next > offset })
                        )
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    _uiState.update {
                        it.copy(
                            topicPaging = it.topicPaging.copy(
                                isLoading = false,
                                error = userFacingError(error, "专题加载失败")
                            )
                        )
                    }
                }
            )
        }
    }

    fun selectRankAudience(audience: String) {
        if (!rankPreferencesReady) return
        if (audience !in setOf("male", "female") || _uiState.value.rankAudience == audience) return
        selectRank(audience, _uiState.value.rankPeriod)
    }

    fun selectRankPeriod(period: String) {
        if (!rankPreferencesReady) return
        val state = _uiState.value
        if (period !in setOf("day", "week", "month", "total") ||
            state.rankPeriod == period
        ) return
        selectRank(state.rankAudience, period)
    }

    private fun selectRank(audience: String, period: String) {
        rankPreferenceWrites.trySend(HomeRankPreferences(audience, period))
        pageJobs[HomeShelf.RANKS]?.cancel()
        _uiState.update {
            it.copy(
                rankAudience = audience, rankPeriod = period,
                rankComics = emptyList(),
                paging = it.paging + (HomeShelf.RANKS to HomeShelfPaging(nextOffset = 0))
            )
        }
        loadMore(HomeShelf.RANKS)
    }

}

private fun HomeUiState.comicsFor(shelf: HomeShelf): List<ComicSummary> = when (shelf) {
    HomeShelf.RECOMMENDED -> recComicList
    HomeShelf.NEWEST -> newComics
    HomeShelf.FINISHED -> finishComics
    HomeShelf.RANKS -> rankComics
}

private fun HomeUiState.withShelf(shelf: HomeShelf, comics: List<ComicSummary>): HomeUiState =
    when (shelf) {
        HomeShelf.RECOMMENDED -> copy(recComicList = comics)
        HomeShelf.NEWEST -> copy(newComics = comics)
        HomeShelf.FINISHED -> copy(finishComics = comics)
        HomeShelf.RANKS -> copy(rankComics = comics)
    }

private fun HomeUiState.withComics(data: HomeComicsData): HomeUiState = copy(
    refreshRevision = refreshRevision + 1,
    recComicList = data.recComics,
    hotComics = data.hotComics,
    newComics = data.newComics,
    finishComics = data.finishComics,
    rankComics = data.rankComics,
    topics = data.topics,
    topicPaging = HomeShelfPaging(nextOffset = 0),
    paging = mapOf(
        HomeShelf.RECOMMENDED to HomeShelfPaging(if (data.recFailure != null) 0 else data.recNextOffset, error = data.recFailure),
        HomeShelf.NEWEST to HomeShelfPaging(data.newNextOffset),
        HomeShelf.FINISHED to HomeShelfPaging(if (data.finishFailure != null) 0 else data.finishNextOffset, error = data.finishFailure),
        HomeShelf.RANKS to HomeShelfPaging(data.rankNextOffset)
    ),
    isLoading = false, error = null
)
