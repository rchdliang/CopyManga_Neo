package com.rchdliang.copymanga_neo.multiplatform.app

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.ChapterContent
import com.rchdliang.copymanga_neo.domain.model.ReaderBookmark
import com.rchdliang.copymanga_neo.domain.repository.MangaRepository
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.ReaderChapterJump
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.ReaderUiState
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.ReaderViewModel
import java.nio.file.Files
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class ComicReaderJumpTest {
    private class Fixture(val repositories: AppRepositories) {
        val requested = Channel<String>(Channel.UNLIMITED)
        val response = CompletableDeferred<Result<ChapterContent>>()
        val models = mutableListOf<ReaderViewModel>()
        val manga = object : MangaRepository by repositories.manga {
            override suspend fun getChapterContent(comicPathWord: String, chapterUuid: String, group: String): Result<ChapterContent> {
                requested.send(chapterUuid)
                return if (chapterUuid == "B") response.await()
                    else Result.success(ChapterContent(List(10) { "page-$it" }, null, "B", "Chapter A"))
            }
        }

        fun open(handle: SavedStateHandle): ReaderViewModel = with(repositories) {
            ReaderViewModel(this@Fixture.manga, readerPreferences, downloads, readingProgress, readerTools,
                localReading, sessions, shelfReading, handle)
        }.also { models.add(it); it.openReader("book", "A", "group") }

        suspend fun readerOnA(handle: SavedStateHandle): ReaderViewModel {
            val reader = open(handle)
            assertEquals("A", requested.receive())
            reader.uiState.first { it is ReaderUiState.Success }
            reader.recordPosition("A", 6, 0.5, false)
            repositories.localReading.flush().getOrThrow()
            return reader
        }

        fun snapshot(handle: SavedStateHandle) = SavedStateHandle(handle.keys().associateWith { handle.get<Any?>(it) })
    }

    private fun withReader(test: suspend (Fixture) -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val root = Files.createTempDirectory("comic-reader-jump-")
        val graph = PortableAppGraph.create(services(root), backgroundScope)
        val f = Fixture(graph.repositories)
        try { test(f) } finally {
            f.models.forEach { it.viewModelScope.cancel() }
            graph.shutdown()
            Dispatchers.resetMain()
            root.toFile().deleteRecursively()
        }
    }

    @Test fun pendingBookmarkResumesTargetAndWaitsForTargetViewport() = withReader { f ->
        val handle = SavedStateHandle()
        val original = f.readerOnA(handle)
        original.jumpToBookmark(ReaderBookmark("book", "B", "Chapter B", "other", 3, fraction = 0.25))
        assertEquals("B", f.requested.receive())
        val jump = ReaderChapterJump("B", "other", 3, 0.25)
        original.consumePageJump(jump)
        assertEquals(jump, original.pageJump.value)
        original.viewModelScope.cancel()
        val restored = f.open(f.snapshot(handle))
        assertEquals("B", f.requested.receive())
        f.response.complete(Result.success(ChapterContent(List(10) { "page-$it" }, "A", null, "Chapter B")))
        val state = assertIs<ReaderUiState.Success>(restored.uiState.first { it is ReaderUiState.Success })
        assertEquals("B", state.chapterUuid)
        assertEquals("other", state.chapters.single().group)
        assertEquals(jump, restored.pageJump.value)
        restored.consumePageJump(jump)
        assertNull(restored.pageJump.value)
    }

    @Test fun failedCatalogJumpKeepsOriginalChapterAndPosition() = withReader { f ->
        val reader = f.readerOnA(SavedStateHandle())
        reader.selectCatalogChapter("B")
        assertEquals("B", f.requested.receive())
        assertEquals("A", assertIs<ReaderUiState.Success>(reader.uiState.value).chapterUuid)
        f.response.complete(Result.failure(Exception("offline")))
        reader.toastMessage.first { it?.contains("保留当前内容") == true }
        assertNull(reader.pageJump.value)
        assertEquals("A", assertIs<ReaderUiState.Success>(reader.uiState.value).chapterUuid)
        assertEquals(6, reader.savedPosition("A")?.page)
    }

    @Test fun recreatedFailedJumpReloadsTheLastDisplayedChapter() = withReader { f ->
        val handle = SavedStateHandle()
        val original = f.readerOnA(handle)
        original.loadNextChapter()
        assertEquals("B", f.requested.receive())
        original.viewModelScope.cancel()
        val restored = f.open(f.snapshot(handle))
        assertEquals("B", f.requested.receive())
        f.response.complete(Result.failure(Exception("offline")))
        assertEquals("A", f.requested.receive())
        restored.uiState.first { it is ReaderUiState.Success }
        assertEquals(6, restored.savedPosition("A")?.page)
        assertNull(restored.pageJump.value)
    }
}
