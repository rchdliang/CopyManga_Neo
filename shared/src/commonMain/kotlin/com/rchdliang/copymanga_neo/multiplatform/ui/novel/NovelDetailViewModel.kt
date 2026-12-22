package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.ChapterDownloadStatus
import com.rchdliang.copymanga_neo.domain.model.NovelBook
import com.rchdliang.copymanga_neo.domain.model.Theme
import com.rchdliang.copymanga_neo.domain.repository.ThemeBlacklistRepository
import com.rchdliang.copymanga_neo.domain.model.NovelCachedVolume
import com.rchdliang.copymanga_neo.domain.model.NovelDownloadItem
import com.rchdliang.copymanga_neo.domain.model.NovelDownloadTask
import com.rchdliang.copymanga_neo.domain.model.NovelVolume
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import com.rchdliang.copymanga_neo.domain.model.withFallback
import com.rchdliang.copymanga_neo.domain.repository.DownloadRepository
import com.rchdliang.copymanga_neo.domain.repository.LocalReadingRepository
import com.rchdliang.copymanga_neo.domain.repository.NovelRepository
import com.rchdliang.copymanga_neo.domain.repository.NovelShelfRepository
import com.rchdliang.copymanga_neo.domain.repository.ReadingSessionRepository
import com.rchdliang.copymanga_neo.multiplatform.ui.components.userFacingError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

internal sealed interface NovelDetailNoticeAction {
    data class OpenNovelShelf(val path: String) : NovelDetailNoticeAction
    data object UndoRemoveFromShelf : NovelDetailNoticeAction
    data class OpenDownloads(val path: String) : NovelDetailNoticeAction
    data class UndoBlock(val title: String, val tag: Theme?) : NovelDetailNoticeAction
}

internal data class NovelDetailState(
    val owner: String? = null,
    val mode: RequestMode = RequestMode.WEB,
    val busy: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val noticeAction: NovelDetailNoticeAction? = null,
    val blockedBook: Boolean = false,
    val blockedThemes: List<Theme> = emptyList(),
    val savingBlock: Boolean = false,
    val isLoggedIn: Boolean = false,
    val isInShelf: Boolean = false,
    val shelfLoading: Boolean = false,
    val downloadTask: NovelDownloadTask? = null,
    val cachedVolumes: List<NovelCachedVolume> = emptyList(),
    val book: NovelBook? = null,
    val detailPath: String = "",
    val bookLoading: Boolean = false,
    val volumesLoading: Boolean = false,
    val bookError: String? = null,
    val volumesError: String? = null,
    val volumes: List<NovelVolume> = emptyList(),
    val selectedVolumeIds: Set<String>? = null,
    val managedVolumeIds: Set<String> = emptySet(),
    val applyingDownloads: Boolean = false,
)

