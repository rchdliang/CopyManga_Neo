package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.ChapterDownloadStatus
import com.rchdliang.copymanga_neo.domain.model.DownloadProgressInfo
import com.rchdliang.copymanga_neo.domain.model.DownloadTaskStatus
import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import com.rchdliang.copymanga_neo.domain.model.LocalReadingSession
import com.rchdliang.copymanga_neo.domain.model.NovelAnnotation
import com.rchdliang.copymanga_neo.domain.model.NovelBook
import com.rchdliang.copymanga_neo.domain.model.NovelCachedVolume
import com.rchdliang.copymanga_neo.domain.model.NovelDownloadItem
import com.rchdliang.copymanga_neo.domain.model.NovelDownloadTask
import com.rchdliang.copymanga_neo.domain.model.NovelReaderPreferences
import com.rchdliang.copymanga_neo.domain.model.NovelReadingVolume
import com.rchdliang.copymanga_neo.domain.model.NovelSection
import com.rchdliang.copymanga_neo.domain.model.NovelTag
import com.rchdliang.copymanga_neo.domain.model.NovelTextSelection
import com.rchdliang.copymanga_neo.domain.model.NovelVolume
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import com.rchdliang.copymanga_neo.domain.model.novelDownloadKey
import com.rchdliang.copymanga_neo.domain.model.safeBookTitle
import com.rchdliang.copymanga_neo.domain.model.withFallback
import com.rchdliang.copymanga_neo.domain.reading.NovelBookMatch
import com.rchdliang.copymanga_neo.domain.reading.NovelDisplayDocument
import com.rchdliang.copymanga_neo.domain.reading.NovelSearchScope
import com.rchdliang.copymanga_neo.domain.reading.searchNovelVolumes
import com.rchdliang.copymanga_neo.domain.reading.textIn
import com.rchdliang.copymanga_neo.domain.repository.DownloadRepository
import com.rchdliang.copymanga_neo.domain.repository.LocalReadingRepository
import com.rchdliang.copymanga_neo.domain.repository.NetworkSettingsRepository
import com.rchdliang.copymanga_neo.domain.repository.NovelAnnotationRepository
import com.rchdliang.copymanga_neo.domain.repository.NovelReaderPreferencesRepository
import com.rchdliang.copymanga_neo.domain.repository.NovelRepository
import com.rchdliang.copymanga_neo.domain.repository.ReadingProgressRepository
import com.rchdliang.copymanga_neo.domain.repository.ReadingSessionRepository
import com.rchdliang.copymanga_neo.domain.repository.ShelfReadingRepository
import com.rchdliang.copymanga_neo.domain.text.TraditionalChineseConverter
import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiLog as Log
import com.rchdliang.copymanga_neo.multiplatform.ui.components.userFacingError
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface NovelReaderNoticeAction {
    data class OpenDownloads(val path: String) : NovelReaderNoticeAction
    data class UndoDeleteAnnotation(val annotation: NovelAnnotation) : NovelReaderNoticeAction
    data class UndoDeleteBookmark(val record: LocalReadingRecord) : NovelReaderNoticeAction
}

internal data class NovelReaderState(
    val owner: String? = null,
    val mode: RequestMode = RequestMode.WEB,
    val busy: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val noticeAction: NovelReaderNoticeAction? = null,
    val caching: Boolean = false,
    val cachingBookText: Boolean = false,
    val cachingTextVolumeId: String? = null,
    val cacheIndexReady: Boolean = false,
    val refreshing: Boolean = false,
    val refreshFailed: Boolean = false,
    val downloadInfo: DownloadProgressInfo? = null,
    val downloadTask: NovelDownloadTask? = null,
    val cachedVolumes: List<NovelCachedVolume> = emptyList(),
    val book: NovelBook? = null,
    val detailPath: String = "",
    val volumesLoading: Boolean = false,
    val volumesError: String? = null,
    val volumes: List<NovelVolume> = emptyList(),
    val reader: NovelReadingVolume? = null,
    val restore: LocalReadingRecord? = null,
    val anchorRevision: Int = 0
)

internal data class NovelReaderSeed(val owner: String?, val mode: RequestMode, val book: NovelBook?, val volumes: List<NovelVolume>)

