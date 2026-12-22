package com.rchdliang.copymanga_neo.multiplatform.ui.downloads

import com.rchdliang.copymanga_neo.multiplatform.ui.components.userFacingError
import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiLog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.DownloadKind
import com.rchdliang.copymanga_neo.domain.model.DownloadProgressInfo
import com.rchdliang.copymanga_neo.domain.model.DownloadTaskStatus
import com.rchdliang.copymanga_neo.domain.model.DownloadedComicInfo
import com.rchdliang.copymanga_neo.domain.model.LocalReadingSession
import com.rchdliang.copymanga_neo.domain.model.NovelBook
import com.rchdliang.copymanga_neo.domain.model.NovelCachedVolume
import com.rchdliang.copymanga_neo.domain.model.comicDownloadKey
import com.rchdliang.copymanga_neo.domain.model.novelDownloadKey
import com.rchdliang.copymanga_neo.domain.repository.DownloadRepository
import com.rchdliang.copymanga_neo.domain.repository.NovelRepository
import com.rchdliang.copymanga_neo.domain.repository.ReadingSessionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

data class DownloadedNovelInfo(val book: NovelBook, val volumes: List<NovelCachedVolume>)

/** 多选使用完整下载身份，漫画与小说即使 path 相同也不会串项。 */
sealed interface DownloadedBookItem {
    val key: String
    val updatedAt: Long

    data class Comic(val info: DownloadedComicInfo) : DownloadedBookItem {
        override val key get() = comicDownloadKey(info.pathWord)
        override val updatedAt get() = info.downloadAt
    }

    data class Novel(val info: DownloadedNovelInfo) : DownloadedBookItem {
        val mode get() = info.volumes.first().mode
        val owner get() = info.volumes.first().owner
        override val key get() = novelDownloadKey(mode, owner, info.book.path)
        override val updatedAt get() = info.volumes.maxOf { it.lastAccessedAt }
    }
}

enum class DownloadsKindFilter(val label: String) {
    ALL("全部"),
    COMIC("漫画"),
    NOVEL("轻小说");

    fun matches(item: DownloadedBookItem): Boolean = when (this) {
        ALL -> true
        COMIC -> item is DownloadedBookItem.Comic
        NOVEL -> item is DownloadedBookItem.Novel
    }
}

data class DownloadsUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val downloadedBooks: List<DownloadedBookItem> = emptyList(),
    val activeDownloads: Map<String, DownloadProgressInfo> = emptyMap(),
    val kindFilter: DownloadsKindFilter = DownloadsKindFilter.ALL,
    val isSelectionMode: Boolean = false,
    val selectedKeys: Set<String> = emptySet(),
    val message: String? = null,
    val pendingScrollPath: String? = null
) {
    val filteredDownloadedBooks: List<DownloadedBookItem>
        get() = downloadedBooks.filter { kindFilter.matches(it) }

    fun countFor(filter: DownloadsKindFilter): Int =
        downloadedBooks.count { filter.matches(it) }

    val selectedComicPathWords: Set<String>
        get() = downloadedBooks.filterIsInstance<DownloadedBookItem.Comic>()
            .filter { it.key in selectedKeys }.map { it.info.pathWord }.toSet()
}

