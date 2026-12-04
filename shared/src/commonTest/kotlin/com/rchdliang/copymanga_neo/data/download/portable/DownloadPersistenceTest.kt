package com.rchdliang.copymanga_neo.data.download.portable

import com.rchdliang.copymanga_neo.data.local.portable.DocumentStorage
import com.rchdliang.copymanga_neo.data.local.portable.DocumentStore
import com.rchdliang.copymanga_neo.data.storage.CacheStorage
import com.rchdliang.copymanga_neo.domain.model.DownloadedChapterComments
import com.rchdliang.copymanga_neo.domain.platform.PlatformIOException
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DownloadPersistenceTest {
    private class Documents : DocumentStorage {
        val data = mutableMapOf<String, String>()
        var failWrites = false
        override suspend fun read(key: String) = data[key]
        override suspend fun write(key: String, value: String) {
            if (failWrites) throw PlatformIOException("disk full")
            data[key] = value
        }
        override suspend fun remove(key: String) { data.remove(key) }
    }
    private class Files : CacheStorage {
        val files = mutableMapOf<String, ByteArray>()
        val sizeReads = mutableListOf<String>()
        val contentReads = mutableListOf<String>()
        override suspend fun read(path: String, limit: Int): ByteArray? {
            contentReads += path
            return files[path]?.also { require(it.size <= limit) }
        }
        override suspend fun write(path: String, bytes: ByteArray) { files[path] = bytes }
        override suspend fun list(prefix: String) = files.keys.filter { it.startsWith(prefix) }
        override suspend fun remove(path: String) { files.remove(path) }
        override suspend fun size(path: String): Long {
            sizeReads += path
            return files[path]?.size?.toLong() ?: throw PlatformIOException("missing")
        }
        override suspend fun availableBytes() = 1_000_000L
        override suspend fun imageLocation(path: String) = "file:///cache/$path"
    }
    private val chapter = DownloadedChapterRecord(
        "chapter", "book", "第一章", 1, 2, listOf("one.jpg", "two.jpg"), "downloaded", 123L
    )

    @Test fun incompleteFilesNeverBecomeReadableMetadata() = runTest {
        val files = Files()
        val records = DownloadRecords(Documents(), files)
        files.write("one.jpg", byteArrayOf(1))
        assertFalse(records.hasCompleteFiles(chapter))
        assertFailsWith<IllegalStateException> { records.insertChapter(chapter) }
        assertNull(records.getChapter(chapter.uuid))
        files.write("two.jpg", byteArrayOf(2))
        records.insertChapter(chapter)
        assertTrue(records.hasCompleteFiles(chapter))
        assertEquals(listOf("file:///cache/one.jpg", "file:///cache/two.jpg"), records.toInfo(chapter).imagePaths)
        files.remove("two.jpg")
        assertFalse(records.hasCompleteFiles(chapter))
    }

    @Test fun observingOneComicDoesNotInspectItsFilesAgainWhenAnotherComicChanges() = runTest {
        val files = Files()
        val records = DownloadRecords(Documents(), files)
        val seen = mutableListOf<Set<String>>()
        val collector = backgroundScope.launch { records.observeVerifiedChapterUuids("book").collect { seen += it } }
        testScheduler.runCurrent()
        for (path in chapter.imagePaths) files.write(path, byteArrayOf(1))
        records.insertChapter(chapter)
        testScheduler.runCurrent()
        assertEquals(listOf(emptySet(), setOf("chapter")), seen)
        files.sizeReads.clear()
        files.write("other.jpg", byteArrayOf(1))
        records.insertChapter(chapter.copy(uuid = "other", comicPathWord = "other-book",
            imageCount = 1, imagePaths = listOf("other.jpg")))
        testScheduler.runCurrent()
        assertEquals(listOf("other.jpg"), files.sizeReads)
        records.deleteChaptersByUuids(listOf("chapter"))
        testScheduler.runCurrent()
        assertEquals(emptySet(), seen.last())
        collector.cancelAndJoin()
    }

    @Test fun receiptChecksLengthWithoutRequiringReceiptsForOlderPages() = runTest {
        val files = Files()
        val records = DownloadRecords(Documents(), files)
        files.write("one.jpg", byteArrayOf(1, 2, 3))
        files.write("two.jpg", byteArrayOf(4))
        DownloadImageReceipts(files).record("one.jpg", "https://example.invalid/page")
        records.insertChapter(chapter)
        files.contentReads.clear()
        files.sizeReads.clear()
        assertEquals(listOf(chapter), records.publishedChapters().first())
        assertTrue(files.contentReads.isEmpty() && files.sizeReads.isEmpty())
        files.write("one.jpg", byteArrayOf(1))
        assertFalse(records.hasCompleteFiles(chapter))
        assertTrue(records.publishedChapters().first().isEmpty())
        files.write("one.jpg", byteArrayOf(1, 2, 3))
        files.write("one.jpg.complete", "invalid".encodeToByteArray())
        assertFalse(records.hasCompleteFiles(chapter))
    }

    @Test fun migratedCommentsAndNewCommentPagesDoNotRewriteOrRescanTheDownloadLibrary() = runTest {
        val files = Files()
        val documents = Documents()
        for (path in chapter.imagePaths) files.write(path, byteArrayOf(1))
        val original = DownloadedChapterComments(emptyList(), 0, false, savedAt = 5)
        val oldIndex = DocumentStore(documents, "download-records", DownloadRecordsSnapshot.serializer(), DownloadRecordsSnapshot())
        oldIndex.update { it.copy(chapters = mapOf(chapter.uuid to chapter), comments = mapOf(chapter.uuid to original)) }.getOrThrow()
        val inlineDocument = documents.data.getValue("download-records")
        documents.failWrites = true
        assertTrue(runCatching { DownloadRecords(documents, files).awaitReady() }.isFailure)
        assertEquals(inlineDocument, documents.data.getValue("download-records"))
        documents.failWrites = false
        val records = DownloadRecords(documents, files)
        records.awaitReady()
        assertEquals(original, records.readComments(chapter.uuid))
        val other = chapter.copy(uuid = "other", comicPathWord = "other", imageCount = 1, imagePaths = listOf("other.jpg"))
        files.write("other.jpg", byteArrayOf(2))
        records.insertChapter(other)
        val observer = backgroundScope.launch { records.publishedChapters().collect {} }
        testScheduler.runCurrent()
        files.sizeReads.clear()
        files.contentReads.clear()
        documents.failWrites = true
        val finalPage = original.copy(complete = true, savedAt = 8)
        records.saveComments(chapter.uuid, finalPage)
        testScheduler.runCurrent()
        assertTrue(files.sizeReads.isEmpty())
        assertTrue(files.contentReads.isEmpty())
        assertEquals(finalPage, DownloadRecords(documents, files).readComments(chapter.uuid))
        documents.failWrites = false
        files.sizeReads.clear()
        records.deleteChaptersByUuids(listOf(other.uuid))
        testScheduler.runCurrent()
        assertTrue(files.sizeReads.isEmpty())
        observer.cancelAndJoin()
    }

    @Test fun metadataFailureDoesNotPublishAndCorruptDocumentIsPreserved() = runTest {
        val documents = Documents()
        val files = Files()
        files.write("one.jpg", byteArrayOf(1)); files.write("two.jpg", byteArrayOf(2))
        val records = DownloadRecords(documents, files)
        records.awaitReady()
        documents.failWrites = true
        assertFailsWith<PlatformIOException> { records.insertChapter(chapter) }
        assertNull(records.getChapter(chapter.uuid))
        documents.failWrites = false
        documents.data["download-records"] = "corrupt original"
        val restored = DownloadRecords(documents, files)
        assertTrue(runCatching { restored.insertChapter(chapter) }.isFailure)
        assertEquals("corrupt original", documents.data["download-records"])
    }

    @Test fun commentsRequireVerifiedImagesAndDeletionRemovesSnapshots() = runTest {
        val files = Files()
        files.write("one.jpg", byteArrayOf(1)); files.write("two.jpg", byteArrayOf(2))
        val records = DownloadRecords(Documents(), files)
        val comments = DownloadedCommentStore(records)
        assertFailsWith<IllegalStateException> { comments.save("chapter", DownloadedChapterComments(emptyList(), 0, true, savedAt = 1)) }
        records.insertChapter(chapter)
        comments.save("chapter", DownloadedChapterComments(emptyList(), 0, true, savedAt = 1))
        assertTrue(comments.read("chapter")?.complete == true)
        records.deleteChaptersByUuids(listOf("chapter"))
        assertNull(comments.read("chapter"))
        assertNull(records.readComments("chapter"))
    }

    @Test fun leaseOverlapAndRepeatedReleaseAreSafe() = runTest {
        val access = LocalDownloadAccess()
        val read = access.export(listOf("book/chapter", "book/chapter"))
        assertFailsWith<PlatformIOException> { access.mutate("book/") }
        access.mutate("other/chapter").release()
        read.release(); read.release()
        val write = access.mutate("book/")
        assertFailsWith<PlatformIOException> { access.export(listOf("book/chapter")) }
        write.release()
        access.export(listOf("book/chapter")).release()
    }

    @Test fun networkRulesFailClosedForUnvalidatedOrCellularConnections() {
        assertFalse(downloadNetworkAllowed(true, false, true))
        assertFalse(downloadNetworkAllowed(true, true, false))
        assertTrue(downloadNetworkAllowed(true, true, true))
        assertTrue(downloadNetworkAllowed(false, true, false))
    }
    @Test fun cancellationStillReleasesAnExportLease() = runTest {
        val access = LocalDownloadAccess()
        val acquired = CompletableDeferred<Unit>()
        val exporter = launch {
            val lease = access.export(listOf("book/chapter"))
            acquired.complete(Unit)
            try { awaitCancellation() } finally { lease.release() }
        }
        acquired.await()
        exporter.cancelAndJoin()
        access.mutate("book/").release()
    }

}