internal class NovelReaderViewModel(
    private val entry: NovelEntry.Reader,
    private val repository: NovelRepository,
    private val reading: LocalReadingRepository,
    private val progress: ReadingProgressRepository,
    private val network: NetworkSettingsRepository,
    private val auth: ReadingSessionRepository,
    private val downloads: DownloadRepository,
    private val readerSettings: NovelReaderPreferencesRepository,
    private val annotationStore: NovelAnnotationRepository,
    private val shelfReading: ShelfReadingRepository,
    private val savedState: SavedStateHandle,
    seed: NovelReaderSeed? = null
) : ViewModel() {
    private val mutable = MutableStateFlow(run {
        val session = auth.getReadingSessionSync()
        val mode = network.settings.value.requestMode
        val matching = seed?.takeIf { it.owner != null && it.owner == session?.owner && it.mode == mode }
        NovelReaderState(detailPath = entry.path, busy = true, mode = mode, owner = matching?.owner,
            book = matching?.book, volumes = matching?.volumes.orEmpty())
    })
    private val downloadKey = novelDownloadKey(entry.path)
    val state = combine(mutable, novelBookDownloads(entry.path, repository, downloads),
        downloads.getDownloadProgress().map { it[downloadKey] }.distinctUntilChanged()
    ) { ui, book, progress ->
        val downloading = progress?.status in setOf(
            DownloadTaskStatus.WAITING, DownloadTaskStatus.WAITING_FOR_WIFI,
            DownloadTaskStatus.REQUESTING_PAGE, DownloadTaskStatus.DOWNLOADING
        )
        ui.copy(cachedVolumes = book.cached, downloadTask = book.task, downloadInfo = progress,
            caching = downloading && book.task?.volumes?.any {
                it.volume.id == ui.reader?.volume?.id && it.status != ChapterDownloadStatus.DOWNLOADED
            } == true)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, mutable.value)
    val localData = reading.snapshot
    val annotations = annotationStore.annotations.catch { error ->
        if (error is CancellationException) throw error
        Log.e("NovelReader", "标注读取失败", error)
        mutable.update { it.copy(notice = "标注暂时无法读取") }
        emit(emptyList())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val mutableReaderPreferences = MutableStateFlow(NovelReaderPreferences())
    val readerPreferences = mutableReaderPreferences.asStateFlow()
    private val readerPreferenceWrites = Channel<NovelReaderPreferences>(Channel.CONFLATED)
    private var readerPreferencesEdited = false

    fun updateReaderPreferences(value: NovelReaderPreferences) {
        readerPreferencesEdited = true
        val normalized = value.normalized()
        mutableReaderPreferences.value = normalized
        readerPreferenceWrites.trySend(normalized)
    }

    private val mutableReaderSearch = MutableStateFlow(NovelReaderSearchUiState())
    val readerSearch = mutableReaderSearch.asStateFlow()
    private var readerSearchJob: Job? = null
    private var readerSearchGeneration = 0
    private var readerDisplay: NovelDisplayDocument? = null
    private var displayVolumeId: String? = null
    private var searchConverter: TraditionalChineseConverter? = null

    internal fun setReaderDisplay(volumeId: String?, display: NovelDisplayDocument?) {
        if (display === readerDisplay) return
        val refreshed = displayVolumeId == volumeId && readerDisplay != null
        readerDisplay = display
        displayVolumeId = volumeId
        val search = mutableReaderSearch.value
        if (display != null && search.query.isNotBlank() && (refreshed || searchConverter !== display.converter)) {
            if (search.visible) searchReader(search.query, search.scope, restart = true)
            else endReaderSearch()
        }
    }

    private data class ReaderSearchKey(val path: String)

    private var readerSearchKey: ReaderSearchKey? = null
    private var bookTextCacheJob: Job? = null

    private var job: Job? = null
    private var cacheJob: Job? = null
    private var metadataJob: Job? = null
    private var readerVolumesJob: Job? = null
    private data class VolumeRequest(
        val owner: String, val id: String, val target: LocalReadingRecord?,
        val searchHit: NovelBookMatch?, val searchQuery: String, val converter: TraditionalChineseConverter?,
        val annotation: NovelAnnotation?
    )
    private var requestedVolume: VolumeRequest? = null
    private data class BookmarkChange(val record: LocalReadingRecord, val present: Boolean)
    private var pendingBookmark: BookmarkChange? = null
    private var bookmarkJob: Job? = null

    private var sessionJob: Job? = null
    private var sessionOwner: String? = null
    private var lastPosition: LocalReadingRecord? = null
    private val errors = CoroutineExceptionHandler { _, e ->
        mutable.update {
            it.copy(
                busy = false,
                caching = false,
                refreshing = false,
                error = userFacingError(e, "小说请求失败")
            )
        }
    }

    init {
        viewModelScope.launch(errors) {
            val saved = readerSettings.settings.first()
            if (!readerPreferencesEdited) mutableReaderPreferences.value = saved
            for (value in readerPreferenceWrites) {
                readerSettings.update(value).fold(
                    onSuccess = {},
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        mutable.update { it.copy(notice = userFacingError(error, "阅读设置保存失败")) }
                    }
                )
            }
        }
        viewModelScope.launch {
            reading.error.collect { error ->
                if (error != null) mutable.update {
                    it.copy(
                        notice = error
                    )
                }
            }
        }
        viewModelScope.launch(errors) {
            repository.cachedVolumes.collect { cached ->
                val selected = mutable.value
                val reader = selected.reader ?: return@collect
                val owner = selected.owner ?: return@collect
                if (reader.offlineReady || !cached.any {
                        it.book.path == reader.book.path &&
                                it.volume.id == reader.volume.id && it.offlineReady
                    }) return@collect
                repository.readVolume(selected.mode, owner, reader.book.path, reader.volume.id)
                    .fold(
                        onSuccess = { updated ->
                            this@launch.ensureActive()
                            if (current(owner, selected.mode)) mutable.update {
                                if (it.reader?.book?.path == reader.book.path && it.reader.volume.id == reader.volume.id)
                                    it.copy(
                                        reader = updated.copy(
                                            book = updated.book.withFallback(
                                                reader.book
                                            )
                                        )
                                    ) else it
                            }
                        },
                        onFailure = { if (it is CancellationException) throw it }
                    )
            }
        }
    }

    fun start() {
        if (sessionJob?.isActive == true) return
        sessionJob = viewModelScope.launch(errors) {
            auth.observeNovelSession { session ->
                val previous = currentPosition()
                val request = requestedVolume
                cancelReaderSearch(clear = true)
                bookTextCacheJob?.cancel()
                job?.cancel()
                cacheJob?.cancel()
                metadataJob?.cancel()
                readerVolumesJob?.cancel()
                bookmarkJob?.cancel()
                pendingBookmark = null
                lastPosition = null
                val owner = session?.owner
                val mode = session?.mode ?: network.settings.value.requestMode
                sessionOwner = owner
                mutable.update {
                    val sameOwner = owner != null && it.owner == owner && it.mode == mode
                    NovelReaderState(detailPath = entry.path, owner = owner, mode = mode,
                        book = it.book.takeIf { sameOwner }, volumes = if (sameOwner) it.volumes else emptyList(),
                        busy = owner != null, error = if (owner == null) "阅读会话尚未就绪" else null)
                }
                if (owner == null) return@observeNovelSession
                progress.awaitReady(owner)
                if (auth.getReadingSessionSync() != session) return@observeNovelSession
                if (request != null && request.owner == owner) {
                    openVolume(request)
                    return@observeNovelSession
                }
                requestedVolume = null
                val restoredVolume = savedState.get<String>("volume")?.takeIf { savedState.get<String>("owner") == owner }
                if (restoredVolume == null && entry.record != null && entry.record.owner != owner) {
                    mutable.update { it.copy(busy = false, error = "请先切换到这条记录所属账号") }
                    return@observeNovelSession
                }
                val id = restoredVolume ?: entry.volumeId
                val anchor = when {
                    previous != null && previous.owner == owner && previous.chapter == id -> previous
                    restoredVolume != null -> restoredPosition(owner, id)
                    else -> entry.record?.takeIf { it.owner == owner && it.chapter == id }
                }
                openVolume(entry.path, id, anchor)
            }
        }
    }

    private fun rememberPosition(owner: String, id: String, record: LocalReadingRecord?) {
        savedState["owner"] = owner
        savedState["volume"] = id
        savedState["line"] = record?.line
        savedState["character"] = record?.character
        savedState["section"] = record?.section
        savedState["fraction"] = record?.fraction
        savedState["completed"] = record?.completed
    }

    private fun restoredPosition(owner: String, id: String): LocalReadingRecord? {
        val persisted = reading.position(owner, "novel", entry.path, id)
        val line = savedState.get<Int>("line") ?: return persisted
        return (persisted ?: LocalReadingRecord(owner, "novel", entry.path, id, id)).copy(
            line = line, character = savedState["character"] ?: 0,
            section = savedState["section"] ?: "", fraction = savedState["fraction"] ?: 0.0,
            completed = savedState["completed"] ?: false)
    }

    fun openVolume(
        path: String,
        id: String,
        target: LocalReadingRecord? = null,
        searchHit: NovelBookMatch? = null,
        annotation: NovelAnnotation? = null
    ) {
        require(path == entry.path)
        val owner = sessionOwner ?: return
        openVolume(VolumeRequest(owner, id, target, searchHit, mutableReaderSearch.value.query, searchConverter, annotation))
    }

    private fun openVolume(request: VolumeRequest) {
        val (owner, id, target, searchHit, searchQuery, converter, annotation) = request
        val path = entry.path
        cancelReaderSearch(clear = searchHit == null)
        if (searchHit != null) mutableReaderSearch.update {
            it.copy(
                selected = searchHit,
                visible = false
            )
        }
        job?.cancel(); cacheJob?.cancel(); metadataJob?.cancel(); readerVolumesJob?.cancel()
        val mode = mutable.value.mode
        pendingBookmark = null
        val session =
            auth.getReadingSessionSync()?.takeIf { it.owner == owner && it.mode == mode } ?: return
        requestedVolume = request
        mutable.update {
            it.copy(
                busy = true, reader = null,
                refreshing = false, refreshFailed = false, error = null
            )
        }
        job = viewModelScope.launch(errors) {
            val savedPreferences = readerSettings.settings.first()
            if (!readerPreferencesEdited) mutableReaderPreferences.value = savedPreferences
            val ready = progress.awaitReady(owner)
            ready.error?.let { message -> mutable.update { it.copy(notice = message) } }
            repository.readVolume(mode, owner, path, id).fold(
                onSuccess = { volume ->
                    val staleHit = searchHit != null && !NovelDisplayDocument(volume.document, converter)
                        .matches(searchHit.match, searchQuery)
                    if (staleHit) endReaderSearch()
                    val staleAnnotation = annotation != null && volume.document.textIn(annotation.range) != annotation.text
                    val saved = target?.takeUnless { staleHit || staleAnnotation } ?: reading.position(owner, "novel", path, id)
                    val savedBook = saved?.let {
                        NovelBook(
                            path, safeBookTitle(path, it.title), it.cover,
                            it.authors.takeIf(String::isNotBlank)
                                ?.let { names -> listOf(NovelTag(names, "")) }.orEmpty()
                        )
                    }
                    val book = volume.book.withFallback(mutable.value.book).withFallback(savedBook)
                    ensureActive()
                    if (!current(
                            owner,
                            mode
                        ) || auth.getReadingSessionSync() != session
                    ) return@fold
                    lastPosition = saved?.copy(title = safeBookTitle(path, book.name, saved.title))
                    requestedVolume = null
                    rememberPosition(owner, id, lastPosition)
                    // 正文成功后立即展示，展示资料不得阻塞离线阅读。
                    mutable.update {
                        it.copy(
                            reader = volume.copy(book = book), busy = false,
                            restore = saved, anchorRevision = it.anchorRevision + 1,
                            notice = when {
                                staleHit -> "正文已变化，请重新搜索"
                                staleAnnotation -> "正文已变化，请用搜索重新定位标注"
                                else -> it.notice
                            }
                        )
                    }
                    if (book.cover.isBlank() || book.authors.isEmpty()) {
                        refreshReaderMetadata(session, path, id)
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    ensureActive()
                    if (current(
                            owner,
                            mode
                        ) && auth.getReadingSessionSync() == session
                    ) mutable.update {
                        it.copy(busy = false, error = userFacingError(error, "正文加载失败"))
                    }
                }
            )
        }
    }

    /** 独立且可取消的展示资料补全；会话代数、作品与分卷须同时匹配。 */
    private fun refreshReaderMetadata(
        session: LocalReadingSession,
        path: String,
        volumeId: String
    ) {
        val owner = session.owner ?: return
        metadataJob?.cancel()
        metadataJob = viewModelScope.launch(errors) {
            repository.detail(session.mode, owner, path).fold(
                onSuccess = { book ->
                    ensureActive()
                    if (auth.getReadingSessionSync() != session || !current(
                            owner,
                            session.mode
                        )
                    ) return@fold
                    mutable.update {
                        val reader = it.reader
                        if (reader?.book?.path == path &&
                            reader.volume.id == volumeId && it.owner == owner && it.mode == session.mode
                        ) it.copy(reader = reader.copy(book = book.withFallback(reader.book))) else it
                    }
                },
                // 正文已经可读，资料补全失败不覆盖阅读状态或显示全页错误。
                onFailure = { if (it is CancellationException) throw it }
            )
        }
    }

    fun position(section: String, line: Int, character: Int, fraction: Double, completed: Boolean) {
        val volume = mutable.value.reader ?: return
        val owner = sessionOwner?.takeIf { it == progress.currentOwner } ?: return
        if (network.settings.value.requestMode != mutable.value.mode || auth.getReadingSessionSync()?.owner != owner) return
        val r = LocalReadingRecord(
            owner,
            "novel",
            volume.book.path,
            volume.volume.id,
            volume.volume.name,
            group = mutable.value.mode.name,
            title = safeBookTitle(volume.book.path, volume.book.name),
            cover = volume.book.cover,
            authors = volume.book.authors.joinToString(" / ") { it.name },
            section = section,
            line = line,
            character = character,
            fraction = fraction,
            completed = completed
        )
        lastPosition = r
        rememberPosition(owner, r.chapter, r)
        reading.record(r)
        auth.getReadingSessionSync()?.let { shelfReading.record(it, r) }
    }

    suspend fun volumeChapters(id: String): Result<List<NovelSection>> {
        val session = auth.getReadingSessionSync()
        val owner = session?.owner
        if (owner == null || !current(owner, session.mode)) return Result.failure(IllegalStateException("阅读会话已改变"))
        return readBookText(session, id).map { it.directoryChapters() }
    }

    fun openDirectorySection(volume: NovelVolume, section: NovelSection) {
        val selected = mutable.value
        val owner = selected.owner ?: return
        val book = selected.reader?.book ?: return
        if (!current(owner, selected.mode)) return
        val target = LocalReadingRecord(owner, "novel", book.path, volume.id, volume.name,
            group = selected.mode.name, title = book.name, cover = book.cover, section = section.key, line = section.start)
        openVolume(book.path, volume.id, target)
    }

    /** 历史入口缺少详情目录时按需补齐，不阻塞已经打开的正文。 */
    fun loadReaderVolumes() {
        val selected = mutable.value
        if (selected.reader == null || readerVolumesJob?.isActive == true) return
        if (selected.cacheIndexReady && selected.volumes.isNotEmpty() && selected.volumesError == null) return
        val session = auth.getReadingSessionSync() ?: return
        val owner = session.owner ?: return
        if (!current(owner, selected.mode)) return
        mutable.update { it.copy(volumesLoading = true, volumesError = null) }
        readerVolumesJob = viewModelScope.launch {
            try {
                loadTextCacheIndex()
                val volumes = selected.volumes.ifEmpty {
                    repository.volumes(session.mode, owner, entry.path).getOrThrow()
                }
                ensureActive()
                if (auth.getReadingSessionSync() == session) mutable.update {
                    it.copy(volumes = volumes, volumesLoading = false)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (auth.getReadingSessionSync() == session) mutable.update {
                    it.copy(volumesLoading = false, volumesError = userFacingError(error, "分卷目录暂时无法加载"))
                }
            }
        }
    }

    private suspend fun loadTextCacheIndex() {
        repository.awaitCachedVolumes().getOrThrow()
        currentCoroutineContext().ensureActive()
        mutable.update { it.copy(cacheIndexReady = true) }
    }

    private suspend fun bookTextVolumes(session: LocalReadingSession, currentVolume: NovelVolume): List<NovelVolume> {
        val selected = mutable.value
        val known = selected.volumes.takeIf { it.isNotEmpty() && selected.volumesError == null }
        val catalogue = known ?: repository.volumes(session.mode, requireNotNull(session.owner), entry.path, guestOnly = true)
            .getOrThrow().also { volumes ->
                currentCoroutineContext().ensureActive()
                check(auth.getReadingSessionSync() == session)
                require(volumes.isNotEmpty()) { "暂时无法获取全书分卷目录" }
                mutable.update { it.copy(volumes = volumes, volumesError = null) }
            }
        return (catalogue + currentVolume).distinctBy { it.id }
    }

    private suspend fun missingBookText(volumes: List<NovelVolume>): List<NovelVolume> {
        loadTextCacheIndex()
        val cached = repository.cachedVolumes.value.filter { it.book.path == entry.path }.mapTo(hashSetOf()) { it.volume.id }
        return volumes.filterNot { it.id in cached }
    }

    suspend fun isBookTextCached(): Boolean? {
        val reader = mutable.value.reader ?: return null
        val session = auth.getReadingSessionSync() ?: return null
        return try {
            val missing = missingBookText(bookTextVolumes(session, reader.volume))
            missing.isEmpty().takeIf { auth.getReadingSessionSync() == session }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            if (auth.getReadingSessionSync() == session) mutable.update {
                it.copy(notice = userFacingError(error, "无法检查全书缓存，请重试"))
            }
            null
        }
    }

    private suspend fun readBookText(session: LocalReadingSession, id: String) =
        repository.readVolume(session.mode, requireNotNull(session.owner), entry.path, id, guestOnly = true)

    fun cacheBookText() {
        if (bookTextCacheJob?.isActive == true) return
        val selected = mutable.value
        val reader = selected.reader ?: return
        val session = auth.getReadingSessionSync() ?: return
        if (selected.owner != session.owner || selected.mode != session.mode) return
        mutable.update { it.copy(cachingBookText = true) }
        bookTextCacheJob = viewModelScope.launch {
            val notice = try {
                val volumes = bookTextVolumes(session, reader.volume)
                val missing = missingBookText(volumes)
                if (missing.isEmpty()) return@launch
                var cached = volumes.size - missing.size
                for (volume in missing) {
                    ensureActive()
                    if (auth.getReadingSessionSync() != session) return@launch
                    mutable.update { it.copy(cachingTextVolumeId = volume.id) }
                    val result = readBookText(session, volume.id)
                    val failure = result.exceptionOrNull()
                    if (failure is CancellationException) throw failure
                    if (result.isSuccess) cached++
                }
                if (cached == volumes.size) "已缓存全书正文，共 ${volumes.size} 卷"
                else "已缓存 $cached / ${volumes.size} 卷，其余分卷可重试"
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                userFacingError(error, "暂时无法缓存全书正文")
            } finally {
                if (auth.getReadingSessionSync() == session) mutable.update { it.copy(cachingBookText = false, cachingTextVolumeId = null) }
            }
            ensureActive()
            if (auth.getReadingSessionSync() == session) mutable.update { it.copy(notice = notice) }
        }
    }

    /** 搜索会话独立于阅读会话；取消、切换账号或作品时阻止迟到结果覆盖当前界面。 */
    fun cancelReaderSearch(clear: Boolean = false) {
        readerSearchGeneration++
        readerSearchJob?.cancel()
        readerSearchJob = null
        if (clear) {
            mutableReaderSearch.value = NovelReaderSearchUiState()
            searchConverter = null
            readerSearchKey = null
        } else mutableReaderSearch.update { it.copy(running = false) }
    }

    fun openReaderSearch(query: String? = null) {
        if (mutable.value.reader == null) return
        if (query != null) searchReader(query, mutableReaderSearch.value.scope)
        else mutableReaderSearch.update { it.copy(visible = true) }
    }

    fun closeReaderSearch() {
        cancelReaderSearch()
        mutableReaderSearch.update { it.copy(visible = false) }
    }

    fun endReaderSearch() {
        cancelReaderSearch(clear = true)
    }

    fun searchReader(query: String, scope: NovelSearchScope) = searchReader(query, scope, restart = false)

    private fun searchReader(query: String, scope: NovelSearchScope, restart: Boolean) {
        val selected = mutable.value
        val reader = selected.reader ?: return
        val owner = sessionOwner ?: return
        val session = auth.getReadingSessionSync() ?: return
        if (!current(owner, selected.mode)) return
        val activeSearch = mutableReaderSearch.value
        if (!restart && activeSearch.running && activeSearch.bookPath == reader.book.path &&
            activeSearch.query == query.trim() && activeSearch.scope == scope
        ) {
            mutableReaderSearch.update { it.copy(visible = true) }
            return
        }
        cancelReaderSearch()
        val generation = readerSearchGeneration
        val key = ReaderSearchKey(reader.book.path)
        readerSearchKey = key
        val normalized = query.trim()
        val display = readerDisplay?.takeIf { it.source === reader.document } ?: NovelDisplayDocument(reader.document)
        searchConverter = display.converter
        mutableReaderSearch.value = NovelReaderSearchUiState(
            bookPath = reader.book.path, query = normalized, scope = scope, visible = true,
            running = normalized.isNotBlank()
        )
        if (normalized.isBlank()) {
            if (scope == NovelSearchScope.BOOK && activeSearch.scope != scope) cacheBookText()
            return
        }
        fun valid() =
            generation == readerSearchGeneration && auth.getReadingSessionSync() == session &&
                    current(
                        owner,
                        selected.mode
                    ) && mutable.value.reader?.book?.path == reader.book.path &&
                    mutable.value.reader?.volume?.id == reader.volume.id
        readerSearchJob = viewModelScope.launch(errors) {
            try {
                val volumes = if (scope == NovelSearchScope.VOLUME) listOf(reader.volume)
                    else bookTextVolumes(session, reader.volume)
                ensureActive()
                if (!valid()) return@launch
                val result = searchNovelVolumes(
                    normalized, reader, volumes,
                    currentDisplay = display,
                    load = { volume -> readBookText(session, volume.id) },
                    onProgress = { progress ->
                        if (valid()) mutableReaderSearch.update { it.copy(progress = progress) }
                    }
                )
                ensureActive()
                if (valid()) mutableReaderSearch.update {
                    it.copy(
                        progress = result,
                        running = false
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("NovelReaderSearch", "正文搜索失败", error)
                if (valid()) mutableReaderSearch.update {
                    it.copy(
                        running = false,
                        progress = it.progress.copy(error = userFacingError(error, "暂时无法完成搜索"))
                    )
                }
            }
        }
    }

    fun openReaderSearchMatch(hit: NovelBookMatch) {
        val search = mutableReaderSearch.value
        val key = readerSearchKey ?: return
        val selected = mutable.value
        val reader = selected.reader ?: return
        val owner = sessionOwner ?: return
        if (key.path != reader.book.path || !current(owner, selected.mode) ||
            reader.book.path != search.bookPath || search.progress.matches.none { it.key == hit.key }
        ) return
        val display = readerDisplay?.takeIf { it.source === reader.document }
            ?: NovelDisplayDocument(reader.document, searchConverter)
        if (hit.volumeId == reader.volume.id && !display.matches(hit.match, search.query)) {
            mutable.update { it.copy(notice = "正文已变化，请重新搜索") }
            return
        }
        val target = LocalReadingRecord(
            owner, "novel", reader.book.path, hit.volumeId, hit.volumeName,
            group = selected.mode.name, title = reader.book.name, cover = reader.book.cover,
            line = hit.match.range.startLine, character = hit.match.range.startCharacter
        )
        if (hit.volumeId == reader.volume.id) {
            cancelReaderSearch()
            mutableReaderSearch.update { it.copy(selected = hit, visible = false) }
            jumpToBookmark(target)
        } else openVolume(reader.book.path, hit.volumeId, target, searchHit = hit)
    }

    fun moveReaderSearchMatch(delta: Int) {
        val search = mutableReaderSearch.value
        val matches = search.progress.matches
        val index = matches.indexOfFirst { it.key == search.selected?.key }
        matches.getOrNull(if (index < 0) 0 else index + delta)?.let(::openReaderSearchMatch)
    }

    fun currentPosition() = lastPosition ?: mutable.value.restore

    fun addAnnotation(
        selection: NovelTextSelection,
        style: String,
        note: String,
        onDone: (Boolean) -> Unit
    ) {
        val selected = mutable.value
        val volume = selected.reader
        val owner = sessionOwner
        if (volume == null || owner == null || !current(owner, selected.mode)) {
            onDone(false)
            return
        }
        if (volume.document.textIn(selection.range) != selection.text) {
            mutable.update { it.copy(notice = "正文已变化，请重新选择文字") }
            onDone(false)
            return
        }
        writeAnnotation(
            NovelAnnotation(
                Uuid.random().toString(), owner, selected.mode.name, volume.book.path,
                volume.volume.id, volume.volume.name, selection.text, selection.range,
                style = style, note = note
            ), onDone
        )
    }

    fun updateAnnotation(annotation: NovelAnnotation, onDone: (Boolean) -> Unit) {
        if (annotation.owner != sessionOwner ||
            !current(annotation.owner, mutable.value.mode)
        ) {
            onDone(false)
            return
        }
        writeAnnotation(annotation.copy(updatedAt = Clock.System.now().toEpochMilliseconds()), onDone)
    }

    private fun writeAnnotation(annotation: NovelAnnotation, onDone: (Boolean) -> Unit) {
        viewModelScope.launch(errors) {
            annotationStore.save(annotation).fold(
                onSuccess = {
                    if (current(
                            annotation.owner,
                            mutable.value.mode
                        )
                    )
                        mutable.update { it.copy(notice = "标注已保存") }
                    onDone(true)
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    Log.w("NovelReader", "标注保存失败", error)
                    if (annotation.owner == sessionOwner)
                        mutable.update { it.copy(notice = "标注保存失败，请重试") }
                    onDone(false)
                }
            )
        }
    }

    fun removeAnnotation(annotation: NovelAnnotation) {
        if (annotation.owner != sessionOwner ||
            !current(annotation.owner, mutable.value.mode)
        ) return
        viewModelScope.launch(errors) {
            annotationStore.remove(annotation).fold(
                onSuccess = {
                    if (annotation.owner == sessionOwner)
                        mutable.update {
                            it.copy(
                                notice = "标注已删除",
                                noticeAction = NovelReaderNoticeAction.UndoDeleteAnnotation(annotation)
                            )
                        }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    if (annotation.owner == sessionOwner)
                        mutable.update { it.copy(notice = "标注删除失败，请重试") }
                }
            )
        }
    }

    fun restoreAnnotation(annotation: NovelAnnotation) {
        if (annotation.owner != sessionOwner ||
            !current(annotation.owner, mutable.value.mode)
        ) return
        writeAnnotation(annotation) {}
    }

    fun jumpToAnnotation(annotation: NovelAnnotation) {
        if (annotation.owner != sessionOwner) return
        val volume = mutable.value.reader
        if (volume?.book?.path == annotation.path && volume.volume.id == annotation.volume &&
            volume.document.textIn(annotation.range) != annotation.text
        ) {
            mutable.update { it.copy(notice = "正文已变化，请用搜索重新定位标注") }
            return
        }
        val record = LocalReadingRecord(
                annotation.owner,
                "novel",
                annotation.path,
                annotation.volume,
                annotation.volumeName,
                group = annotation.mode,
                line = annotation.range.startLine,
                character = annotation.range.startCharacter
        )
        if (volume?.volume?.id == annotation.volume) jumpToBookmark(record)
        else openVolume(annotation.path, annotation.volume, record, annotation = annotation)
    }

    /** 同卷书签只更新恢复锚点，避免重新下载正文或闪过加载页。 */
    fun jumpToBookmark(record: LocalReadingRecord) {
        val selected = mutable.value
        val owner = sessionOwner ?: return
        if (record.owner != owner || record.kind != "novel" || !current(
                owner,
                selected.mode
            )
        ) return
        if (selected.reader?.book?.path == record.path && selected.reader.volume.id == record.chapter) {
            lastPosition = record
            rememberPosition(owner, record.chapter, record)
            mutable.update { it.copy(restore = record, anchorRevision = it.anchorRevision + 1) }
        } else openVolume(record.path, record.chapter, record)
    }

    fun removeBookmark(record: LocalReadingRecord) {
        val owner = sessionOwner ?: return
        if (record.owner != owner || !current(owner, mutable.value.mode)) return
        viewModelScope.launch(errors) {
            reading.removeBookmark(record).fold(
                onSuccess = {
                    mutable.update {
                        it.copy(
                            notice = "书签已删除",
                            noticeAction = NovelReaderNoticeAction.UndoDeleteBookmark(record)
                        )
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    mutable.update { it.copy(notice = userFacingError(error, "书签删除失败")) }
                }
            )
        }
    }

    fun restoreBookmark(record: LocalReadingRecord) {
        if (record.owner != sessionOwner || !current(record.owner, mutable.value.mode)) return
        saveBookmark(BookmarkChange(record, present = true))
    }

    fun flushPosition() = reading.flushAsync()

    fun bookmark() {
        val record = lastPosition ?: return
        if (bookmarkJob?.isActive == true || !current(record.owner, mutable.value.mode)) return
        val present = reading.snapshot.value.bookmarks.any { it.sameBookmarkPosition(record) }
        saveBookmark(BookmarkChange(record, !present))
    }

    private fun saveBookmark(change: BookmarkChange) {
        if (bookmarkJob?.isActive == true || !current(change.record.owner, mutable.value.mode)) return
        pendingBookmark = null
        mutable.update { it.copy(error = null, refreshFailed = false) }
        bookmarkJob = viewModelScope.launch(errors) {
            reading.setBookmark(change.record, change.present).fold(
                onSuccess = {
                    pendingBookmark = null
                    mutable.update { it.copy(notice = "书签已更新") }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    val message = userFacingError(error, "书签保存失败")
                    if (!current(change.record.owner, mutable.value.mode)) return@fold
                    if (mutable.value.reader?.volume?.id == change.record.chapter) {
                        pendingBookmark = change
                        mutable.update { it.copy(error = message, refreshFailed = false) }
                    } else mutable.update { it.copy(notice = message) }
                }
            )
        }
    }

    /** 阅读器与详情共用持久下载任务，离开页面不会中断下载。 */
    fun cache() {
        val selected = state.value
        if (selected.refreshing) return
        val volume = selected.reader ?: return
        val included =
            selected.downloadTask?.volumes?.any { it.volume.id == volume.volume.id } == true
        when (selected.downloadInfo?.status.takeIf { included }) {
            DownloadTaskStatus.PAUSED, DownloadTaskStatus.PAUSED_BY_RISK, DownloadTaskStatus.ERROR -> resumeDownloads()
            DownloadTaskStatus.WAITING, DownloadTaskStatus.WAITING_FOR_WIFI,
            DownloadTaskStatus.REQUESTING_PAGE, DownloadTaskStatus.DOWNLOADING -> pauseDownloads()

            else -> enqueueVolumes(volume.book, listOf(volume.volume))
        }
    }

    fun refreshVolume() {
        if (mutable.value.refreshing) return
        val previous = mutable.value.reader ?: return
        val owner = sessionOwner ?: return
        val mode = mutable.value.mode
        cacheJob?.cancel()
        pendingBookmark = null
        mutable.update { it.copy(refreshing = true, refreshFailed = false, error = null) }
        cacheJob = viewModelScope.launch(errors) {
            repository.readVolume(
                mode,
                owner,
                previous.book.path,
                previous.volume.id,
                refresh = true
            ).fold(
                onSuccess = { updated ->
                    ensureActive()
                    if (!current(owner, mode)) return@fold
                    val saved = currentPosition()?.let { old ->
                        val line = updated.document.clampLine(old.line)
                        old.copy(
                            line = line,
                            character = updated.document.clampCharacter(line, old.character),
                            section = old.section.takeIf { key -> updated.sections.any { it.key == key } }
                                .orEmpty()
                        )
                    }
                    lastPosition = saved
                    rememberPosition(owner, previous.volume.id, saved)
                    mutable.update {
                        it.copy(
                            reader = updated.copy(book = updated.book.withFallback(previous.book)),
                            refreshing = false,
                            restore = saved,
                            anchorRevision = it.anchorRevision + 1,
                            notice = "已检查官方正文和目录；阅读位置已恢复"
                        )
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    ensureActive()
                    if (!current(owner, mode)) return@fold
                    pendingBookmark = null
                    mutable.update {
                        it.copy(
                            refreshing = false, refreshFailed = true,
                            error = "检查更新失败，原缓存仍可阅读：${userFacingError(error, "请重试")}"
                        )
                    }
                }
            )
        }
    }

    fun deleteCache() {
        val volume = mutable.value.reader ?: return
        removeDownloadedVolumes(setOf(volume.volume.id))
    }

    fun pauseDownloads() {
        currentDownloadKey()?.let(downloads::pauseDownload)
    }

    fun resumeDownloads() {
        currentDownloadKey()?.let(downloads::resumeDownload)
    }

    fun removeDownloadedVolumes(ids: Set<String>) {
        if (ids.isEmpty()) return
        val selected = mutable.value
        val owner = sessionOwner ?: return
        val path = selected.reader?.book?.path ?: selected.detailPath
        viewModelScope.launch(errors) {
            downloads.removeNovelVolumes(selected.mode, owner, path, ids).fold(
                onSuccess = {
                    ensureActive()
                    if (current(owner, selected.mode)) mutable.update {
                        it.copy(
                            reader = it.reader?.let { reader ->
                                if (reader.book.path == path && reader.volume.id in ids)
                                    reader.copy(
                                        cachedImages = emptyMap(),
                                        offlineReady = false
                                    ) else reader
                            },
                            notice = "已删除 ${ids.size} 卷下载，阅读记录和书签保留"
                        )
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    if (current(owner, selected.mode)) mutable.update {
                        it.copy(notice = userFacingError(error, "删除下载失败"))
                    }
                }
            )
        }
    }

    private fun currentDownloadKey(): String? {
        val selected = mutable.value
        val owner = sessionOwner ?: return null
        val path = selected.reader?.book?.path ?: selected.detailPath
        return path.takeIf(String::isNotBlank)?.let { novelDownloadKey(selected.mode, owner, it) }
    }

    private fun enqueueVolumes(book: NovelBook, volumes: List<NovelVolume>) {
        val owner = sessionOwner ?: return
        val mode = mutable.value.mode
        if (volumes.isEmpty() || !current(owner, mode)) return
        viewModelScope.launch(errors) {
            downloads.awaitReady().getOrThrow()
            ensureActive()
            if (!current(owner, mode)) return@launch
            downloads.enqueueDownload(
                NovelDownloadTask(
                    mode,
                    owner,
                    book,
                    volumes.map { NovelDownloadItem(it) })
            )
            mutable.update {
                it.copy(
                    notice = "已加入下载队列",
                    noticeAction = NovelReaderNoticeAction.OpenDownloads(book.path)
                )
            }
        }
    }

    fun retry() {
        if (sessionJob?.isActive != true || sessionOwner == null || (requestedVolume == null && mutable.value.reader == null)) {
            sessionJob?.cancel()
            start()
            return
        }
        val bookmark = pendingBookmark
        when {
            bookmark != null -> saveBookmark(bookmark)
            mutable.value.refreshFailed -> refreshVolume()
            mutable.value.reader == null -> requestedVolume?.let(::openVolume)
            else -> mutable.update { it.copy(error = null) }
        }
    }

    fun clearNotice() {
        mutable.update { it.copy(notice = null, noticeAction = null) }
    }


    private fun current(owner: String, mode: RequestMode) =
        owner == sessionOwner && owner == progress.currentOwner && mode == network.settings.value.requestMode && auth.getReadingSessionSync()
            ?.let { it.owner == owner && it.mode == mode } == true
}