internal class NovelDetailViewModel(
    private val entry: NovelEntry.Detail,
    private val repository: NovelRepository,
    private val shelf: NovelShelfRepository,
    reading: LocalReadingRepository,
    private val auth: ReadingSessionRepository,
    private val downloads: DownloadRepository,
    private val blacklist: ThemeBlacklistRepository,
    private val onShelfMembershipChanged: (String, Boolean) -> Unit = { _, _ -> }
) : ViewModel() {
    private val mutable = MutableStateFlow(NovelDetailState(detailPath = entry.path, busy = true,
        bookLoading = true, volumesLoading = true))
    val state = combine(mutable, novelBookDownloads(entry.path, repository, downloads),
        blacklist.blockedNovels, blacklist.blockedThemes) { ui, book, novels, tags ->
        ui.copy(cachedVolumes = book.cached, downloadTask = book.task,
            blockedBook = entry.path in novels, blockedThemes = tags)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, mutable.value)
    val localData = reading.snapshot
    private var sessionOwner: String? = null
    private var sessionJob: Job? = null
    private var job: Job? = null
    private var shelfJob: Job? = null
    private var downloadChangesJob: Job? = null
    private val errors = CoroutineExceptionHandler { _, error ->
        mutable.update { it.copy(busy = false, error = userFacingError(error, "小说详情加载失败")) }
    }

    fun start() {
        if (sessionJob?.isActive == true) return
        sessionJob = viewModelScope.launch(errors) {
            auth.observeNovelSession { session ->
                job?.cancel()
                shelfJob?.cancel()
                downloadChangesJob?.cancel()
                val owner = session?.owner
                sessionOwner = owner
                mutable.value = NovelDetailState(detailPath = entry.path, owner = owner, mode = session?.mode ?: mutable.value.mode,
                    isLoggedIn = auth.isLoggedInSync(), busy = owner != null, bookLoading = owner != null, volumesLoading = owner != null,
                    error = if (owner == null) "阅读会话尚未就绪" else null)
                if (owner != null) {
                    // 续读可能只补入了当前卷，详情页需要整本书的本地清单。
                    repository.awaitCachedVolumes().onFailure { if (it is CancellationException) throw it }
                    if (auth.getReadingSessionSync() == session) loadBook(entry.path, reloadInfo = true, reloadVolumes = true)
                }
            }
        }
    }

    fun clearNotice() { mutable.update { it.copy(notice = null, noticeAction = null) } }

    fun setBlocked(title: String, tag: Theme?, blocked: Boolean) {
        if (mutable.value.savingBlock) return
        mutable.update { it.copy(savingBlock = true) }
        viewModelScope.launch {
            val result = if (tag == null) blacklist.setNovelBlocked(entry.path, title, blocked)
                else blacklist.setBlocked(tag, blocked)
            mutable.update { it.copy(
                savingBlock = false,
                notice = when {
                    result.isFailure -> result.exceptionOrNull()?.message ?: "保存黑名单失败"
                    blocked -> "已屏蔽「$title」"
                    else -> "已取消屏蔽「$title」"
                },
                noticeAction = if (blocked && result.isSuccess) NovelDetailNoticeAction.UndoBlock(title, tag) else null
            ) }
        }
    }

    fun retry() {
        if (sessionJob?.isActive == true && sessionOwner != null) loadBook(entry.path, reloadInfo = true, reloadVolumes = true)
        else {
            sessionJob?.cancel()
            start()
        }
    }

    private fun current(owner: String, mode: RequestMode) =
        auth.getReadingSessionSync()?.let { it.owner == owner && it.mode == mode } == true

    fun retryBookInfo() {
        if (!mutable.value.busy) loadBook(entry.path, reloadInfo = true, reloadVolumes = false)
    }

    fun retryVolumes() {
        if (!mutable.value.busy) loadBook(entry.path, reloadInfo = false, reloadVolumes = true)
    }

    /** 本地信息先展示；联网详情和目录独立更新，离线仍能进入已下载分卷。 */
    private fun loadBook(path: String, reloadInfo: Boolean, reloadVolumes: Boolean) {
        job?.cancel()
        shelfJob?.cancel()
        val owner = sessionOwner ?: return
        val mode = mutable.value.mode
        val local = repository.cachedVolumes.value.filter {
            it.book.path == path
        }
        mutable.update {
            it.copy(
                detailPath = path,
                book = it.book.takeIf { value -> value?.path == path } ?: local.firstOrNull()?.book,
                volumes = it.volumes.takeIf { _ -> it.detailPath == path && it.volumes.isNotEmpty() }
                    ?: local.map { cached -> cached.volume }.sortedBy { volume -> volume.index },
                isInShelf = it.isInShelf && it.detailPath == path, shelfLoading = false,
                selectedVolumeIds = null, managedVolumeIds = emptySet(),
                bookLoading = reloadInfo, volumesLoading = reloadVolumes,
                bookError = if (reloadInfo) null else it.bookError,
                volumesError = if (reloadVolumes) null else it.volumesError,
                busy = true, error = null
            )
        }
        job = viewModelScope.launch(errors) {
            supervisorScope {
                if (reloadInfo) launch {
                    repository.detail(mode, owner, path).fold(
                        onSuccess = { loaded ->
                            ensureActive()
                            if (current(owner, mode)) {
                                val detail = loaded.withFallback(mutable.value.book)
                                mutable.update {
                                    it.copy(
                                        book = detail,
                                        bookLoading = false,
                                        busy = it.volumesLoading
                                    )
                                }
                                refreshShelf(detail)
                            }
                        },
                        onFailure = { error ->
                            if (error is CancellationException) throw error
                            ensureActive()
                            if (current(owner, mode)) mutable.update {
                                it.copy(
                                    bookLoading = false, busy = it.volumesLoading,
                                    bookError = userFacingError(error, "作品详情加载失败")
                                )
                            }
                        }
                    )
                }
                if (reloadVolumes) launch {
                    repository.volumes(mode, owner, path).fold(
                        onSuccess = { catalogue ->
                            ensureActive()
                            if (current(owner, mode)) mutable.update {
                                it.copy(
                                    volumes = catalogue,
                                    volumesLoading = false,
                                    busy = it.bookLoading
                                )
                            }
                        },
                        onFailure = { error ->
                            if (error is CancellationException) throw error
                            ensureActive()
                            if (current(owner, mode)) mutable.update {
                                it.copy(
                                    volumesLoading = false, busy = it.bookLoading,
                                    volumesError = userFacingError(error, "分卷目录加载失败")
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    private fun refreshShelf(book: NovelBook) {
        if (!mutable.value.isLoggedIn || book.uuid.isBlank()) return
        val owner = sessionOwner ?: return
        val mode = mutable.value.mode
        shelfJob?.cancel()
        mutable.update { it.copy(shelfLoading = true) }
        shelfJob = viewModelScope.launch(errors) {
            val result = shelf.contains(book.path)
            ensureActive()
            if (!current(owner, mode) || mutable.value.detailPath != book.path) return@launch
            result.fold(
                onSuccess = { added ->
                    mutable.update {
                        it.copy(
                            isInShelf = added,
                            shelfLoading = false
                        )
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    mutable.update {
                        it.copy(
                            shelfLoading = false,
                            notice = userFacingError(error, "书架状态加载失败")
                        )
                    }
                }
            )
        }
    }

    /** 从后台返回时同步云端状态；正在提交的收藏操作不被刷新打断。 */
    fun refreshShelfState() {
        if (shelfJob?.isActive == true) return
        mutable.value.book?.let(::refreshShelf)
    }

    fun toggleShelf() {
        val selected = mutable.value
        val book = selected.book ?: return
        val owner = sessionOwner ?: return
        if (!selected.isLoggedIn || selected.shelfLoading || book.uuid.isBlank()) return
        val session = auth.getReadingSessionSync() ?: return
        val collected = !selected.isInShelf
        mutable.update { it.copy(shelfLoading = true) }
        shelfJob = viewModelScope.launch(errors) {
            val result = if (collected) shelf.add(book.uuid, book.path) else shelf.remove(
                book.uuid,
                book.path
            )
            ensureActive()
            if (!current(
                    owner,
                    selected.mode
                ) || auth.getReadingSessionSync() != session || mutable.value.detailPath != book.path
            ) return@launch
            result.fold(
                onSuccess = {
                    onShelfMembershipChanged(book.path, collected)
                    mutable.update {
                        it.copy(
                            isInShelf = collected,
                            shelfLoading = false,
                            notice = if (collected) "已添加到书架" else "已从书架中删除",
                            noticeAction = if (collected) NovelDetailNoticeAction.OpenNovelShelf(book.path)
                                else NovelDetailNoticeAction.UndoRemoveFromShelf
                        )
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    mutable.update {
                        it.copy(
                            shelfLoading = false,
                            notice = userFacingError(error, if (collected) "添加失败，请重试" else "移除失败，请重试")
                        )
                    }
                }
            )
        }
    }

    /** 管理按钮保留已有下载；长按额外选中目标卷，后续长按仅切换该卷。 */
    fun enterDownloadManagement(volumeId: String? = null) {
        val selected = state.value
        if (selected.book == null || selected.volumes.isEmpty() || selected.applyingDownloads) return
        val managed = selected.volumes.map { it.id }.toSet()
        if (volumeId != null && volumeId !in managed) return
        if (selected.selectedVolumeIds != null) {
            volumeId?.let(::toggleVolumeSelection)
            return
        }
        val existing = novelVolumeStatuses(selected).filterValues {
            it == ChapterDownloadStatus.DOWNLOADED || it == ChapterDownloadStatus.WAITING ||
                    it == ChapterDownloadStatus.DOWNLOADING
        }.keys intersect managed
        mutable.update {
            it.copy(
                managedVolumeIds = managed,
                selectedVolumeIds = existing + listOfNotNull(volumeId)
            )
        }
    }

    fun exitDownloadManagement() {
        mutable.update { it.copy(selectedVolumeIds = null, managedVolumeIds = emptySet()) }
    }

    fun toggleVolumeSelection(id: String) {
        mutable.update {
            val selected = it.selectedVolumeIds ?: return@update it
            if (id !in it.managedVolumeIds) it else it.copy(
                selectedVolumeIds = if (id in selected) selected - id else selected + id
            )
        }
    }

    fun selectAllVolumes() {
        mutable.update {
            if (it.selectedVolumeIds == null) it
            else it.copy(selectedVolumeIds = it.managedVolumeIds)
        }
    }

    fun invertVolumeSelection() {
        mutable.update {
            if (it.selectedVolumeIds == null) it
            else it.copy(selectedVolumeIds = it.managedVolumeIds - it.selectedVolumeIds)
        }
    }

    fun clearVolumeSelection() {
        mutable.update { if (it.selectedVolumeIds == null) it else it.copy(selectedVolumeIds = emptySet()) }
    }

    /** 区间采用当前显示顺序，与漫画详情一致；排序改变不会清空勾选。 */
    fun selectVolumeRange(
        displayedIds: List<String>,
        fromFirst: Boolean,
        toEnd: Boolean,
        checked: Boolean
    ) {
        mutable.update {
            val selected = it.selectedVolumeIds ?: return@update it
            val visible = displayedIds.filter { id -> id in it.managedVolumeIds }
            val anchors = visible.indices.filter { index -> visible[index] in selected }
            if (anchors.isEmpty()) return@update it
            val start = if (fromFirst) anchors.first() else 0
            val end = if (toEnd) visible.lastIndex else anchors.last()
            val range = visible.subList(start, end + 1).toSet()
            it.copy(selectedVolumeIds = if (checked) selected + range else selected - range)
        }
    }

    /** 提示与执行读取同一份状态，按顺序取消、删除、追加，并立即退出多选。 */
    fun applyVolumeDownloadChanges() {
        val selected = state.value
        val book = selected.book ?: return
        val owner = sessionOwner ?: return
        if (selected.selectedVolumeIds == null || selected.applyingDownloads || !current(
                owner,
                selected.mode
            )
        ) return
        val changes = novelDownloadChanges(selected)
        exitDownloadManagement()
        if (changes.download.isEmpty() && changes.delete.isEmpty() && changes.cancel.isEmpty()) return
        mutable.update { it.copy(applyingDownloads = true) }
        downloadChangesJob = viewModelScope.launch(errors) {
            try {
                downloads.awaitReady().getOrThrow()
                ensureActive()
                if (!current(owner, selected.mode)) return@launch
                if (changes.cancel.isNotEmpty()) {
                    downloads.cancelNovelVolumes(selected.mode, owner, book.path, changes.cancel)
                        .fold(onSuccess = {}, onFailure = { throw it })
                }
                ensureActive()
                if (!current(owner, selected.mode)) return@launch
                if (changes.delete.isNotEmpty()) {
                    downloads.removeNovelVolumes(selected.mode, owner, book.path, changes.delete)
                        .fold(onSuccess = {}, onFailure = { throw it })
                }
                ensureActive()
                if (!current(owner, selected.mode)) return@launch
                if (changes.download.isNotEmpty()) {
                    downloads.enqueueDownload(
                        NovelDownloadTask(
                            selected.mode, owner, book,
                            selected.volumes.filter { it.id in changes.download }
                                .map { NovelDownloadItem(it) })
                    )
                }
                if (mutable.value.detailPath == book.path) mutable.update {
                    val summary = buildList {
                        if (changes.download.isNotEmpty()) add("下载 ${changes.download.size} 卷")
                        if (changes.cancel.isNotEmpty()) add("取消任务 ${changes.cancel.size} 卷")
                        if (changes.delete.isNotEmpty()) add("删除本地 ${changes.delete.size} 卷")
                    }.joinToString(" · ")
                    it.copy(
                        notice = "已应用下载更改：$summary",
                        noticeAction = if (changes.download.isNotEmpty()) NovelDetailNoticeAction.OpenDownloads(book.path) else null
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (current(owner, selected.mode)) mutable.update {
                    it.copy(notice = userFacingError(error, "下载更改未完成，请重试"))
                }
            } finally {
                if (current(
                        owner,
                        selected.mode
                    )
                ) mutable.update { it.copy(applyingDownloads = false) }
            }
        }
    }
}
