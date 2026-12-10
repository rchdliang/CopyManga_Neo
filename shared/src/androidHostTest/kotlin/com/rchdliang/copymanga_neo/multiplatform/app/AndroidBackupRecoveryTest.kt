package com.rchdliang.copymanga_neo.multiplatform.app

import com.rchdliang.copymanga_neo.data.backup.backupJson
import com.rchdliang.copymanga_neo.data.download.portable.DownloadRecordsSnapshot
import com.rchdliang.copymanga_neo.data.download.portable.DownloadedChapterRecord
import com.rchdliang.copymanga_neo.data.local.portable.*
import com.rchdliang.copymanga_neo.data.repository.portable.MemorySecureCredentialStorage
import com.rchdliang.copymanga_neo.data.storage.FileCacheStorage
import com.rchdliang.copymanga_neo.domain.model.DownloadedComicInfo
import com.rchdliang.copymanga_neo.domain.repository.*
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class AndroidBackupRecoveryTest {
    @Test fun missingWorkAndDownloadsAreReconciledWithoutTouchingPresentFiles() = runTest {
        val root = Files.createTempDirectory("cmp-system-restore").toFile()
        try {
            val marker = root.resolve("no-backup").also { it.mkdir() }
            val legacy = platformDocumentStorage(root.resolve("settings").path)
            val documents = AppDocumentStorage(root.path)
            val cache = FileCacheStorage(root.resolve("content").path)
            val comic = DownloadedComicInfo("book", "Book", null, "", "", null, null, null, 2, 2, 0)
            fun chapter(id: String) = DownloadedChapterRecord(id, "book", id, 1, 1, listOf("downloads/$id.jpg"), "downloaded", 0)
            val index = DownloadRecordsSnapshot(comics = mapOf("book" to comic), chapters = listOf("missing", "kept").associateWith(::chapter))
            legacy.write(comicIndex, backupDocument(comicIndex, index))
            cache.write("downloads/kept.jpg", byteArrayOf(1))
            val ticket = RestoreTicket(UUID.randomUUID().toString(), mapOf(BackupScope.COMICS to RestoreMode.MERGE,
                BackupScope.ACCOUNTS to RestoreMode.MERGE), false, true, "applying")
            val raw = backupJson.encodeToString(ticket)
            legacy.write("selective-restore.json", raw)
            cache.write("backup-work/${ticket.id}/changes.json", byteArrayOf(1))
            val credentials = MemorySecureCredentialStorage()
            assertTrue(reconcileAndroidBackup(root, marker, documents, cache, credentials).isEmpty())
            assertEquals(raw, documents.read("selective-restore.json"))
            assertTrue(root.resolve("backup/selective-restore.json").isFile)
            assertTrue(root.resolve("downloads/download-records").isFile)
            assertNull(legacy.read(comicIndex))
            cache.write("backup-work/${ticket.id}/incoming/accounts.enc", byteArrayOf(1))
            assertTrue(reconcileAndroidBackup(root, marker, documents, cache, credentials).isEmpty())
            val unlocked = backupJson.encodeToString(ticket.copy(secureSessions = false))
            assertEquals(unlocked, documents.read("selective-restore.json"))
            cache.remove("backup-work")
            assertEquals(2, reconcileAndroidBackup(root, marker, documents, cache, credentials).size)
            assertNull(documents.read("selective-restore.json"))
            assertEquals(unlocked, documents.read("selective-restore.unavailable.json"))
            val fixed = readBackupDocument<DownloadRecordsSnapshot>(comicIndex, documents.read(comicIndex)!!)
            assertEquals(setOf("kept"), fixed.chapters.keys)
            assertEquals(1, fixed.comics.getValue("book").downloadedChapters)
            assertTrue(reconcileAndroidBackup(root, marker, documents, cache, credentials).isEmpty())
        } finally { root.deleteRecursively() }
    }
}
