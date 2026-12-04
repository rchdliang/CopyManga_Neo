package com.rchdliang.copymanga_neo.multiplatform.app

import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.reading.NovelTextDocument
import com.rchdliang.copymanga_neo.domain.repository.NovelRepository
import com.rchdliang.copymanga_neo.domain.repository.ReadingSessionRepository
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.NovelEntry
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.NovelViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import java.nio.file.Files
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class NovelReaderEntryTest {
    @Test fun pendingResumeKeepsReaderLoadingAndRestartDoesNotReplayTheOriginalVolume() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val root = Files.createTempDirectory("cmp-novel-entry-")
        val graph = PortableAppGraph.create(services(root), backgroundScope)
        val r = graph.repositories
        val owner = requireNotNull(r.sessions.getReadingSessionSync()?.owner)
        val record = LocalReadingRecord(owner, "novel", "book", "first", "第一卷", line = 1)
        val sessionReady = CompletableDeferred<Unit>()
        val sessions = object : ReadingSessionRepository by r.sessions {
            override suspend fun awaitReady() {
                sessionReady.await()
                r.sessions.awaitReady()
            }
        }
        val requests = mutableListOf<String>()
        val repo = object : NovelRepository by r.novels {
            override suspend fun awaitCachedVolumes(): Result<Unit> = error("续读已知分卷无需等待全库扫描")
            override suspend fun readVolume(mode: RequestMode, owner: String, path: String, id: String,
                allImages: Boolean, refresh: Boolean, onProgress: (NovelCacheProgress) -> Unit,
                forDownload: Boolean, guestOnly: Boolean): Result<NovelReadingVolume> {
                requests.add(id)
                return Result.success(NovelReadingVolume(NovelBook(path, "书", "cover", listOf(NovelTag("作者", "author"))),
                    NovelVolume(id, id, 1, null, null), emptyList(), NovelTextDocument.decode("甲\n乙".encodeToByteArray(), "utf-8"), emptyMap(), true))
            }
        }
        fun model(anchor: LocalReadingRecord) = NovelViewModel(NovelEntry.Reader("book", "first", anchor), repo,
            r.novelShelf, r.localReading, r.readingProgress, r.network, sessions, r.downloads, r.novelPreferences, r.annotations, r.shelfReading)
        val reader = model(record)
        val otherOwner = model(record.copy(owner = "other"))
        try {
            reader.start()
            reader.start()
            runCurrent()
            assertTrue(reader.state.value.busy)
            assertNull(reader.state.value.reader)
            assertEquals("book", reader.state.value.detailPath)
            assertTrue(requests.isEmpty())
            sessionReady.complete(Unit)
            reader.state.first { it.reader != null }
            assertEquals(record, reader.state.value.restore)
            reader.openVolume("book", "second")
            reader.state.first { it.reader?.volume?.id == "second" }
            reader.start()
            runCurrent()
            assertEquals(listOf("first", "second"), requests)
            otherOwner.start()
            otherOwner.state.first { it.error != null }
            assertFalse(otherOwner.state.value.busy)
            assertNull(otherOwner.state.value.reader)
            assertEquals(listOf("first", "second"), requests)
        } finally {
            reader.viewModelScope.cancel()
            otherOwner.viewModelScope.cancel()
            graph.shutdown()
            Dispatchers.resetMain()
            root.toFile().deleteRecursively()
        }
    }
}
