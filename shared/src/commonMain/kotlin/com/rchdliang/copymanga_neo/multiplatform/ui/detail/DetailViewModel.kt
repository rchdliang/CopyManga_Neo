package com.rchdliang.copymanga_neo.multiplatform.ui.detail

import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiLog
import com.rchdliang.copymanga_neo.data.remote.portable.ComicUnavailableException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.Author
import com.rchdliang.copymanga_neo.domain.model.BrowseInfo
import com.rchdliang.copymanga_neo.domain.model.ChapterCatalog
import com.rchdliang.copymanga_neo.domain.model.ChapterDownloadItem
import com.rchdliang.copymanga_neo.domain.model.ChapterDownloadStatus
import com.rchdliang.copymanga_neo.domain.model.ChapterGroup
import com.rchdliang.copymanga_neo.domain.model.ChapterInfo
import com.rchdliang.copymanga_neo.domain.model.ComicDetail
import com.rchdliang.copymanga_neo.domain.model.ComicDownloadTask
import com.rchdliang.copymanga_neo.domain.model.ComicInfo
import com.rchdliang.copymanga_neo.domain.model.comicDownloadKey
import com.rchdliang.copymanga_neo.domain.model.DisplayValue
import com.rchdliang.copymanga_neo.domain.model.DownloadedComicInfo
import com.rchdliang.copymanga_neo.domain.model.LastChapter
import com.rchdliang.copymanga_neo.domain.model.ReadingProgressSnapshot
import com.rchdliang.copymanga_neo.domain.model.Theme
import com.rchdliang.copymanga_neo.domain.repository.DownloadRepository
import com.rchdliang.copymanga_neo.domain.repository.MangaRepository
import com.rchdliang.copymanga_neo.domain.repository.ReadingProgressRepository
import com.rchdliang.copymanga_neo.domain.repository.RiskControlException
import com.rchdliang.copymanga_neo.domain.repository.ThemeBlacklistRepository
import com.rchdliang.copymanga_neo.domain.repository.UserRepository
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ChapterBatchAction {
    data object ManageDownloads : ChapterBatchAction
}

data class ChapterBatchSelectionState(
    val action: ChapterBatchAction,
    val selectedChapterUuids: Set<String> = emptySet(),
    val visitedChapters: Map<String, ChapterInfo> = emptyMap()
) {
    /** 保留已访问组的章节资料，以便切组后仍能统一入队。 */
    fun managedChapters(currentChapters: List<ChapterInfo>): Map<String, ChapterInfo> =
        visitedChapters + currentChapters.associateBy { it.uuid }
}

sealed interface DetailToastAction {
    data class OpenComicShelf(val pathWord: String) : DetailToastAction
    data object UndoRemoveFromShelf : DetailToastAction
    data class UndoBlockTheme(val theme: Theme) : DetailToastAction
    data class UndoBlockComic(val path: String, val title: String) : DetailToastAction
}

data class DetailUiState(
    val comicDetail: ComicInfo? = null,
    val chapters: ImmutableList<ChapterInfo> = persistentListOf(),
    val isLoading: Boolean = false,
    val isLoadingChapters: Boolean = false,
    val isChapterCatalogReady: Boolean = false,
    val chapterCatalog: ChapterCatalog? = null,
    val chapterTotal: Int = 0,
    val error: String? = null,
    val riskControlReason: String? = null,
    val groups: ImmutableList<ChapterGroup> = persistentListOf(),
    val selectedGroup: String = "",
    val sortAscending: Boolean = true,
    val isLoggedIn: Boolean = false,
    val isInShelf: Boolean = false,
    val shelfCollectId: Int? = null,
    val browse: BrowseInfo? = null,
    val browseGroup: String? = null,
    val isProgressLoading: Boolean = true,
    val isShelfLoading: Boolean = false,
    val toastMessage: String? = null,
    val toastAction: DetailToastAction? = null,
    val batchSelection: ChapterBatchSelectionState? = null,
    val downloadedChapterUuids: Set<String> = emptySet(),
    val chapterDownloadStatuses: Map<String, ChapterDownloadStatus> = emptyMap(),
    val chapterDownloadProgresses: Map<String, Float> = emptyMap(),
    val hasLocalCache: Boolean = false,
    val blockedThemes: List<Theme> = emptyList(),
    val blockedComics: Set<String> = emptySet(),
    val isBlacklistReady: Boolean = false,
    val isSavingBlacklist: Boolean = false,
    val completedChapters: Set<String> = emptySet(),
    val resumePosition: com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord? = null
)

