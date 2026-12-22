package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.repository.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class NovelPreviewUiState(
    val book: NovelBook? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val epoch: Long = 0,
    val books: Map<String, NovelBook> = emptyMap(),
    val loadingPaths: Set<String> = emptySet(),
    val failures: Map<String, String> = emptyMap()
)

/** 展开与详细横卡共用轻小说详情补全；会话隔离、并发限速与有限缓存不依赖漫画详情接口。 */
class NovelPreviewViewModel(
    private val repository: NovelRepository,
    private val sessions: ReadingSessionRepository,
    private val network: NetworkSettingsRepository
) : ViewModel() {
    private data class Context(val session: LocalReadingSession?, val settings: NetworkSettings)
    private data class Cached(val book: NovelBook, val time: Long)
    private val scheduler = com.rchdliang.copymanga_neo.data.remote.ThemeRequestScheduler(
        network.settings, { network.settings.value }
    )
    private val mutable = MutableStateFlow(NovelPreviewUiState())
    val state = mutable.asStateFlow()
    private val cache = linkedMapOf<String, Cached>()
    private val preloadJobs = mutableMapOf<String, Job>()
    private var context = currentContext()
    private var revision = 0L
    private var job: Job? = null
    private var seed: NovelBook? = null
    private val errors = CoroutineExceptionHandler { _, error ->
        mutable.update { it.copy(loading = false, error = userFacingError(error, "简介加载失败，请重试")) }
    }

    init {
        viewModelScope.launch(errors) {
            combine(sessions.cacheReadyFlow, sessions.sessionChanges, network.settings) { _, _, _ ->
                currentContext()
            }.distinctUntilChanged().collect { updateContext(it) }
        }
    }

    private fun currentContext() = Context(sessions.getReadingSessionSync(), network.settings.value)
    private fun updateContext(next: Context) {
        if (next == context) return
        context = next
        revision++
        job?.cancel()
        preloadJobs.values.forEach { it.cancel() }
        preloadJobs.clear()
        mutable.update {
            it.copy(
                loading = false,
                error = null,
                epoch = it.epoch + 1,
                books = emptyMap(),
                loadingPaths = emptySet(),
                failures = emptyMap()
            )
        }
    }

    private fun freshCached(book: NovelBook): Cached? {
        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
        return cache.remove(book.path)?.takeIf {
            now - it.time in 0 until 25L * 60 * 60 * 1000 &&
                (book.updated.isBlank() || book.updated == it.book.updated)
        }?.also { cache[book.path] = it }
    }

    private fun rememberResolved(resolved: NovelBook) {
        cache[resolved.path] = Cached(resolved, kotlin.time.Clock.System.now().toEpochMilliseconds())
        while (cache.size > 128) cache.remove(cache.keys.first())
    }

    fun preload(items: List<NovelBook>, priority: Boolean = false) {
        updateContext(currentContext())
        val captured = context
        val capturedEpoch = mutable.value.epoch
        items.distinctBy { it.path }.forEach { book ->
            if (book.path.isBlank()) return@forEach
            val cached = freshCached(book)
            val existing = mutable.value.books[book.path]
            val available = (cached?.book ?: existing)?.withFallback(book) ?: book
            if (cached != null || available.brief.isNotBlank()) {
                mutable.update {
                    it.copy(
                        books = it.books + (book.path to available),
                        loadingPaths = it.loadingPaths - book.path,
                        failures = it.failures - book.path
                    )
                }
                return@forEach
            }
            if (preloadJobs[book.path]?.isActive == true || book.path in mutable.value.failures) return@forEach
            enqueuePreload(book, captured, capturedEpoch, priority)
        }
    }

    fun retryBook(book: NovelBook) {
        if (book.path.isBlank()) return
        updateContext(currentContext())
        cache.remove(book.path)
        preloadJobs.remove(book.path)?.cancel()
        mutable.update { it.copy(failures = it.failures - book.path) }
        enqueuePreload(book, context, mutable.value.epoch, priority = true)
    }

    private fun enqueuePreload(book: NovelBook, captured: Context, capturedEpoch: Long, priority: Boolean) {
        val path = book.path
        mutable.update { it.copy(loadingPaths = it.loadingPaths + path, failures = it.failures - path) }
        val preloadHandler = CoroutineExceptionHandler { _, error ->
            if (capturedEpoch == mutable.value.epoch && captured == currentContext()) {
                mutable.update {
                    it.copy(
                        loadingPaths = it.loadingPaths - path,
                        failures = it.failures + (path to userFacingError(error, "简介加载失败，请重试"))
                    )
                }
            }
        }
        val task = viewModelScope.launch(preloadHandler) {
            try {
                scheduler.withKey(path) {
                    val cached = freshCached(book)
                    if (cached != null) {
                        if (capturedEpoch == mutable.value.epoch && captured == currentContext()) {
                            val resolved = cached.book.withFallback(book)
                            mutable.update {
                                it.copy(
                                    books = it.books + (path to resolved),
                                    loadingPaths = it.loadingPaths - path,
                                    failures = it.failures - path
                                )
                            }
                        }
                        return@withKey
                    }
                    scheduler.request(priority) {
                        sessions.awaitReady()
                        val session = captured.session
                        val owner = session?.owner
                        if (owner == null || captured != currentContext() || capturedEpoch != mutable.value.epoch) {
                            if (capturedEpoch == mutable.value.epoch) {
                                mutable.update {
                                    it.copy(
                                        loadingPaths = it.loadingPaths - path,
                                        failures = it.failures + (path to "会话已变化，请重试")
                                    )
                                }
                            }
                            return@request
                        }
                        repository.detail(session.mode, owner, path).fold(
                            onSuccess = { detail ->
                                ensureActive()
                                if (capturedEpoch != mutable.value.epoch || captured != currentContext()) return@fold
                                if (detail.path != path) {
                                    mutable.update {
                                        it.copy(
                                            loadingPaths = it.loadingPaths - path,
                                            failures = it.failures + (path to "小说资料不匹配，请重试")
                                        )
                                    }
                                    return@fold
                                }
                                val resolved = detail.withFallback(book)
                                rememberResolved(resolved)
                                mutable.update {
                                    it.copy(
                                        books = it.books + (path to resolved),
                                        loadingPaths = it.loadingPaths - path,
                                        failures = it.failures - path
                                    )
                                }
                            },
                            onFailure = { error ->
                                if (error is CancellationException) throw error
                                ensureActive()
                                if (capturedEpoch == mutable.value.epoch && captured == currentContext()) {
                                    mutable.update {
                                        it.copy(
                                            loadingPaths = it.loadingPaths - path,
                                            failures = it.failures + (path to userFacingError(error, "简介加载失败，请重试"))
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            } finally {
                if (preloadJobs[path] === coroutineContext[Job]) {
                    preloadJobs.remove(path)
                }
            }
        }
        preloadJobs[path] = task
    }

    fun show(book: NovelBook?) {
        updateContext(currentContext())
        seed = book
        val version = ++revision
        job?.cancel()
        if (book == null) {
            mutable.update { it.copy(loading = false) }
            return
        }
        val cached = freshCached(book)
        val existing = mutable.value.books[book.path]
        val available = (cached?.book ?: existing)?.withFallback(book) ?: book
        mutable.update {
            it.copy(
                book = available,
                loading = false,
                error = null,
                books = if (cached != null || available.brief.isNotBlank()) it.books + (book.path to available) else it.books
            )
        }
        if (cached != null || available.brief.isNotBlank()) return
        load(book, version, context)
    }

    fun retry() {
        val book = seed ?: return
        updateContext(currentContext())
        if (seed == null) return
        cache.remove(book.path)
        job?.cancel()
        load(book, ++revision, context)
    }

    private fun load(book: NovelBook, version: Long, captured: Context) {
        mutable.update { it.copy(loading = true, error = null) }
        job = viewModelScope.launch(errors) {
            try {
                sessions.awaitReady()
                val session = captured.session
                val owner = session?.owner
                if (owner == null || captured != currentContext()) {
                    if (version == revision) mutable.update {
                        it.copy(loading = false, error = "会话已变化，请重试")
                    }
                    return@launch
                }
                repository.detail(session.mode, owner, book.path).fold(
                    onSuccess = { detail ->
                        ensureActive()
                        if (version != revision || captured != currentContext()) return@fold
                        if (detail.path != book.path) {
                            mutable.update { it.copy(loading = false, error = "小说资料不匹配，请重试") }
                            return@fold
                        }
                        val resolved = detail.withFallback(book)
                        rememberResolved(resolved)
                        mutable.update {
                            it.copy(
                                book = resolved,
                                loading = false,
                                error = null,
                                books = it.books + (book.path to resolved),
                                loadingPaths = it.loadingPaths - book.path,
                                failures = it.failures - book.path
                            )
                        }
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        ensureActive()
                        if (version == revision && captured == currentContext()) mutable.update {
                            it.copy(loading = false, error = userFacingError(error, "简介加载失败，请重试"))
                        }
                    })
            } catch (cancel: CancellationException) {
                if (isActive && version == revision && captured == currentContext()) mutable.update {
                    it.copy(loading = false, error = "请求已取消，请重试")
                }
                throw cancel
            }
        }
    }
}
