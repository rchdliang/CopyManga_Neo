package com.rchdliang.copymanga_neo.multiplatform.app

import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.reading.NovelTextDocument
import com.rchdliang.copymanga_neo.domain.reading.NovelSearchScope
import com.rchdliang.copymanga_neo.domain.repository.NovelRepository
import com.rchdliang.copymanga_neo.domain.repository.ReadingSessionRepository
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.NovelEntry
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.NovelReaderViewModel
import com.rchdliang.copymanga_neo.domain.repository.LocalReadingRepository
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import java.nio.file.Files
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class NovelReaderEntryTest {
    private class Fixture(
        val r: AppRepositories,
        val sessionReady: CompletableDeferred<Unit> = CompletableDeferred()
    ) {
        val owner = requireNotNull(r.sessions.getReadingSessionSync()?.owner)
        val record = LocalReadingRecord(owner, "novel", "book", "first", "第一卷", line = 1)
        val requests = mutableListOf<String>()
        val textCacheRequests = mutableListOf<String>()
        val cached = MutableStateFlow(emptyList<NovelCachedVolume>())
        var indexReads = 0
        fun cachedVolume(id: String, path: String = "book", download: Boolean = false) = NovelCachedVolume(
            RequestMode.WEB, owner, NovelBook(path, "书", "", emptyList()), NovelVolume(id, id, 1, null, null),
            cachedImages = 0, totalImages = 3, lastAccessedAt = 1, downloadRequested = download
        )
        val models = mutableListOf<NovelReaderViewModel>()
        val generation = MutableStateFlow(0L)
        val secondRequests = Channel<Unit>(Channel.UNLIMITED)
        var secondVolumeGate: CompletableDeferred<Unit>? = null
        private val sessions = object : ReadingSessionRepository by r.sessions {
            override val sessionChanges = generation
            override fun getReadingSessionSync() = r.sessions.getReadingSessionSync()?.copy(generation = generation.value)
            override suspend fun awaitReady() {
                sessionReady.await()
                r.sessions.awaitReady()
            }
        }
        private val repo = object : NovelRepository by r.novels {
            override val cachedVolumes = cached
            override suspend fun awaitCachedVolumes(): Result<Unit> {
                indexReads++
                return Result.success(Unit)
            }
            override suspend fun volumes(mode: RequestMode, owner: String, path: String, guestOnly: Boolean) =
                Result.success(listOf("first", "locked", "second").mapIndexed { index, id ->
                    NovelVolume(id, id, index, null, null)
                })
            override suspend fun readVolume(mode: RequestMode, owner: String, path: String, id: String,
                allImages: Boolean, refresh: Boolean, onProgress: (NovelCacheProgress) -> Unit,
                forDownload: Boolean, guestOnly: Boolean): Result<NovelReadingVolume> {
                requests.add(id)
                if (guestOnly) {
                    assertFalse(allImages)
                    assertFalse(forDownload)
                    textCacheRequests += id
                }
                if (id == "locked") return Result.failure(IllegalStateException("本卷受限"))
                if (id == "second") {
                    secondRequests.trySend(Unit)
                    secondVolumeGate?.await()
                }
                if (cached.value.none { it.book.path == path && it.volume.id == id })
                    cached.value = cached.value + cachedVolume(id, path)
                return Result.success(NovelReadingVolume(NovelBook(path, "书", "cover", listOf(NovelTag("作者", "author"))),
                    NovelVolume(id, id, 1, null, null), listOf(NovelSection("$id-chapter", "第二章", 1, 1, 2, null)),
                    NovelTextDocument.decode("甲\n乙".encodeToByteArray(), "utf-8"), emptyMap(), true))
            }
        }
        fun model(anchor: LocalReadingRecord = record, saved: SavedStateHandle = SavedStateHandle(),
                  library: LocalReadingRepository = r.localReading) = NovelReaderViewModel(
            NovelEntry.Reader("book", "first", anchor), repo, library, r.readingProgress, r.network,
            sessions, r.downloads, r.novelPreferences, r.annotations, r.shelfReading, saved
        ).also(models::add)
    }

    private fun withFixture(test: suspend TestScope.(Fixture) -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val root = Files.createTempDirectory("cmp-novel-entry-")
        val graph = PortableAppGraph.create(services(root), backgroundScope)
        val fixture = Fixture(graph.repositories)
        try {
            test(fixture)
        } finally {
            fixture.models.forEach { it.viewModelScope.cancel() }
            graph.shutdown()
            Dispatchers.resetMain()
            root.toFile().deleteRecursively()
        }
    }

    @Test fun pendingResumeKeepsReaderLoadingAndRestartDoesNotReplayTheOriginalVolume() = withFixture { fixture ->
        val reader = fixture.model()
        val otherOwner = fixture.model(fixture.record.copy(owner = "other"))
        reader.start()
        reader.start()
        runCurrent()
        assertTrue(reader.state.value.busy)
        assertNull(reader.state.value.reader)
        assertEquals("book", reader.state.value.detailPath)
        assertTrue(fixture.requests.isEmpty())
        fixture.sessionReady.complete(Unit)
        reader.state.first { it.reader != null }
        assertEquals(fixture.record, reader.state.value.restore)
        reader.openVolume("book", "second")
        reader.state.first { it.reader?.volume?.id == "second" }
        reader.start()
        runCurrent()
        assertEquals(listOf("first", "second"), fixture.requests)
        otherOwner.start()
        otherOwner.state.first { it.error != null }
        assertFalse(otherOwner.state.value.busy)
        assertNull(otherOwner.state.value.reader)
        assertEquals(listOf("first", "second"), fixture.requests)
    }

    @Test fun confirmedBookScopeWithEmptyQueryCachesTextAndKeepsReadingPosition() = withFixture { fixture ->
        fixture.sessionReady.complete(Unit)
        fixture.secondVolumeGate = CompletableDeferred()
        val reader = fixture.model()
        reader.start()
        val opened = reader.state.first { it.reader != null }
        reader.openReaderSearch()
        assertEquals(0, fixture.indexReads)
        assertTrue(fixture.textCacheRequests.isEmpty())
        reader.searchReader("", NovelSearchScope.BOOK)
        fixture.secondRequests.receive()
        reader.cacheBookText()
        fixture.secondVolumeGate?.complete(Unit)
        val cached = reader.state.first { it.notice == "已缓存 2 / 3 卷，其余分卷可重试" }
        assertEquals(listOf("locked", "second"), fixture.textCacheRequests)
        assertEquals(false, reader.isBookTextCached())
        fixture.cached.value += fixture.cachedVolume("locked", path = "another")
        assertEquals(false, reader.isBookTextCached())
        fixture.cached.value += fixture.cachedVolume("locked", download = true)
        assertEquals(true, reader.isBookTextCached())
        reader.cacheBookText()
        runCurrent()
        assertEquals(listOf("locked", "second"), fixture.textCacheRequests)
        assertEquals(opened.reader, cached.reader)
        assertEquals(opened.restore, cached.restore)
        assertFalse(cached.cachingBookText)
        assertNull(cached.downloadTask)
        assertEquals(NovelSearchScope.BOOK, reader.readerSearch.value.scope)
    }

    @Test fun choosingAForeignDirectoryChapterOpensItsStartInsteadOfTheLastPosition() = withFixture { fixture ->
        fixture.sessionReady.complete(Unit)
        val reader = fixture.model()
        reader.start()
        reader.state.first { it.reader != null }
        val second = NovelVolume("second", "第二卷", 2, null, null)
        val chapter = reader.volumeChapters(second.id).getOrThrow().single()
        val withDirectory = reader.state.first { ui -> ui.cachedVolumes.any { it.volume.id == second.id } }
        assertEquals("first", withDirectory.reader?.volume?.id)
        assertEquals(listOf(second.id), fixture.textCacheRequests)
        assertNull(withDirectory.downloadTask)
        reader.openDirectorySection(second, chapter)
        val opened = reader.state.first { it.reader?.volume?.id == second.id }
        assertEquals(chapter.key, opened.restore?.section)
        assertEquals(chapter.start, opened.restore?.line)
        assertEquals(0, opened.restore?.character)
        val cached = reader.state.first { ui -> ui.cachedVolumes.any { it.volume.id == second.id } }
        assertEquals(second.id, cached.reader?.volume?.id)
    }

    @Test fun restoredVisitUsesTheVisibleVolumeAndLatestPosition() = withFixture { fixture ->
        fixture.sessionReady.complete(Unit)
        val handle = SavedStateHandle()
        val original = fixture.model(saved = handle)
        original.start()
        original.state.first { it.reader != null }
        original.openVolume("book", "second")
        original.state.first { it.reader?.volume?.id == "second" }
        original.position("section", 1, 1, 0.75, false)
        original.viewModelScope.cancel()
        val restored = fixture.model(saved = SavedStateHandle(handle.keys().associateWith { handle.get<Any?>(it) }))
        restored.start()
        val position = restored.state.first { it.reader != null }.restore
        assertEquals(listOf("first", "second", "second"), fixture.requests)
        assertEquals("second", position?.chapter)
        assertEquals(1, position?.character)
        assertEquals(0.75, position?.fraction)
    }

    @Test fun sessionRefreshDuringVolumeChangeDoesNotReuseThePreviousVolumePosition() = withFixture { fixture ->
        fixture.sessionReady.complete(Unit)
        fixture.secondVolumeGate = CompletableDeferred()
        val reader = fixture.model()
        reader.start()
        reader.state.first { it.reader != null }
        reader.position("section-A", 1, 1, 0.75, false)
        reader.openVolume("book", "second")
        fixture.secondRequests.receive()
        assertEquals(listOf("first", "second"), fixture.requests)
        fixture.generation.value++
        fixture.secondRequests.receive()
        fixture.secondVolumeGate?.complete(Unit)
        val opened = reader.state.first { it.reader?.volume?.id == "second" }
        assertEquals(listOf("first", "second", "second"), fixture.requests)
        assertNull(opened.restore)
    }

    @Test fun retryBookmarkPreservesTheRequestedChangeAfterAnAmbiguousWrite() = withFixture { fixture ->
        fixture.sessionReady.complete(Unit)
        val library = fixture.r.localReading
        var attempts = 0
        val unreliable = object : LocalReadingRepository by library {
            override suspend fun setBookmark(record: LocalReadingRecord, present: Boolean): Result<Unit> {
                library.setBookmark(record, present).getOrThrow()
                return if (++attempts == 1) Result.failure(Exception("写入结果未确认")) else Result.success(Unit)
            }
        }
        val reader = fixture.model(library = unreliable)
        reader.start()
        reader.state.first { it.reader != null }
        reader.position("", 1, 0, 0.5, false)
        reader.bookmark()
        reader.state.first { it.error != null }
        reader.retry()
        reader.retry()
        reader.state.first { it.notice == "书签已更新" }
        assertEquals(2, attempts)
        assertEquals(1, library.snapshot.value.bookmarks.size)
        assertEquals(listOf("first"), fixture.requests)
    }

    @Test fun annotationInAnotherRevisedVolumeDoesNotUseTheOldCoordinates() = withFixture { fixture ->
        fixture.sessionReady.complete(Unit)
        val reader = fixture.model()
        reader.start()
        reader.state.first { it.reader != null }
        reader.jumpToAnnotation(NovelAnnotation("annotation", fixture.owner, "WEB", "book", "second",
            "第二卷", "旧", NovelTextRange(1, 0, 1, 1)))
        val opened = reader.state.first { it.reader?.volume?.id == "second" }
        assertNull(opened.restore)
        assertEquals("正文已变化，请用搜索重新定位标注", opened.notice)
    }
}