class DetailViewModel(
    private val mangaRepository: MangaRepository,
    private val userRepository: UserRepository,
    private val downloadRepository: DownloadRepository,
    private val themeBlacklistRepository: ThemeBlacklistRepository,
    private val readingProgress: ReadingProgressRepository,
    private val localReading: com.rchdliang.copymanga_neo.domain.repository.LocalReadingRepository,
    private val onShelfMembershipChanged: (String, Boolean) -> Unit = { _, _ -> }
) : ViewModel() {

    private val _uiState = MutableStateFlow(DetailUiState())
    private var currentPathWord: String? = null
    private var hasManuallySelectedGroup = false
    val uiState: StateFlow<DetailUiState> =
        combine(_uiState, readingProgress.progress, localReading.snapshot) { state, progress, _ ->
            withReadingProgress(state, progress)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, DetailUiState())

    private fun withReadingProgress(
        state: DetailUiState,
        progress: ReadingProgressSnapshot
    ): DetailUiState {
        val path = currentPathWord
        val permitsCoarse = path != null && progress.owner != null &&
                progress.owner == readingProgress.currentOwner && localReading.permitsCoarse(
            progress.owner,
            "comic",
            path
        )
        val local = if (permitsCoarse) progress.records[path] else null
        val precise = if (path != null && progress.owner == readingProgress.currentOwner)
            progress.owner?.let { localReading.latest(it, "comic", path) } else null
        // 章节先由统一进度仓库决定（含云端更新和本机待同步保护），精确记录仅作缺失回退。
        val browse = if (local != null && path != null) local.toBrowseInfo(path)
        else state.browse.takeIf { permitsCoarse }
            ?: precise?.let { BrowseInfo(null, it.path, it.chapter, it.name) }
        val matchingPrecise = precise?.takeIf { it.chapter == browse?.chapterUuid }
        return state.copy(
            resumePosition = matchingPrecise,
            browse = browse,
            browseGroup = state.chapterCatalog?.findGroup(browse?.chapterUuid)
                ?: matchingPrecise?.group ?: local?.groupPathWord ?: local?.lastReadGroupPathWord,
            isProgressLoading = precise == null && local == null && permitsCoarse && progress.error == null && (state.isProgressLoading || !progress.isReady),
            completedChapters = localReading.snapshot.value.records.filter {
                it.owner == progress.owner && it.kind == "comic" && it.path == path && it.completed
            }.map { it.chapter }.toSet()
        )
    }

    /** 云端章节优先从完整目录定位；本地待同步的较新进度仍由进度仓库保护。 */
    private fun chooseGroup(
        groups: Collection<ChapterGroup>,
        catalog: ChapterCatalog?,
        preferred: String? = null
    ): String {
        val state = withReadingProgress(
            _uiState.value.copy(chapterCatalog = catalog),
            readingProgress.progress.value
        )
        val candidates = listOfNotNull(
            _uiState.value.selectedGroup.takeIf { hasManuallySelectedGroup },
            state.browseGroup, preferred, "default", groups.firstOrNull()?.pathWord
        )
        return candidates.firstOrNull { candidate -> groups.any { it.pathWord == candidate } }
            ?: "default"
    }

    private suspend fun loadRemoteDetail(pathWord: String): Pair<Result<ComicDetail>, ChapterCatalog?> {
        // 先确认作品可访问；下架作品的空目录不能触发整个应用的风控暂停。
        val detail = mangaRepository.getComicDetail(pathWord)
        if (detail.isFailure) return detail to null
        val catalog = mangaRepository.getChapterCatalog(pathWord, forceRefresh = true)
        val risk = catalog.exceptionOrNull() as? RiskControlException
        return if (risk != null) Result.failure<ComicDetail>(risk) to null else detail to catalog.getOrNull()
    }

    private suspend fun showDetailFailure(pathWord: String, error: Throwable) {
        val message = if (error is ComicUnavailableException) error.message ?: "漫画暂不可用"
            else com.rchdliang.copymanga_neo.data.remote.portable.networkErrorMessage(error)
                ?: error.message ?: "未知错误"
        // 刷新时屏上可能还是旧的在线目录。下架后只提供已下载的章节。
        if (error is ComicUnavailableException && _uiState.value.comicDetail != null && !_uiState.value.hasLocalCache) {
            loadLocalCache(pathWord)
        }
        _uiState.update { state ->
            when {
                state.hasLocalCache -> state.copy(
                    isLoading = false, isChapterCatalogReady = true,
                    toastMessage = if (error is ComicUnavailableException) "$message\n显示本地缓存" else "网络加载失败，显示本地缓存"
                )
                error is ComicUnavailableException -> state.copy(
                    isLoading = false, comicDetail = null, chapterCatalog = null, isChapterCatalogReady = false,
                    chapters = persistentListOf(), groups = persistentListOf(), chapterTotal = 0,
                    batchSelection = null, error = message, toastMessage = message
                )
                state.comicDetail != null -> state.copy(isLoading = false, toastMessage = message)
                error is RiskControlException -> state.copy(isLoading = false, riskControlReason = error.reason)
                else -> state.copy(isLoading = false, error = message, toastMessage = message)
            }
        }
    }

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        UiLog.e("DetailViewModel", "Unhandled coroutine exception", throwable)
        _uiState.update {
            it.copy(
                isLoading = false,
                isLoadingChapters = false,
                error = throwable.message,
                toastMessage = throwable.message ?: "操作失败"
            )
        }
    }

    init {
        viewModelScope.launch(exceptionHandler) {
            combine(themeBlacklistRepository.blockedThemes, themeBlacklistRepository.blockedComics) { themes, comics ->
                themes to comics.keys
            }.collect { (themes, comics) ->
                _uiState.update { it.copy(blockedThemes = themes, blockedComics = comics, isBlacklistReady = true) }
            }
        }
        viewModelScope.launch(exceptionHandler) {
            uiState.collect { state ->
                // 网络进度迟到时可以纠正初始分组，但不能抢走用户已经手动选择的组。
                if (hasManuallySelectedGroup || _uiState.value.isLoading ||
                    _uiState.value.isProgressLoading || state.batchSelection != null
                ) return@collect
                val group = state.browseGroup ?: return@collect
                if (state.groups.any { it.pathWord == group } && group != _uiState.value.selectedGroup) {
                    changeGroup(group)
                }
            }
        }
    }

    fun setComicBlocked(path: String, title: String, blocked: Boolean) {
        if (_uiState.value.isSavingBlacklist || !_uiState.value.isBlacklistReady) return
        _uiState.update { it.copy(isSavingBlacklist = true) }
        viewModelScope.launch(exceptionHandler) {
            val result = themeBlacklistRepository.setComicBlocked(path, title, blocked)
            _uiState.update { it.copy(
                isSavingBlacklist = false,
                toastMessage = when {
                    result.isFailure -> result.exceptionOrNull()?.message ?: "保存黑名单失败"
                    blocked -> "已屏蔽「$title」"
                    else -> "已取消屏蔽「$title」"
                },
                toastAction = if (blocked && result.isSuccess) DetailToastAction.UndoBlockComic(path, title) else null
            ) }
        }
    }

    fun setThemeBlocked(theme: Theme, blocked: Boolean) {
        if (_uiState.value.isSavingBlacklist || !_uiState.value.isBlacklistReady) return
        viewModelScope.launch(exceptionHandler) {
            _uiState.update { it.copy(isSavingBlacklist = true) }
            themeBlacklistRepository.setBlocked(theme, blocked).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isSavingBlacklist = false,
                            toastMessage = if (blocked) "已屏蔽「${theme.name}」" else "已取消屏蔽「${theme.name}」",
                            toastAction = if (blocked) DetailToastAction.UndoBlockTheme(theme) else null
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSavingBlacklist = false,
                            toastMessage = error.message ?: "保存黑名单失败"
                        )
                    }
                }
            )
        }
    }

    private var observeDownloadJob: kotlinx.coroutines.Job? = null

    private var loadDetailJob: kotlinx.coroutines.Job? = null
    private var loadChaptersJob: kotlinx.coroutines.Job? = null
    private var queryStatusJob: kotlinx.coroutines.Job? = null
    private var hasResumedScreen = false

    /** 首次进入由 loadDetail 查询；后续从阅读页返回或应用恢复时再同步。 */
    fun onScreenResumed() {
        if (!hasResumedScreen) {
            hasResumedScreen = true
            return
        }
        refreshReadingStatus()
    }

    fun loadDetail(pathWord: String) {
        if (currentPathWord == pathWord && _uiState.value.comicDetail != null) {
            return
        }

        val preferredGroup = _uiState.value.selectedGroup.takeIf { currentPathWord == pathWord }
        if (currentPathWord != pathWord) {
            hasManuallySelectedGroup = false
            _uiState.update { it.copy(downloadedChapterUuids = emptySet(),
                chapterDownloadStatuses = emptyMap(), chapterDownloadProgresses = emptyMap()) }
        }
        currentPathWord = pathWord
        queryStatusJob?.cancel()
        loadChaptersJob?.cancel()
        observeDownloads(pathWord)

        loadDetailJob?.cancel()
        loadDetailJob = viewModelScope.launch(exceptionHandler) {
            userRepository.isAuthCacheReady().first { it }
            val isLoggedIn = userRepository.isLoggedIn().first()

            _uiState.update {
                it.copy(
                    comicDetail = null,
                    hasLocalCache = false,
                    isLoadingChapters = false,
                    isLoading = true,
                    error = null,
                    riskControlReason = null,
                    chapters = persistentListOf(),
                    chapterTotal = 0,
                    isChapterCatalogReady = false,
                    chapterCatalog = null,
                    groups = persistentListOf(),
                    selectedGroup = "",
                    isLoggedIn = isLoggedIn,
                    isInShelf = false,
                    shelfCollectId = null,
                    browse = null,
                    browseGroup = null,
                    isProgressLoading = isLoggedIn,
                    batchSelection = null
                )
            }

            refreshReadingStatus()
            loadLocalCache(pathWord)

            val [detailResult, catalog] = loadRemoteDetail(pathWord)
            detailResult.fold(
                onSuccess = { detail ->
                    val groups = catalog?.groups ?: detail.groups.values.toList()
                    val selectedGroup = chooseGroup(groups, catalog, preferredGroup)

                    _uiState.update {
                        it.copy(
                            comicDetail = detail.comic,
                            groups = groups.toImmutableList(),
                            chapterCatalog = catalog,
                            selectedGroup = selectedGroup,
                            chapters = persistentListOf(),
                            chapterTotal = 0,
                            hasLocalCache = false,
                            isLoading = false
                        )
                    }
                    saveLocalCache(detail.comic)
                    loadAllChapters(pathWord, _uiState.value.selectedGroup)
                },
                onFailure = { error -> showDetailFailure(pathWord, error) }
            )
        }
    }

    fun refreshDetail() {
        val pathWord = currentPathWord ?: return
        observeDownloads(pathWord)
        refreshReadingStatus()
        loadDetailJob?.cancel()
        loadChaptersJob?.cancel()
        loadDetailJob = viewModelScope.launch(exceptionHandler) {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    isLoadingChapters = false,
                    error = null,
                    riskControlReason = null
                )
            }
            val [detailResult, catalog] = loadRemoteDetail(pathWord)
            detailResult.fold(
                onSuccess = { detail ->
                    val groups = catalog?.groups ?: detail.groups.values.toList()
                    val selectedGroup = chooseGroup(groups, catalog, _uiState.value.selectedGroup)
                    _uiState.update { state ->
                        state.copy(
                            comicDetail = detail.comic,
                            groups = groups.toImmutableList(),
                            chapterCatalog = catalog,
                            selectedGroup = selectedGroup,
                            chapters = state.chapters.filter {
                                (it.groupPathWord ?: "default") == selectedGroup
                            }.toImmutableList(),
                            isLoading = false,
                            hasLocalCache = false,
                            batchSelection = null
                        )
                    }
                    saveLocalCache(detail.comic)
                    loadAllChapters(pathWord, _uiState.value.selectedGroup)
                },
                onFailure = { error -> showDetailFailure(pathWord, error) }
            )
        }
    }

    private suspend fun loadLocalCache(pathWord: String): Boolean {
        val cachedComic = downloadRepository.getDownloadedComic(pathWord) ?: return false
        val cachedChapters = downloadRepository.getDownloadedChapters(pathWord)

        val authorList = if (cachedComic.authorNames.isNotBlank()) {
            cachedComic.authorNames.split(",").map { name ->
                Author(name.trim(), "")
            }
        } else null

        val detail = ComicInfo(
            uuid = "",
            b404 = false,
            bHidden = false,
            ban = 0,
            name = cachedComic.name,
            comicAlias = "",
            pathWord = cachedComic.pathWord,
            closeComment = false,
            closeRoast = false,
            freeType = DisplayValue("免费", 0),
            restrict = DisplayValue("一般向", 0),
            reclass = DisplayValue("", 0),
            females = null,
            males = null,
            clubs = null,
            region = DisplayValue("", 0),
            status = DisplayValue(
                cachedComic.statusDisplay,
                if (cachedComic.statusDisplay == "已完结") 1 else 0
            ),
            author = authorList,
            theme = null,
            parodies = null,
            brief = cachedComic.brief,
            lastUpdate = cachedComic.lastUpdate,
            cover = cachedComic.cover,
            lastChapter = if (cachedComic.lastChapterName != null) LastChapter(
                "",
                cachedComic.lastChapterName
            ) else null,
            popular = null,
            channel = null
        )

        val chapters = cachedChapters.map { it.toChapterInfo() }.toImmutableList()

        val localGroups = chapters.groupBy { it.groupPathWord ?: "default" }
        val groups = localGroups.map { (group, items) ->
            ChapterGroup(group, items.size, if (group == "default") "本地章节" else group)
        }
        val selectedGroup = chooseGroup(groups, catalog = null)
        _uiState.update {
            it.copy(
                hasLocalCache = true,
                chapterCatalog = null,
                batchSelection = null,
                selectedGroup = selectedGroup,
                groups = groups.toImmutableList(),
                comicDetail = detail,
                chapters = (localGroups[selectedGroup] ?: emptyList()).toImmutableList(),
                chapterTotal = localGroups[selectedGroup]?.size ?: 0,
                isLoading = false
            )
        }

        return true
    }

    private suspend fun saveLocalCache(detail: ComicInfo) {
        (val totalChapters, val downloadedChapters, val downloadAt) = downloadRepository.getDownloadedComic(detail.pathWord) ?: return
        val authors = detail.author?.joinToString(",") { it.name } ?: ""
        val entity = DownloadedComicInfo(
            pathWord = detail.pathWord,
            name = detail.name,
            cover = detail.cover,
            authorNames = authors,
            statusDisplay = if (detail.status.value == 1) "已完结" else "连载中",
            lastUpdate = detail.lastUpdate,
            lastChapterName = detail.lastChapter?.name,
            brief = detail.brief,
            totalChapters = totalChapters,
            downloadedChapters = downloadedChapters,
            downloadAt = downloadAt
        )
        downloadRepository.saveComicCache(entity)
    }

    private fun observeDownloads(pathWord: String) {
        observeDownloadJob?.cancel()
        observeDownloadJob = viewModelScope.launch(exceptionHandler) {
            val taskKey = comicDownloadKey(pathWord)
            val task = downloadRepository.getTasks().map { tasks ->
                tasks.firstOrNull { it.taskKey == taskKey } as? ComicDownloadTask
            }.distinctUntilChanged()
            val progress = downloadRepository.getDownloadProgress()
                .map { it[taskKey] }.distinctUntilChanged()
            combine(downloadRepository.observeDownloadedChapterUuids(pathWord), task, progress) { downloaded, queued, active ->
                val statuses = downloaded.associateWith { ChapterDownloadStatus.DOWNLOADED }.toMutableMap()
                val fractions = mutableMapOf<String, Float>()
                queued?.chapters?.forEachIndexed { index, item ->
                    val uuid = item.chapter.uuid
                    if (uuid !in downloaded && item.status != ChapterDownloadStatus.DOWNLOADED) {
                        statuses[uuid] = item.status
                    }
                    fractions[uuid] = if (active?.taskId == queued.taskId && active.currentChapterIndex == index + 1)
                        active.currentChapterProgress else item.progress
                }
                Triple(downloaded, statuses, fractions)
            }.catch { error ->
                if (error is CancellationException) throw error
                UiLog.e("DetailViewModel", "无法读取 $pathWord 的下载状态", error)
            }.collect { [downloaded, statuses, fractions] ->
                _uiState.update { it.copy(
                    downloadedChapterUuids = downloaded,
                    chapterDownloadStatuses = statuses,
                    chapterDownloadProgresses = fractions
                ) }
            }
        }
    }

    private suspend fun loadQueryStatus(pathWord: String) {
        if (!_uiState.value.isLoggedIn) {
            _uiState.update { it.copy(isProgressLoading = false) }
            return
        }
        val owner = readingProgress.awaitOwner()
        val version = readingProgress.requestVersion()
        _uiState.update { it.copy(isProgressLoading = true) }
        val result = mangaRepository.queryComicStatus(pathWord)
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        if (pathWord != currentPathWord) return
        result.fold(
            onSuccess = { (val browse, val collect) ->
                readingProgress.acceptRemote(owner, mapOf(pathWord to browse), version)
                _uiState.update {
                    it.copy(
                        isInShelf = collect != null,
                        shelfCollectId = collect,
                        browse = browse,
                        isProgressLoading = false
                    )
                }
            },
            onFailure = { _uiState.update { it.copy(isProgressLoading = false) } }
        )
    }

    /** 阅读后返回只更新阅读状态，不重载整份章节目录。 */
    fun refreshReadingStatus() {
        val path = currentPathWord ?: return
        readingProgress.retryPending()
        queryStatusJob?.cancel()
        queryStatusJob = viewModelScope.launch(exceptionHandler) { loadQueryStatus(path) }
    }

    fun selectGroup(groupPathWord: String) {
        if (_uiState.value.groups.none { it.pathWord == groupPathWord }) return
        hasManuallySelectedGroup = true
        changeGroup(groupPathWord)
    }

    private fun changeGroup(groupPathWord: String) {
        val pathWord = currentPathWord ?: return
        if (_uiState.value.selectedGroup == groupPathWord) return

        _uiState.update {
            it.copy(
                selectedGroup = groupPathWord,
                chapters = persistentListOf(),
                chapterTotal = 0,
                batchSelection = it.batchSelection?.let { batch ->
                    batch.copy(visitedChapters = batch.managedChapters(it.chapters))
                }
            )
        }
        loadAllChapters(pathWord, groupPathWord)
    }

    fun toggleSortOrder() {
        _uiState.update { it.copy(sortAscending = !it.sortAscending) }
    }

    fun toggleShelf() {
        (val comicDetail, val isLoggedIn, val isInShelf, val shelfCollectId, val isShelfLoading) = _uiState.value
        (val uuid, val pathWord) = comicDetail ?: return
        if (!isLoggedIn || isShelfLoading) return
        val version = userRepository.sessionVersionSync()
        val collectId = shelfCollectId.takeIf { isInShelf }
        if (isInShelf && collectId == null) {
            refreshReadingStatus()
            return
        }
        _uiState.update { it.copy(isShelfLoading = true) }
        viewModelScope.launch(exceptionHandler) {
            val added = collectId == null
            val mutation = if (collectId != null) mangaRepository.removeFavorite(collectId) else mangaRepository.addFavorite(
                uuid
            )
            ensureActive()
            if (userRepository.sessionVersionSync() != version) {
                _uiState.update { it.copy(isShelfLoading = false) }
                refreshReadingStatus()
                return@launch
            }
            mutation.fold(onSuccess = {
                onShelfMembershipChanged(pathWord, added)
                if (currentPathWord != pathWord) return@fold
                val status = if (added) mangaRepository.queryComicStatus(pathWord).getOrNull() else null
                ensureActive()
                if (userRepository.sessionVersionSync() != version) {
                    _uiState.update { it.copy(isShelfLoading = false) }
                    refreshReadingStatus()
                    return@fold
                }
                _uiState.update { it.copy(isInShelf = added && (status == null || status.collect != null), shelfCollectId = status?.collect,
                    isShelfLoading = false,
                    toastMessage = if (added) "已添加到书架" else "已从书架中删除",
                    toastAction = if (added) DetailToastAction.OpenComicShelf(pathWord) else DetailToastAction.UndoRemoveFromShelf) }
            }, onFailure = { error ->
                if (error is CancellationException) throw error
                _uiState.update { it.copy(isShelfLoading = false,
                    toastMessage = error.message ?: if (added) "添加失败" else "删除失败",
                    toastAction = null) }
            })
        }
    }

    fun clearToastMessage() {
        _uiState.update { it.copy(toastMessage = null, toastAction = null) }
    }

    fun getStartChapter(): StartChapterInfo? = resolveStartChapter(uiState.value)


    // region 批量管理章节

    fun enterManageMode(chapterUuid: String? = null) {
        _uiState.update { state ->
            // 已有下载默认保持勾选，跨组操作不会把未操作的下载误判为删除。
            val downloadableUuids = state.chapterDownloadStatuses
                .filter {
                    it.value == ChapterDownloadStatus.DOWNLOADED ||
                            it.value == ChapterDownloadStatus.WAITING ||
                            it.value == ChapterDownloadStatus.DOWNLOADING
                }
                .keys
            val initialSelection = if (chapterUuid != null) {
                downloadableUuids + chapterUuid
            } else {
                downloadableUuids
            }
            state.copy(
                batchSelection = ChapterBatchSelectionState(
                    action = ChapterBatchAction.ManageDownloads,
                    selectedChapterUuids = initialSelection,
                    visitedChapters = state.chapters.associateBy { it.uuid }
                )
            )
        }
    }

    fun exitBatchMode() {
        _uiState.update { it.copy(batchSelection = null) }
    }

    fun toggleChapterSelection(chapterUuid: String) {
        _uiState.update { state ->
            val batch = state.batchSelection ?: return@update state
            val selected = batch.selectedChapterUuids.toMutableSet()
            if (selected.contains(chapterUuid)) {
                selected.remove(chapterUuid)
            } else {
                selected.add(chapterUuid)
            }
            state.copy(batchSelection = batch.copy(selectedChapterUuids = selected))
        }
    }

    fun selectAll() {
        _uiState.update { state ->
            val batch = state.batchSelection ?: return@update state
            state.copy(
                batchSelection = batch.copy(
                    selectedChapterUuids = batch.selectedChapterUuids + state.chapters.map { it.uuid }
                )
            )
        }
    }

    fun invertSelection() {
        _uiState.update { state ->
            val batch = state.batchSelection ?: return@update state
            val allUuids = state.chapters.map { it.uuid }.toSet()
            val inverted = replaceVisibleSelection(
                batch.selectedChapterUuids, allUuids, allUuids - batch.selectedChapterUuids
            )
            state.copy(batchSelection = batch.copy(selectedChapterUuids = inverted))
        }
    }

    fun selectToLatest() {
        setRangeSelected(
            fromFirstSelected = true,
            toEnd = true,
            selected = true
        )
    }

    fun unselectToLatest() {
        setRangeSelected(
            fromFirstSelected = true,
            toEnd = true,
            selected = false
        )
    }

    fun selectToFirst() {
        setRangeSelected(
            fromFirstSelected = false,
            toEnd = false,
            selected = true
        )
    }

    fun unselectToFirst() {
        setRangeSelected(
            fromFirstSelected = false,
            toEnd = false,
            selected = false
        )
    }

    fun selectBetween() {
        setRangeSelected(
            fromFirstSelected = true,
            toEnd = false,
            selected = true
        )
    }

    fun unselectBetween() {
        setRangeSelected(
            fromFirstSelected = true,
            toEnd = false,
            selected = false
        )
    }

    private fun setRangeSelected(fromFirstSelected: Boolean, toEnd: Boolean, selected: Boolean) {
        _uiState.update { state ->
            val batch = state.batchSelection ?: return@update state
            val chapters = if (state.sortAscending) state.chapters
            else state.chapters.reversed()
            if (chapters.isEmpty() || batch.selectedChapterUuids.isEmpty()) return@update state
            val sortedSelected = chapters.filter { it.uuid in batch.selectedChapterUuids }
            if (sortedSelected.isEmpty()) return@update state

            val startIndex: Int
            val endIndex: Int
            if (fromFirstSelected) {
                val first = sortedSelected.first()
                startIndex = chapters.indexOf(first)
                endIndex = if (toEnd) chapters.lastIndex
                else chapters.indexOf(sortedSelected.last())
            } else {
                val last = sortedSelected.last()
                startIndex = 0
                endIndex = chapters.indexOf(last)
            }
            if (startIndex < 0 || endIndex < 0) return@update state

            val range = chapters.subList(startIndex, endIndex + 1).map { it.uuid }.toSet()
            val newSelected = if (selected) {
                batch.selectedChapterUuids + range
            } else {
                batch.selectedChapterUuids - range
            }
            state.copy(batchSelection = batch.copy(selectedChapterUuids = newSelected))
        }
    }

    fun canSelectBetween(): Boolean {
        (val chapters1 = chapters, val sortAscending, val batchSelection) = _uiState.value
        val selected = batchSelection?.selectedChapterUuids ?: return false
        if (selected.size < 2) return false
        val chapters = if (sortAscending) chapters1
        else chapters1.reversed()
        val sortedSelected = chapters.filter { it.uuid in selected }
        if (sortedSelected.size < 2) return false
        val firstIndex = chapters.indexOf(sortedSelected.first())
        val lastIndex = chapters.indexOf(sortedSelected.last())
        val rangeSize = lastIndex - firstIndex + 1
        return rangeSize > sortedSelected.size
    }

    fun clearSelection() {
        _uiState.update { state ->
            val batch = state.batchSelection ?: return@update state
            state.copy(
                batchSelection = batch.copy(
                    selectedChapterUuids = replaceVisibleSelection(
                        batch.selectedChapterUuids,
                        state.chapters.map { it.uuid }.toSet(),
                        emptySet()
                    )
                )
            )
        }
    }

    fun hasDownloadableChapters(): Boolean {
        return _uiState.value.chapterDownloadStatuses.any {
            it.value == ChapterDownloadStatus.DOWNLOADED ||
                    it.value == ChapterDownloadStatus.WAITING ||
                    it.value == ChapterDownloadStatus.DOWNLOADING
        }
    }

    fun getSelectedChapterUuids(): Set<String> {
        return _uiState.value.batchSelection?.selectedChapterUuids ?: emptySet()
    }

    fun confirmBatchAction(includeComments: Boolean = false) {
        (val comicDetail, val chapters, val batchSelection, val chapterDownloadStatuses) = _uiState.value
        val pathWord = currentPathWord ?: return
        val detail = comicDetail ?: return
        val batch = batchSelection ?: return
        val managedChapters = batch.managedChapters(chapters)
        (val toDownloadUuids = download, val toDeleteLocalUuids = delete, val toCancelDownloadUuids = cancel) = chapterDownloadChanges(
            managedChapters.keys, batch.selectedChapterUuids,
            chapterDownloadStatuses
        )

        if (toDownloadUuids.isEmpty() && toDeleteLocalUuids.isEmpty() && toCancelDownloadUuids.isEmpty()) {
            exitBatchMode()
            return
        }

        exitBatchMode()
        viewModelScope.launch(exceptionHandler) {
            if (toCancelDownloadUuids.isNotEmpty()) {
                downloadRepository.removeChaptersFromTask(pathWord, toCancelDownloadUuids)
            }
            if (toDeleteLocalUuids.isNotEmpty()) {
                downloadRepository.deleteChapters(pathWord, toDeleteLocalUuids.toList())
            }
            if (toDownloadUuids.isNotEmpty()) {
                val chaptersToDownload =
                    managedChapters.values.filter { it.uuid in toDownloadUuids }
                enqueueChaptersDownload(detail, chaptersToDownload, includeComments && !detail.closeRoast)
            }
        }
    }

    private fun enqueueChaptersDownload(detail: ComicInfo, chapters: List<ChapterInfo>, includeComments: Boolean) {
        val authors = detail.author?.joinToString(",") { it.name } ?: ""

        viewModelScope.launch(exceptionHandler) {
            downloadRepository.awaitReady().getOrThrow()
            val existing = downloadRepository.getDownloadedComic(detail.pathWord)
            val entity = DownloadedComicInfo(
                pathWord = detail.pathWord,
                name = detail.name,
                cover = detail.cover,
                authorNames = authors,
                statusDisplay = if (detail.status.value == 1) "已完结" else "连载中",
                lastUpdate = detail.lastUpdate,
                lastChapterName = detail.lastChapter?.name,
                brief = detail.brief,
                totalChapters = existing?.downloadedChapters ?: 0,
                downloadedChapters = existing?.downloadedChapters ?: 0,
                downloadAt = kotlin.time.Clock.System.now().toEpochMilliseconds()
            )
            downloadRepository.saveComicCache(entity)

            val downloadItems = chapters.map { chapter ->
                ChapterDownloadItem(
                    chapter = chapter,
                    status = ChapterDownloadStatus.WAITING,
                    includeComments = includeComments
                )
            }

            val task = ComicDownloadTask(
                pathWord = detail.pathWord,
                name = detail.name,
                cover = detail.cover,
                chapters = downloadItems,
                authorNames = authors,
                statusDisplay = if (detail.status.value == 1) "已完结" else "连载中",
                lastUpdate = detail.lastUpdate,
                brief = detail.brief
            )

            downloadRepository.enqueueDownload(task)
        }
    }

    // endregion

    private fun loadAllChapters(pathWord: String, group: String = "default") {
        loadChaptersJob?.cancel()
        loadChaptersJob = viewModelScope.launch(exceptionHandler) {
            _uiState.update { it.copy(isLoadingChapters = true, isChapterCatalogReady = false) }

            _uiState.value.chapterCatalog?.chaptersByGroup?.get(group)?.let { chapters ->
                _uiState.update {
                    it.copy(
                        chapters = chapters.toImmutableList(), chapterTotal = chapters.size,
                        isChapterCatalogReady = true, isLoadingChapters = false
                    )
                }
                downloadRepository.updateChapterMetadata(pathWord, group, chapters)
                return@launch
            }

            val cached = downloadRepository.getDownloadedChapters(pathWord)
                .filter { (it.groupPathWord ?: "default") == group }
                .map { it.toChapterInfo() }
            _uiState.update {
                if (it.chapters.isNotEmpty()) it else it.copy(
                    chapters = cached.toImmutableList(),
                    chapterTotal = cached.size
                )
            }
            val allChapters = mutableListOf<ChapterInfo>()
            var offset = 0
            val limit = 100
            var total = 0

            do {
                mangaRepository.getChapters(pathWord, group = group, offset = offset, limit = limit)
                    .fold(
                        onSuccess = { (val list, val total1 = total) ->
                            total = total1
                            if (list.isEmpty()) {
                                UiLog.w(
                                    "DetailViewModel",
                                    "章节分页提前结束: offset=$offset, total=$total"
                                )
                            }
                            val known = allChapters.map { it.uuid }.toSet()
                            if (list.isNotEmpty() && list.all { it.uuid in known }) {
                                _uiState.update {
                                    it.copy(
                                        isLoadingChapters = false,
                                        isChapterCatalogReady = true,
                                        toastMessage = "章节分页未推进，请重试"
                                    )
                                }
                                return@launch
                            }
                            allChapters.addAll(list.filter { it.uuid !in known })
                            offset = advanceChapterOffset(offset, total, list.size)
                            _uiState.update { it.copy(chapterTotal = total) }
                        },
                        onFailure = { error ->
                            _uiState.update {
                                it.copy(
                                    isLoadingChapters = false,
                                    isChapterCatalogReady = true,
                                    toastMessage = error.message ?: "章节加载失败"
                                )
                            }
                            return@launch
                        }
                    )
            } while (offset < total)

            _uiState.update {
                it.copy(
                    chapters = allChapters.toImmutableList(),
                    isChapterCatalogReady = true,
                    isLoadingChapters = false
                )
            }

            downloadRepository.updateChapterMetadata(pathWord, group, allChapters)
        }
    }
}

/**
 * 推进章节分页游标。服务端返回空页时直接移动到 total，确保调用方终止分页循环。
 */
internal fun advanceChapterOffset(currentOffset: Int, total: Int, receivedCount: Int): Int {
    return if (receivedCount <= 0) total else currentOffset + receivedCount
}

data class StartChapterInfo(
    val uuid: String,
    val name: String,
    val groupPathWord: String,
    val isContinue: Boolean,
    val initialPage: Int = -1
)

/** 本地目录保留已知分组和关系；旧记录的未知关系不作推断。 */
private fun com.rchdliang.copymanga_neo.domain.model.DownloadedChapterInfo.toChapterInfo() =
    ChapterInfo(
        index = index, uuid = uuid, count = 0, ordered = index, size = imageCount,
        name = name, comicId = "", comicPathWord = comicPathWord,
        groupId = null, groupPathWord = groupPathWord ?: "default", type = 0,
        news = null, datetimeCreated = null, prevChapter = prevChapter, nextChapter = nextChapter
    )
