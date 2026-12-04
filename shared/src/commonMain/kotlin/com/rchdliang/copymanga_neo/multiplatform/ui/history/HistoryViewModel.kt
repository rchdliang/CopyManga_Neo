package com.rchdliang.copymanga_neo.multiplatform.ui.history

import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.BrowseHistoryItem
import com.rchdliang.copymanga_neo.domain.model.BrowseHistoryKind
import com.rchdliang.copymanga_neo.domain.repository.MangaRepository
import com.rchdliang.copymanga_neo.domain.repository.ReadingProgressRepository
import com.rchdliang.copymanga_neo.domain.repository.UserRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HistoryListState(
    val items: List<BrowseHistoryItem> = emptyList(),
    val nextOffset: Int? = null,
    val total: Int? = null,
    val loading: Boolean = false,
    val error: String? = null
)

data class HistoryUiState(
    val isCheckingLogin: Boolean = true,
    val isLoggedIn: Boolean = false,
    val lists: Map<BrowseHistoryKind, HistoryListState> = BrowseHistoryKind.entries.associateWith { HistoryListState() },
    val isClearing: Boolean = false,
    val pendingClear: BrowseHistoryKind? = null,
    val clearCompleted: Boolean = false,
    val toastMessage: String? = null
)

class HistoryViewModel(
    private val mangaRepository: MangaRepository,
    private val userRepository: UserRepository,
    private val readingProgress: ReadingProgressRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(HistoryUiState())
    val uiState = _uiState.asStateFlow()
    private val loadJobs = mutableMapOf<BrowseHistoryKind, Job>()
    private var clearJob: Job? = null
    private var hasOpened = false

    private val exceptionHandler = CoroutineExceptionHandler { _, error ->
        UiLog.e("HistoryViewModel", "浏览记录操作失败", error)
        _uiState.update { it.copy(isCheckingLogin = false, isClearing = false, toastMessage = error.message ?: "浏览记录操作失败") }
    }

    init {
        viewModelScope.launch(exceptionHandler) {
            userRepository.isAuthCacheReady().first { it }
            userRepository.sessionChanges().collect {
                val loggedIn = userRepository.isLoggedInSync()
                loadJobs.values.forEach { it.cancel() }
                clearJob?.cancel()
                _uiState.value = HistoryUiState(isCheckingLogin = false, isLoggedIn = loggedIn)
                if (loggedIn && hasOpened) BrowseHistoryKind.entries.forEach(::refresh)
            }
        }
    }

    fun onScreenResumed() {
        hasOpened = true
        BrowseHistoryKind.entries.forEach(::refresh)
    }

    fun refresh(kind: BrowseHistoryKind) {
        val state = _uiState.value
        if (!state.isLoggedIn || state.isClearing) return
        loadJobs[kind]?.cancel()
        loadPage(kind, 0)
    }

    fun loadMore(kind: BrowseHistoryKind) {
        val state = _uiState.value
        val list = state.lists.getValue(kind)
        val offset = list.nextOffset ?: return
        if (state.isLoggedIn && !state.isClearing && !list.loading) loadPage(kind, offset)
    }

    private fun updateList(kind: BrowseHistoryKind, update: (HistoryListState) -> HistoryListState) {
        _uiState.update { it.copy(lists = it.lists + (kind to update(it.lists.getValue(kind)))) }
    }

    private fun loadPage(kind: BrowseHistoryKind, offset: Int) {
        updateList(kind) { it.copy(nextOffset = offset, loading = true, error = null) }
        loadJobs[kind] = viewModelScope.launch(exceptionHandler) {
            val result = mangaRepository.getBrowseHistory(offset, kind)
            currentCoroutineContext().ensureActive()
            result.fold(
                onSuccess = { page ->
                    updateList(kind) {
                        val items = if (offset == 0) page.items else it.items + page.items
                        HistoryListState(items.distinctBy { item -> item.key }, page.nextOffset, total = page.total)
                    }
                },
                onFailure = { error -> updateList(kind) { it.copy(loading = false, error = error.message ?: "请求失败") } }
            )
        }
    }

    fun requestClear(kind: BrowseHistoryKind) {
        val state = _uiState.value
        if (state.isLoggedIn && !state.isClearing && state.lists.getValue(kind).items.isNotEmpty()) {
            _uiState.update { it.copy(pendingClear = kind) }
        }
    }

    fun dismissClearConfirmation() {
        _uiState.update { it.copy(pendingClear = null) }
    }

    fun confirmClear() {
        val state = _uiState.value
        val kind = state.pendingClear ?: return
        if (!state.isLoggedIn || state.isClearing) return
        _uiState.update { it.copy(pendingClear = null, isClearing = true) }
        loadJobs[kind]?.cancel()
        updateList(kind) { it.copy(loading = false) }
        clearJob = viewModelScope.launch(exceptionHandler) {
            val result = when (kind) {
                BrowseHistoryKind.COMIC -> readingProgress.clearHistory()
                BrowseHistoryKind.NOVEL -> mangaRepository.clearBrowseHistory(kind)
            }
            currentCoroutineContext().ensureActive()
            result.fold(onSuccess = {
                updateList(kind) { HistoryListState(total = 0) }
                _uiState.update { it.copy(isClearing = false, clearCompleted = kind == BrowseHistoryKind.COMIC,
                    toastMessage = "${kind.label}浏览记录已清空") }
            }, onFailure = { error ->
                _uiState.update { it.copy(isClearing = false, toastMessage = error.message ?: "清空失败，请重试") }
                if (state.lists.getValue(kind).loading) loadMore(kind)
            })
        }
    }

    fun consumeClearCompleted() {
        _uiState.update { it.copy(clearCompleted = false) }
    }

    fun clearToastMessage() {
        _uiState.update { it.copy(toastMessage = null) }
    }
}
