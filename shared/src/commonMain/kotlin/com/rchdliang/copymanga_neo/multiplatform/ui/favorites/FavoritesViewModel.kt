package com.rchdliang.copymanga_neo.multiplatform.ui.favorites

import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.FavoriteItem
import com.rchdliang.copymanga_neo.domain.model.FavoritesSort
import kotlinx.coroutines.CompletableDeferred
import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import com.rchdliang.copymanga_neo.domain.model.ShelfReadingRecord
import com.rchdliang.copymanga_neo.domain.model.ShelfReadingStatus
import com.rchdliang.copymanga_neo.domain.repository.ShelfReadingRepository
import com.rchdliang.copymanga_neo.domain.model.NovelShelfEntry
import com.rchdliang.copymanga_neo.domain.repository.MangaRepository
import com.rchdliang.copymanga_neo.domain.repository.NovelShelfRepository
import com.rchdliang.copymanga_neo.domain.repository.ReadingProgressRepository
import com.rchdliang.copymanga_neo.domain.repository.UserRepository
import com.rchdliang.copymanga_neo.domain.repository.AppSettingsRepository
import com.rchdliang.copymanga_neo.domain.repository.LocalReadingRepository
import com.rchdliang.copymanga_neo.domain.repository.ReadingSessionRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class FavoritesKind(val label: String) { COMIC("漫画"), NOVEL("轻小说") }

data class FavoritesUiState(
    val isLoading: Boolean = false,
    val favorites: List<FavoriteItem> = emptyList(),
    val error: String? = null,
    val isLoggedIn: Boolean = false,
    val toastMessage: String? = null,
    val undoRemovedComics: List<String> = emptyList(),
    val undoRemovedNovels: List<Pair<String, String>> = emptyList(),
    val pendingScrollKind: FavoritesKind? = null,
    val pendingScrollPath: String? = null,
    val isSelectionMode: Boolean = false,
    val selectedIds: Set<Int> = emptySet(),
    val isDeleting: Boolean = false,
    val selectedKind: FavoritesKind = FavoritesKind.COMIC,
    val comicSort: FavoritesSort = FavoritesSort.ADDED,
    val novelSort: FavoritesSort = FavoritesSort.ADDED,
    val comicFilters: Set<FavoritesFilter> = emptySet(),
    val novelFilters: Set<FavoritesFilter> = emptySet(),
    val novels: List<NovelShelfEntry> = emptyList(),
    val novelsLoading: Boolean = false,
    val novelsLoadingMore: Boolean = false,
    val novelsError: String? = null,
    val novelLoadMoreError: String? = null,
    val novelsHaveMore: Boolean = false,
    val comicReadingStates: Map<String, ShelfReadingRecord> = emptyMap(),
    val novelReadingStates: Map<String, ShelfReadingRecord> = emptyMap(),
    val novelReadingProgress: Map<String, LocalReadingRecord> = emptyMap()
) {
    /** 按有新内容的作品计数，不是新增章节/卷数。 */
    val updatedComicCount: Int
        get() = if (isLoggedIn) favorites.count { comicReadingStates[it.comic.pathWord]?.status == ShelfReadingStatus.UPDATED } else 0
    val updatedNovelCount: Int
        get() = if (isLoggedIn) novels.count { novelReadingStates[it.book.path]?.status == ShelfReadingStatus.UPDATED } else 0
    val updatedCount: Int
        get() = updatedComicCount + updatedNovelCount

    fun comicStatus(item: FavoriteItem): ShelfReadingStatus =
        favoritesShelfStatus(comicReadingStates[item.comic.pathWord], item.comic.browse?.chapterUuid.orEmpty())

    fun novelStatus(entry: NovelShelfEntry): ShelfReadingStatus =
        favoritesShelfStatus(novelReadingStates[entry.book.path], novelReadingProgress[entry.book.path]?.chapter.orEmpty())

    val sort: FavoritesSort
        get() = sortFor(selectedKind)

    val filters: Set<FavoritesFilter>
        get() = filtersFor(selectedKind)

    fun sortFor(kind: FavoritesKind): FavoritesSort =
        if (kind == FavoritesKind.NOVEL) novelSort else comicSort

    fun filtersFor(kind: FavoritesKind): Set<FavoritesFilter> =
        if (kind == FavoritesKind.NOVEL) novelFilters else comicFilters

    val visibleFavorites: List<FavoriteItem>
        get() = if (comicFilters.isEmpty()) favorites else favorites.filter { comicFilters.matches(comicStatus(it)) }

    val visibleNovels: List<NovelShelfEntry>
        get() = if (novelFilters.isEmpty()) novels else novels.filter { novelFilters.matches(novelStatus(it)) }
}