class DownloadsViewModel(
    private val downloadRepository: DownloadRepository,
    private val novels: NovelRepository,
    private val sessions: ReadingSessionRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(DownloadsUiState())
    val uiState: StateFlow<DownloadsUiState> = _uiState.asStateFlow()

    private data class Contents(
        val session: LocalReadingSession?,
        val books: List<DownloadedBookItem>
    )

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        UiLog.e("DownloadsViewModel", "Unhandled coroutine exception", throwable)
        _uiState.update { it.copy(isLoading = false, loadError = if (it.isLoading) "下载记录无法读取，请重新读取" else it.loadError, message = userFacingError(throwable, "下载操作失败，请重试")) }
    }

    private var contentsJob: Job? = null
    init { loadContents(refresh = false) }

    fun reload() = loadContents(refresh = true)

    private fun loadContents(refresh: Boolean) {
        contentsJob?.cancel()
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        contentsJob = viewModelScope.launch(exceptionHandler) {
            val ready = flow {
                emit(false)
                val failure = coroutineScope {
                    val index = async { if (refresh) novels.refreshCachedVolumes() else novels.awaitCachedVolumes() }
                    val queue = downloadRepository.awaitReady()
                    val indexed = index.await()
                    queue.exceptionOrNull() ?: indexed.exceptionOrNull()
                }
                if (failure != null) _uiState.update { it.copy(loadError = userFacingError(failure, "部分下载记录无法读取，原文件已保留。请重新读取；仍失败时检查存储后重启。")) }
                emit(true)
            }
            launch {
                downloadRepository.getDownloadProgress().collect { progress ->
                    val active = progress.values.filter { it.status != DownloadTaskStatus.COMPLETED }.associateBy { it.taskKey }
                    _uiState.update { it.copy(activeDownloads = active) }
                }
            }
            val contents = combine(
                downloadRepository.getAllDownloadedComics().catch { error ->
                    if (error is CancellationException) throw error
                    _uiState.update { it.copy(loadError = userFacingError(error, "下载记录无法读取，原数据已保留")) }
                    emit(_uiState.value.downloadedBooks.filterIsInstance<DownloadedBookItem.Comic>().map { it.info })
                }, novels.cachedVolumes,
                sessions.cacheReadyFlow, sessions.sessionChanges
            ) { comics, cached, ready, _ ->
                val session = if (ready) sessions.getReadingSessionSync() else null
                val owned = cached.filter { it.visibleInDownloads }
                val books = comics.map { DownloadedBookItem.Comic(it) } +
                        owned.groupBy { it.book.path }.values.map { volumes ->
                            DownloadedBookItem.Novel(
                                DownloadedNovelInfo(
                                    volumes.maxBy { it.lastAccessedAt }.book,
                                    volumes.sortedBy { it.volume.index })
                            )
                        }
                Contents(session, books.sortedByDescending { it.updatedAt })
            }
            combine(contents, ready) { content, restored -> content to restored }.collect { (content, restored) ->
                val validKeys = content.books.map { it.key }.toSet()
                _uiState.update { state ->
                    val selected =
                        state.selectedKeys.intersect(validKeys)
                    state.copy(
                        isLoading = !restored,
                        downloadedBooks = content.books,
                        selectedKeys = selected,
                        isSelectionMode = state.isSelectionMode && content.books.isNotEmpty()
                    )
                }
            }
        }

    }

    fun pauseTask(key: String) = viewModelScope.launch(exceptionHandler) {
        downloadRepository.awaitReady().getOrThrow()
        downloadRepository.pauseDownload(key)
    }
    fun resumeTask(key: String) = viewModelScope.launch(exceptionHandler) {
        downloadRepository.awaitReady().getOrThrow()
        downloadRepository.resumeDownload(key)
    }
    fun cancelTask(key: String) {
        viewModelScope.launch(exceptionHandler) { downloadRepository.awaitReady().getOrThrow(); downloadRepository.cancelDownload(key) }
    }
    fun setImageConcurrency(count: Int) = downloadRepository.setImageConcurrency(count)
    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
    fun selectKindFilter(filter: DownloadsKindFilter) {
        _uiState.update { state ->
            if (state.isSelectionMode || state.kindFilter == filter) state
            else state.copy(kindFilter = filter)
        }
    }
    fun focusBook(path: String) {
        _uiState.update { state ->
            val targetMatchesCurrentFilter = state.filteredDownloadedBooks.any { item ->
                when (item) {
                    is DownloadedBookItem.Comic -> item.info.pathWord == path
                    is DownloadedBookItem.Novel -> item.info.book.path == path
                }
            }
            val resetFilter = state.kindFilter != DownloadsKindFilter.ALL && !targetMatchesCurrentFilter
            state.copy(
                kindFilter = if (resetFilter) DownloadsKindFilter.ALL else state.kindFilter,
                pendingScrollPath = path
            )
        }
    }
    fun clearPendingScroll() {
        _uiState.update { it.copy(pendingScrollPath = null) }
    }
    fun cancelAll() {
        viewModelScope.launch(exceptionHandler) { downloadRepository.awaitReady().getOrThrow(); downloadRepository.cancelAll() }
    }

    fun enterSelectionMode(key: String) {
        if (_uiState.value.downloadedBooks.none { it.key == key }) return
        _uiState.update { it.copy(isSelectionMode = true, selectedKeys = setOf(key)) }
    }
    fun exitSelectionMode() {
        _uiState.update { it.copy(isSelectionMode = false, selectedKeys = emptySet()) }
    }

    fun toggleSelection(key: String) {
        _uiState.update { state ->
            if (state.downloadedBooks.none { it.key == key }) state
            else state.copy(selectedKeys = if (key in state.selectedKeys) state.selectedKeys - key else state.selectedKeys + key)
        }
    }
    fun selectAll() {
        _uiState.update { state ->
            state.copy(selectedKeys = state.filteredDownloadedBooks.map { it.key }.toSet())
        }
    }
    fun invertSelection() {
        _uiState.update { state ->
            state.copy(selectedKeys = state.filteredDownloadedBooks.map { it.key }.toSet() - state.selectedKeys)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedKeys = emptySet()) }
    }

    /** 小说下载按作品共享。删除时终止该作品的下载并清理所有来源的本地卷。 */
    fun deleteSelected() {
        val selected =
            _uiState.value.downloadedBooks.filter { it.key in _uiState.value.selectedKeys }
        if (selected.isEmpty()) return
        exitSelectionMode()
        viewModelScope.launch(exceptionHandler) {
            var removed = 0
            val failures = mutableListOf<String>()
            selected.forEach { item ->
                try {
                    when (item) {
                        is DownloadedBookItem.Comic -> downloadRepository.deleteComicAndChapters(
                            item.info.pathWord
                        )

                        is DownloadedBookItem.Novel -> {
                            downloadRepository.removeNovelBook(item.mode, item.owner, item.info.book.path).getOrThrow()
                        }
                    }
                    removed++
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    failures += userFacingError(error, "删除失败")
                }
            }
            _uiState.update {
                it.copy(
                    message = if (failures.isEmpty()) "已删除 $removed 部下载"
                    else "已删除 $removed 部，${failures.size} 部未完成：${failures.first()}"
                )
            }
        }
    }
}