class FavoritesViewModel(
    private val mangaRepository: MangaRepository,
    private val userRepository: UserRepository,
    private val readingProgress: ReadingProgressRepository,
    private val novelShelf: NovelShelfRepository,
    private val appSettings: AppSettingsRepository,
    private val localReading: LocalReadingRepository,
    private val sessions: ReadingSessionRepository,
    private val shelfReading: ShelfReadingRepository,
    autoStart: Boolean = true
) : ViewModel() {

    private val _uiState = MutableStateFlow(FavoritesUiState(
        isLoggedIn = userRepository.isLoggedInSync(), isLoading = userRepository.isLoggedInSync()))
    private val shelfState = combine(_uiState, sessions.sessionChanges, shelfReading.snapshot) { state, _, shelf ->
        if (!state.isLoggedIn) state else {
            val session = sessions.getReadingSessionSync()
            state.copy(
                comicReadingStates = shelf.books(session, "comic"),
                novelReadingStates = shelf.books(session, "novel")
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), _uiState.value)

    // The navigation badge needs membership and tracking state, but never chapter positions.
    val updatedCount = shelfState.map { it.updatedCount }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), 0)

    val uiState: StateFlow<FavoritesUiState> =
        combine(shelfState, readingProgress.progress, localReading.snapshot) { state, progress, library ->
            val owner = sessions.getReadingSessionSync()?.owner
            if (!state.isLoggedIn || owner == null || progress.owner != owner) return@combine state
            val latestNovels = buildMap<String, LocalReadingRecord> {
                for (record in library.records) {
                    if (record.kind == "novel" && record.owner == owner &&
                        (get(record.path)?.updatedAt ?: Long.MIN_VALUE) < record.updatedAt
                    ) put(record.path, record)
                }
            }
            state.copy(
                novelReadingProgress = latestNovels,
                favorites = state.favorites.map { item ->
                    val position = progress.records[item.comic.pathWord]
                    if (position == null) item else item.copy(
                        comic = item.comic.copy(browse = position.toBrowseInfo(item.comic.pathWord))
                    )
                }
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), _uiState.value)

    private var loadJob: Job? = null
    private var deleteJob: Job? = null
    private var novelLoadJob: Job? = null
    private var novelOffset = 0
    // 后续页和失败重试沿用首个请求的方向，显示方向可以独立切换。
    private var novelPaginationSort = FavoritesSort.ADDED
    private var novelsLoaded = false
    private var refreshOnSelect: FavoritesKind? = null
    private var kindSelectedByUser = false
    private val kindWrites = Channel<FavoritesKind>(Channel.CONFLATED)
    private val comicSortWrites = Channel<FavoritesSort>(Channel.CONFLATED)
    private val novelSortWrites = Channel<FavoritesSort>(Channel.CONFLATED)
    private val sortReady = CompletableDeferred<Unit>()
    private var comicSortSelectedByUser = false
    private var novelSortSelectedByUser = false

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        UiLog.e("FavoritesViewModel", "Unhandled coroutine exception", throwable)
        _uiState.update {
            it.copy(
                isLoading = false,
                isDeleting = false,
                error = throwable.message,
                toastMessage = throwable.message ?: "操作失败"
            )
        }
    }

    private val novelExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        UiLog.e("FavoritesViewModel", "Novel shelf request failed", throwable)
        _uiState.update {
            val message = throwable.message ?: "轻小说书架加载失败"
            it.copy(
                novelsLoading = false, novelsLoadingMore = false,
                novelsError = if (it.novelsLoadingMore) null else message,
                novelLoadMoreError = if (it.novelsLoadingMore) message else null
            )
        }
    }

    fun clearToastMessage() {
        _uiState.update {
            it.copy(
                toastMessage = null,
                undoRemovedComics = emptyList(),
                undoRemovedNovels = emptyList()
            )
        }
    }

    /** 切到指定书架分类并安排滚动定位到目标作品。 */
    fun focusBook(kind: FavoritesKind, path: String) {
        selectKind(kind)
        _uiState.update { it.copy(pendingScrollKind = kind, pendingScrollPath = path) }
    }

    fun clearPendingScroll() {
        _uiState.update { it.copy(pendingScrollKind = null, pendingScrollPath = null) }
    }

    private var started = false
    init {
        viewModelScope.launch {
            val loadedComic = appSettings.getFavoritesSort(novel = false).fold(
                onSuccess = { it },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    UiLog.w("FavoritesViewModel", "读取漫画书架排序失败", error)
                    null
                }
            )
            val loadedNovel = appSettings.getFavoritesSort(novel = true).fold(
                onSuccess = { it },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    UiLog.w("FavoritesViewModel", "读取轻小说书架排序失败", error)
                    null
                }
            )
            _uiState.update { state ->
                state.copy(
                    comicSort = if (!comicSortSelectedByUser && loadedComic != null) loadedComic else state.comicSort,
                    novelSort = if (!novelSortSelectedByUser && loadedNovel != null) loadedNovel else state.novelSort
                )
            }
            sortReady.complete(Unit)
            launch {
                for (sort in comicSortWrites) {
                    appSettings.setFavoritesSort(sort, novel = false).onFailure { error ->
                        if (error is CancellationException) throw error
                        _uiState.update { it.copy(toastMessage = "书架排序保存失败") }
                    }
                }
            }
            for (sort in novelSortWrites) {
                appSettings.setFavoritesSort(sort, novel = true).onFailure { error ->
                    if (error is CancellationException) throw error
                    _uiState.update { it.copy(toastMessage = "书架排序保存失败") }
                }
            }
        }
        viewModelScope.launch {
            appSettings.getFavoritesNovelSelected().fold(
                onSuccess = { selected ->
                    if (!kindSelectedByUser) _uiState.update {
                        it.copy(selectedKind = if (selected) FavoritesKind.NOVEL else FavoritesKind.COMIC)
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    UiLog.w("FavoritesViewModel", "读取书架 tab 失败", error)
                }
            )
            for (kind in kindWrites) {
                appSettings.setFavoritesNovelSelected(kind == FavoritesKind.NOVEL).onFailure { error ->
                    if (error is CancellationException) throw error
                    _uiState.update { it.copy(toastMessage = "书架 tab 保存失败") }
                }
            }
        }
        if (autoStart) start()
    }

    /** 首页先绘制再同步角标；直接进入书架时也可以立即调用，重复调用不重复订阅。 */
    fun start() {
        if (started) return
        started = true
        viewModelScope.launch(exceptionHandler) {
            sortReady.await()
            userRepository.isAuthCacheReady().first { it }
            userRepository.sessionChanges().collect {
                val loggedIn = userRepository.isLoggedInSync()
                // 取消旧会话请求，防止登出后旧结果恢复书架和角标。
                loadJob?.cancel()
                deleteJob?.cancel()
                novelLoadJob?.cancel()
                novelOffset = 0
                novelsLoaded = false
                refreshOnSelect = null
                _uiState.value = FavoritesUiState(
                    isLoggedIn = loggedIn, isLoading = loggedIn, selectedKind = _uiState.value.selectedKind,
                    comicSort = _uiState.value.comicSort, novelSort = _uiState.value.novelSort
                )
                if (loggedIn) {
                    refreshFavorites(showError = false)
                    loadNovels()
                }
            }
        }
    }

    fun loadFavorites() {
        refreshFavorites(showError = true)
    }

    fun selectKind(kind: FavoritesKind) {
        if (_uiState.value.isDeleting) return
        kindSelectedByUser = true
        kindWrites.trySend(kind)
        _uiState.update {
            it.copy(
                selectedKind = kind,
                isSelectionMode = false,
                selectedIds = emptySet()
            )
        }
        if (refreshOnSelect == kind) {
            refreshOnSelect = null
            refreshSelectedShelf()
        } else if (kind == FavoritesKind.NOVEL && !novelsLoaded) loadNovels()
    }

    fun refreshSelectedShelf() {
        if (_uiState.value.selectedKind == FavoritesKind.NOVEL) loadNovels()
        else loadFavorites()
    }

    fun toggleFilter(filter: FavoritesFilter, kind: FavoritesKind = _uiState.value.selectedKind) {
        val state = _uiState.value
        if (state.isSelectionMode || state.isDeleting) return
        val current = state.filtersFor(kind)
        val next = toggleFavoritesFilter(current, filter)
        if (current == next) return
        _uiState.update {
            if (kind == FavoritesKind.NOVEL) it.copy(novelFilters = next)
            else it.copy(comicFilters = next)
        }
    }

    /** 同一字段只反转对应书架本地列表；切换字段只重新请求该类书架的云端顺序。 */
    fun selectSort(sort: FavoritesSort, kind: FavoritesKind = _uiState.value.selectedKind) {
        val state = _uiState.value
        if (state.isDeleting) return
        if (kind == FavoritesKind.NOVEL) {
            if (state.novelSort == sort) return
            novelSortSelectedByUser = true
            novelSortWrites.trySend(sort)
            val clearSelection = state.selectedKind == FavoritesKind.NOVEL
            if (state.novelSort.withDescending(sort.descending) == sort) {
                _uiState.update {
                    it.copy(
                        novelSort = sort,
                        novels = it.novels.reversed(),
                        isSelectionMode = if (clearSelection) false else it.isSelectionMode,
                        selectedIds = if (clearSelection) emptySet() else it.selectedIds
                    )
                }
                return
            }
            novelLoadJob?.cancel()
            novelLoadJob = null
            novelOffset = 0
            novelsLoaded = false
            _uiState.update {
                it.copy(
                    novelSort = sort,
                    novels = emptyList(),
                    isSelectionMode = if (clearSelection) false else it.isSelectionMode,
                    selectedIds = if (clearSelection) emptySet() else it.selectedIds,
                    novelsLoading = false,
                    novelsLoadingMore = false,
                    novelsHaveMore = false,
                    novelsError = null,
                    novelLoadMoreError = null
                )
            }
            if (started) loadNovels()
        } else {
            if (state.comicSort == sort) return
            comicSortSelectedByUser = true
            comicSortWrites.trySend(sort)
            val clearSelection = state.selectedKind == FavoritesKind.COMIC
            if (state.comicSort.withDescending(sort.descending) == sort) {
                _uiState.update {
                    it.copy(
                        comicSort = sort,
                        favorites = it.favorites.reversed(),
                        isSelectionMode = if (clearSelection) false else it.isSelectionMode,
                        selectedIds = if (clearSelection) emptySet() else it.selectedIds
                    )
                }
                return
            }
            loadJob?.cancel()
            loadJob = null
            _uiState.update {
                it.copy(
                    comicSort = sort,
                    favorites = emptyList(),
                    isSelectionMode = if (clearSelection) false else it.isSelectionMode,
                    selectedIds = if (clearSelection) emptySet() else it.selectedIds,
                    isLoading = false,
                    error = null
                )
            }
            if (started) loadFavorites()
        }
    }

    fun loadMoreNovels() {
        val state = _uiState.value
        if (state.novelsHaveMore && state.novelLoadMoreError == null) loadNovels(append = true)
    }

    fun retryMoreNovels() {
        _uiState.update { it.copy(novelLoadMoreError = null) }
        loadMoreNovels()
    }

    /** 顺序读取所有分页以统计完整角标；保留已显示作品，追加失败只重试失败页。 */
    private fun loadNovels(append: Boolean = false) {
        if (!_uiState.value.isLoggedIn || _uiState.value.isDeleting || novelLoadJob?.isActive == true) return
        if (!append) novelPaginationSort = _uiState.value.novelSort
        val sort = novelPaginationSort
        _uiState.update {
            it.copy(
                novelsLoading = !append, novelsLoadingMore = append,
                novelsError = null, novelLoadMoreError = null
            )
        }
        novelLoadJob = viewModelScope.launch(novelExceptionHandler) {
            val session = sessions.getReadingSessionSync()
            var appending = append
            var requestedOffset = if (append) novelOffset else 0
            do {
                val result = novelShelf.list(requestedOffset, sort)
                currentCoroutineContext().ensureActive()
                val page = result.getOrElse { error ->
                    if (error is CancellationException) throw error
                    val message = error.message ?: "轻小说书架加载失败"
                    _uiState.update {
                        it.copy(
                            novelsLoading = false, novelsLoadingMore = false,
                            novelsError = if (appending) null else message,
                            novelLoadMoreError = if (appending) message else null
                        )
                    }
                    return@launch
                }
                if (session != null) shelfReading.refresh(session, "novel", page.entries.map { it.book.path }.toSet())
                novelOffset = page.nextOffset
                novelsLoaded = true
                val hasMore = page.hasMore && page.nextOffset > requestedOffset
                _uiState.update {
                    val reversed = it.novelSort.descending != sort.descending
                    val entries = if (reversed) page.entries.reversed() else page.entries
                    it.copy(
                        novelsLoading = false, novelsLoadingMore = hasMore,
                        novels = (if (!appending) entries else if (reversed) entries + it.novels else it.novels + entries)
                            .distinctBy { entry -> entry.collectId },
                        novelsHaveMore = hasMore
                    )
                }
                appending = true
                requestedOffset = page.nextOffset
            } while (hasMore)
        }
    }

    /** 详情页在服务端确认收藏变更后调用。只更新该类书架，避免旧分页覆盖本次操作。 */
    fun onMembershipChanged(kind: FavoritesKind, path: String, added: Boolean) {
        if (!_uiState.value.isLoggedIn) return
        val novel = kind == FavoritesKind.NOVEL
        val loading = if (novel) novelLoadJob else loadJob
        val reload = added || loading?.isActive == true || (novel && _uiState.value.novelsHaveMore)
        loading?.cancel()
        if (!added) _uiState.update { state ->
            val removedId = if (novel) state.novels.firstOrNull { it.book.path == path }?.collectId
                else state.favorites.firstOrNull { it.comic.pathWord == path }?.uuid
            val updated = if (novel) state.copy(novels = state.novels.filterNot { it.book.path == path })
                else state.copy(favorites = state.favorites.filterNot { it.comic.pathWord == path })
            if (state.selectedKind != kind || removedId == null || removedId !in state.selectedIds) updated
            else {
                val remaining = state.selectedIds - removedId
                updated.copy(selectedIds = remaining, isSelectionMode = remaining.isNotEmpty())
            }
        }
        if (!reload) return
        if (!novel) {
            refreshFavorites(showError = false)
            return
        }
        novelsLoaded = false
        // 删除会改变后续分页的 offset，从第一页接续正在进行或尚未完成的读取。
        if (_uiState.value.isDeleting) {
            val session = sessions.getReadingSessionSync()
            viewModelScope.launch {
                _uiState.first { !it.isDeleting }
                if (sessions.getReadingSessionSync() == session) loadNovels()
            }
        } else loadNovels()
    }

    /** 仅在书架可见时更新选中的分类；会话初次加载仍负责两个分类的导航角标。 */
    fun onShelfResumed() {
        if (loadJob == null || !_uiState.value.isLoggedIn) return
        val novelsVisible = _uiState.value.selectedKind == FavoritesKind.NOVEL
        refreshOnSelect = if (novelsVisible) FavoritesKind.COMIC else FavoritesKind.NOVEL
        if (novelsVisible) loadNovels() else refreshFavorites(showError = false)
    }

    private fun refreshFavorites(showError: Boolean) {
        if (!_uiState.value.isLoggedIn || loadJob?.isActive == true) return
        val sort = _uiState.value.comicSort

        loadJob = viewModelScope.launch(exceptionHandler) {
            val session = sessions.getReadingSessionSync()
            val owner = readingProgress.awaitOwner()
            val requestVersion = readingProgress.requestVersion()
            readingProgress.retryPending()
            _uiState.update { it.copy(isLoading = true, error = null) }
            val result = withContext(Dispatchers.Default) { mangaRepository.getFavoriteComics(sort) }
            currentCoroutineContext().ensureActive()
            result.fold(
                onSuccess = { favorites ->
                    if (session != null) shelfReading.refresh(session, "comic", favorites.map { it.comic.pathWord }.toSet())
                    readingProgress.acceptRemote(
                        owner,
                        favorites.associate { it.comic.pathWord to it.comic.browse },
                        requestVersion
                    )
                    currentCoroutineContext().ensureActive()
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            favorites = if (it.comicSort.descending == sort.descending) favorites else favorites.reversed(),
                            // 空收藏不是错误，不设置 error 以避免显示重试按钮
                            error = null
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = error.message,
                            toastMessage = if (showError) error.message ?: "加载失败" else null
                        )
                    }
                }
            )
        }
    }

    // region 多选模式

    /** 长按进入选择模式，并选中初始项 */
    fun enterSelectionMode(uuid: Int) {
        if (_uiState.value.isDeleting) return
        _uiState.update { it.copy(isSelectionMode = true, selectedIds = setOf(uuid)) }
    }

    /** 退出选择模式，清空选中 */
    fun exitSelectionMode() {
        _uiState.update { it.copy(isSelectionMode = false, selectedIds = emptySet()) }
    }

    /** 切换单项选中状态；选中清空时自动退出选择模式 */
    fun toggleSelection(uuid: Int) {
        if (_uiState.value.isDeleting) return
        _uiState.update { state ->
            val set = state.selectedIds.toMutableSet()
            if (set.contains(uuid)) set.remove(uuid) else set.add(uuid)
            if (set.isEmpty()) {
                state.copy(isSelectionMode = false, selectedIds = emptySet())
            } else {
                state.copy(selectedIds = set)
            }
        }
    }

    /** 全选（仅作用于当前筛选后的可见项） */
    fun selectAll() {
        val ids = visibleSelectionIds(uiState.value)
        _uiState.update { state ->
            state.copy(selectedIds = ids)
        }
    }

    /** 反选（仅作用于当前筛选后的可见项） */
    fun invertSelection() {
        val all = visibleSelectionIds(uiState.value)
        _uiState.update { state ->
            state.copy(selectedIds = all - state.selectedIds)
        }
    }

    /** 批量移除选中的收藏 */
    fun removeSelected() {
        if (_uiState.value.isDeleting) return
        if (_uiState.value.selectedKind == FavoritesKind.NOVEL) {
            removeSelectedNovels()
            return
        }
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        val removedComicUuids = _uiState.value.favorites
            .filter { it.uuid in ids }
            .map { it.comic.uuid }
            .filter(String::isNotBlank)
        // 先退出选择模式并标记删除中，避免重复触发
        _uiState.update { it.copy(isSelectionMode = false, isDeleting = true) }

        deleteJob = viewModelScope.launch(exceptionHandler) {
            val result = mangaRepository.removeFavorites(ids)
            currentCoroutineContext().ensureActive()
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isDeleting = false,
                            favorites = it.favorites.filterNot { favorite -> favorite.uuid in ids },
                            selectedIds = emptySet(),
                            toastMessage = "已移除 ${ids.size} 部",
                            undoRemovedComics = removedComicUuids,
                            undoRemovedNovels = emptyList()
                        )
                    }
                    // 移除成功后刷新书架
                    loadJob?.cancel()
                    loadFavorites()
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isDeleting = false,
                            // 刷新失败时仍恢复选择模式以便重试
                            isSelectionMode = true,
                            selectedIds = ids.toSet(),
                            toastMessage = error.message ?: "批量移除失败"
                        )
                    }
                    // 失败后也刷新一次，确保 UI 与服务端一致
                    loadJob?.cancel()
                    loadFavorites()
                }
            )
        }
    }

    private fun visibleSelectionIds(state: FavoritesUiState): Set<Int> =
        if (state.selectedKind == FavoritesKind.NOVEL) state.visibleNovels.map { it.collectId }.toSet()
        else state.visibleFavorites.map { it.uuid }.toSet()

    private fun selectionIds(state: FavoritesUiState): Set<Int> =
        if (state.selectedKind == FavoritesKind.NOVEL) state.novels.map { it.collectId }.toSet()
        else state.favorites.map { it.uuid }.toSet()

    /** 两种书架的 ID 独立使用，操作后退出多选并重新读取服务端列表。 */
    private fun removeSelectedNovels() {
        val selected = _uiState.value
        val ids = selected.selectedIds.intersect(selectionIds(selected)).toList()
        if (!selected.isLoggedIn || ids.isEmpty()) return
        val removedNovels = selected.novels
            .filter { it.collectId in ids && it.book.uuid.isNotBlank() }
            .map { it.book.uuid to it.book.path }
        novelLoadJob?.cancel()
        _uiState.update {
            it.copy(
                isSelectionMode = false, selectedIds = emptySet(), isDeleting = true,
                novelsLoading = false, novelsLoadingMore = false
            )
        }
        deleteJob = viewModelScope.launch(exceptionHandler) {
            val result = novelShelf.removeAll(ids)
            currentCoroutineContext().ensureActive()
            result.fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(
                            isDeleting = false,
                            novels = state.novels.filterNot { it.collectId in ids },
                            toastMessage = "已取消收藏 ${ids.size} 部轻小说",
                            undoRemovedComics = emptyList(),
                            undoRemovedNovels = removedNovels
                        )
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    _uiState.update {
                        it.copy(isDeleting = false, toastMessage = error.message ?: "取消收藏失败")
                    }
                }
            )
            // 包括部分成功与响应丢失，均通过刷新重新同步，避免自动重放写入。
            novelsLoaded = false
            novelLoadJob = null
            loadNovels()
        }
    }

    /** 撤销刚刚执行的批量移除漫画。 */
    fun undoBatchRemoveComics(comicUuids: List<String>) {
        if (_uiState.value.isDeleting || !_uiState.value.isLoggedIn || comicUuids.isEmpty()) return
        _uiState.update { it.copy(isDeleting = true) }
        deleteJob = viewModelScope.launch(exceptionHandler) {
            var restored = 0
            comicUuids.forEach { uuid ->
                val result = mangaRepository.addFavorite(uuid)
                currentCoroutineContext().ensureActive()
                if (result.isSuccess) restored++
            }
            _uiState.update {
                it.copy(
                    isDeleting = false,
                    toastMessage = when {
                        restored == comicUuids.size -> "已恢复 $restored 部"
                        restored > 0 -> "已恢复 $restored/${comicUuids.size} 部"
                        else -> "恢复失败，请重试"
                    },
                    undoRemovedComics = emptyList(),
                    undoRemovedNovels = emptyList()
                )
            }
            loadJob?.cancel()
            loadFavorites()
        }
    }

    /** 撤销刚刚执行的批量取消收藏轻小说。 */
    fun undoBatchRemoveNovels(books: List<Pair<String, String>>) {
        if (_uiState.value.isDeleting || !_uiState.value.isLoggedIn || books.isEmpty()) return
        novelLoadJob?.cancel()
        _uiState.update { it.copy(isDeleting = true) }
        deleteJob = viewModelScope.launch(exceptionHandler) {
            var restored = 0
            books.forEach { (uuid, path) ->
                val result = novelShelf.add(uuid, path)
                currentCoroutineContext().ensureActive()
                if (result.isSuccess) restored++
            }
            _uiState.update {
                it.copy(
                    isDeleting = false,
                    toastMessage = when {
                        restored == books.size -> "已恢复 $restored 部轻小说"
                        restored > 0 -> "已恢复 $restored/${books.size} 部轻小说"
                        else -> "恢复失败，请重试"
                    },
                    undoRemovedComics = emptyList(),
                    undoRemovedNovels = emptyList()
                )
            }
            novelsLoaded = false
            novelLoadJob = null
            loadNovels()
        }
    }

    // endregion
}
