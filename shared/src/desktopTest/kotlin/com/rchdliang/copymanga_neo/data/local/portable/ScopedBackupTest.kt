package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.data.backup.*
import com.rchdliang.copymanga_neo.data.download.portable.*
import com.rchdliang.copymanga_neo.data.export.portable.StreamingZip
import com.rchdliang.copymanga_neo.data.novel.portable.cache.VerifiedPortableNovelCache
import com.rchdliang.copymanga_neo.data.remote.portable.*
import com.rchdliang.copymanga_neo.data.repository.portable.*
import com.rchdliang.copymanga_neo.data.storage.FileCacheStorage
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.repository.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import com.rchdliang.copymanga_neo.multiplatform.platform.DesktopPlatformHost
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipInputStream
import kotlin.test.*

class ScopedBackupTest {
    private class Docs : DocumentStorage {
        val rows = mutableMapOf<String, String>()
        var failOnce: String? = null
        var interruptOnce: String? = null
        override suspend fun read(key: String) = rows[key]
        override suspend fun write(key: String, value: String) {
            if (interruptOnce == key) { interruptOnce = null; throw kotlinx.coroutines.CancellationException("simulated interruption") }
            if (failOnce == key) { failOnce = null; error("injected write failure") }
            rows[key] = value
        }
        override suspend fun remove(key: String) { rows.remove(key) }
    }
    private class Vault : SecureCredentialStorage {
        override val persistent = true
        var values = emptyMap<RequestMode, StoredCredential>()
        var protected = "{}"
        override suspend fun readAll() = values
        override suspend fun writeAll(values: Map<RequestMode, StoredCredential>) { this.values = values }
        override val backupRestore = object : ProtectedStringStorage {
            override suspend fun readEnvelope() = protected
            override suspend fun writeEnvelope(value: String) { protected = value }
        }
    }

    private class Device(val secure: SecureCredentialStorage = Vault()) : AutoCloseable {
        val folder = Files.createTempDirectory("copymanga-backup-test")
        val files = FileCacheStorage(folder.toString())
        val docs = Docs()
        val novels = VerifiedPortableNovelCache(files)
        val old = PortableUserDataBackup(docs)
        val state = PortableNetworkState(NetworkSnapshot(settings = NetworkSettings(requestMode = RequestMode.WEB)))
        private val http = HttpClient(MockEngine { request ->
            check(request.headers[HttpHeaders.Authorization]?.contains("fixture-token") == true)
            respond("""{"code":200,"results":{"username":"fixture"}}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
        })
        private val client = CopyMangaClient(http, state)
        val users = PortableUserRepository(client, secure)
        val transaction = ScopedRestore(docs, files, BackupPersonalData(docs, old),
            BackupDownloadData(docs, files, novels, LocalDownloadAccess()), secure, old)
        val api = PortableScopedBackup(transaction, users, {}, Mutex())

        suspend fun archive(vararg scopes: BackupScope, password: String = ""): ByteArray = ByteArrayOutputStream().use { out ->
            api.export(scopes.toSet(), password) { out.write(it) }; out.toByteArray()
        }
        suspend fun restore(bytes: ByteArray, vararg modes: Pair<BackupScope, RestoreMode>, password: String = ""): BackupPending {
            val info = api.inspect(input(bytes))
            return api.restore(input(bytes), info, modes.toMap(), password)
        }
        suspend fun library() = docs.read(libraryFile)?.let { readBackupDocument<LocalReadingSnapshot>(libraryFile, it) } ?: LocalReadingSnapshot()
        suspend fun library(value: LocalReadingSnapshot) = docs.write(libraryFile, backupDocument(libraryFile, value))

        suspend fun comic(id: String, text: String): String {
            val path = downloadChapterPrefix("book", id) + "000.jpg"
            files.write(path, text.encodeToByteArray())
            val records = DownloadRecords(docs, files)
            records.insertComic(DownloadedComicInfo("book", "Comic", null, "Author", "", null, null, null, 12, 1, 1))
            records.insertChapter(DownloadedChapterRecord(id, "book", id, 0, 1, listOf(path), "downloaded", 1))
            return path
        }
        suspend fun novel(id: String, requested: Boolean, images: List<Int> = emptyList()) {
            val meta = """{"book":{"path_word":"book","name":"Novel","author":[]},"volume":{"id":"$id","name":"$id","index":0,"txt_encoding":"UTF-8","txt_addr":"https://private.invalid/signed-text","contents":[{"content_type":1,"name":"chapter","start_lines":0,"end_lines":1},{"content_type":2,"content":"https://image.invalid/1","start_lines":0,"end_lines":1},{"content_type":2,"content":"https://image.invalid/2","start_lines":0,"end_lines":1}]}}"""
            novels.publish(RequestMode.WEB, "guest", "book", id, meta, "离线正文".encodeToByteArray())
            for (i in images) novels.writeImage(RequestMode.WEB, "guest", "book", id, "https://image.invalid/$i", byteArrayOf(i.toByte()))
            if (requested) novels.markDownloadRequested(RequestMode.WEB, "guest", "book", id)
        }
        override fun close() { client.close(); http.close(); folder.toFile().deleteRecursively() }
    }

    @Test fun differentPoliciesForTheSameReadingDocumentPreserveUnselectedAndLateChanges() = runTest {
        Device().use { source -> Device().use { target ->
            val remote = row("remote", 5)
            source.library(LocalReadingSnapshot(records = listOf(remote), bookmarks = listOf(remote.copy(page = 7))))
            val annotation = NovelAnnotation("id", "guest", "WEB", "book", "vol", "Volume", "note", NovelTextRange(0, 0, 0, 2))
            source.docs.write(annotationsFile, backupDocument(annotationsFile, listOf(annotation)))
            val privatePrefs = "private-preference-never-in-marks"
            source.docs.write("app-settings.json", privatePrefs)
            val marks = source.archive(BackupScope.BOOKMARKS)
            val markPart = zipEntries(marks).getValue("personal/bookmarks.json").decodeToString()
            assertFalse(markPart.contains(privatePrefs))
            val lib = readBackupDocument<LocalReadingSnapshot>(libraryFile,
                requireNotNull(backupJson.decodeFromString<PersonalPart>(markPart).documents[libraryFile]))
            assertTrue(lib.records.isEmpty())
            assertEquals(7, lib.bookmarks.single().page)
            val old = row("old", 7)
            target.library(LocalReadingSnapshot(records = listOf(old), bookmarks = listOf(old)))
            val backup = source.archive(BackupScope.BOOKMARKS, BackupScope.HISTORY)
            val info = target.api.inspect(input(backup))
            assertEquals(setOf(BackupScope.BOOKMARKS, BackupScope.HISTORY), info.scopes)
            assertEquals(BackupPending.RESTART, target.restore(backup, BackupScope.BOOKMARKS to RestoreMode.REPLACE, BackupScope.HISTORY to RestoreMode.MERGE))
            assertEquals(old, target.library().bookmarks.single())
            val latest = row("late", 9)
            target.library(target.library().copy(records = listOf(old, latest)))
            target.transaction.recover()
            assertEquals(setOf("old", "late", "remote"), target.library().records.map { it.chapter }.toSet())
            assertEquals(7, target.library().bookmarks.single().page)
            assertEquals(listOf(annotation), readBackupDocument(annotationsFile, target.docs.read(annotationsFile)!!))
            assertNull(target.docs.read("app-settings.json"))
            assertEquals(BackupPending.NONE, target.api.pending())
        } }
    }

    @Test fun offlineUnitsRoundTripMergeComplementaryIllustrationsAndReplaceOnlySelectedDownloads() = runTest {
        Device().use { source -> Device().use { target ->
            val path = source.comic("new", "PAGE")
            val savedComments = DownloadedChapterComments(emptyList(), 0, complete = true, savedAt = 11)
            DownloadRecords(source.docs,source.files).saveComments("new",savedComments)
            source.novel("v1", true, listOf(1))
            source.novel("transient", false)
            val zip = source.archive(BackupScope.COMICS, BackupScope.NOVELS)
            assertFalse(zipEntries(zip).values.any { it.decodeToString().contains("signed-text") })
            val existing = target.comic("old", "LOCAL")
            target.novel("v1", true, listOf(2))
            target.novel("unrelated", false)
            target.restore(zip, BackupScope.COMICS to RestoreMode.MERGE, BackupScope.NOVELS to RestoreMode.MERGE)
            target.transaction.recover()
            val records = DownloadRecords(target.docs, target.files)
            assertEquals(setOf("new","old"), records.getChapterUuids("book").toSet())
            assertEquals(savedComments,records.readComments("new"))
            assertContentEquals("PAGE".encodeToByteArray(), target.files.read(path, 4096))
            assertContentEquals("LOCAL".encodeToByteArray(), target.files.read(existing, 4096))
            val volume = target.novels.read(RequestMode.WEB, "guest", "book", "v1")!!
            assertTrue(volume.offlineReady)
            assertEquals(2, volume.cachedImages.size)
            assertEquals(listOf("离线正文"), volume.document.lines)
            assertNull(target.novels.read(RequestMode.WEB, "guest", "book", "transient"))
            assertNotNull(target.novels.read(RequestMode.WEB, "guest", "book", "unrelated"))
            target.restore(zip, BackupScope.COMICS to RestoreMode.REPLACE)
            target.transaction.recover()
            assertNull(target.files.read(existing, 4096))
            assertEquals(listOf("new"), DownloadRecords(target.docs, target.files).getChapterUuids("book"))
            assertTrue(target.novels.read(RequestMode.WEB,"guest","book","v1")!!.offlineReady)
        } }
    }

    @Test fun mergingReplacesTruncatedPagesAndRestoresLegacyChapterComments() = runTest {
        Device().use { source -> Device().use { target ->
            val path = source.comic("one", "complete")
            val saved = DownloadedChapterComments(emptyList(), 0, true, savedAt = 11)
            val inline = readBackupDocument<DownloadRecordsSnapshot>(comicIndex, source.docs.read(comicIndex)!!)
            source.docs.write(comicIndex, backupDocument(comicIndex, inline.copy(comments = mapOf("one" to saved))))
            val backup = source.archive(BackupScope.COMICS)
            target.comic("one", "previous")
            DownloadImageReceipts(target.files).record(path, "https://example.invalid/page")
            target.files.write(path, byteArrayOf(1))
            target.restore(backup, BackupScope.COMICS to RestoreMode.MERGE)
            target.transaction.recover()
            assertContentEquals("complete".encodeToByteArray(), target.files.read(path, 100))
            assertNull(target.files.read("$path.complete", 256))
            assertEquals(saved, DownloadRecords(target.docs, target.files).readComments("one"))
            assertTrue(readBackupDocument<DownloadRecordsSnapshot>(comicIndex, target.docs.read(comicIndex)!!).comments.isEmpty())
            target.files.write("$path.complete", ByteArray(257))
            target.restore(backup, BackupScope.COMICS to RestoreMode.MERGE)
            target.transaction.recover()
            assertContentEquals("complete".encodeToByteArray(), target.files.read(path, 100))
            assertNull(target.files.read("$path.complete", 256))
        } }
    }

    @Test fun desktopDocumentRoundTripCanExceedTheOldJsonArchiveLimit() = runTest {
        Device().use { source -> Device().use { target ->
            val host = DesktopPlatformHost()
            val record = DownloadRecords(source.docs, source.files)
            record.insertComic(DownloadedComicInfo("large","Large",null,"","",null,null,null,3,3,1))
            val bytes = ByteArray(17 * 1024 * 1024) { (it % 251).toByte() }
            for (i in 1..3) {
                val id = "chunk$i"
                val path = downloadChapterPrefix("large", id) + "000.jpg"
                source.files.write(path, bytes)
                record.insertChapter(DownloadedChapterRecord(id,"large",id,i,1,listOf(path),"downloaded",1))
            }
            val destination = source.folder.resolve("portable.zip").toString()
            host.writeBackup(destination) { output -> source.api.export(setOf(BackupScope.COMICS), "", output) }
            assertTrue(Files.size(java.nio.file.Path.of(destination)) > UserDataRestore.MAX_ARCHIVE_BYTES)
            val preview = host.readBackup(destination, target.api::inspect)
            host.readBackup(destination) { target.api.restore(it, preview, mapOf(BackupScope.COMICS to RestoreMode.REPLACE),"") }
            target.transaction.recover()
            assertEquals(3, DownloadRecords(target.docs,target.files).getChapterUuids("large").size)
            val restored = target.files.read(downloadChapterPrefix("large","chunk3")+"000.jpg",memberLimit)
            assertContentEquals(bytes,restored)
        } }
    }

    @Test fun encryptedAccountsAreOptInVerifiedAndStoredOnlyInTheProtectedSlot() = runTest {
        Device().use { source -> Device().use { target ->
            val session = PortableSession("fixture-token", "user:fixture", "fixture")
            (source.secure as Vault).values = mapOf(RequestMode.WEB to StoredCredential(session, "fixture","never-export-this-password",true,true))
            val password = "仅测试·pássword"
            val zip = source.archive(BackupScope.ACCOUNTS, BackupScope.HISTORY, password = password)
            val encrypted = zipEntries(zip).getValue("accounts.enc")
            assertFalse(zip.decodeToString().contains("fixture-token"))
            assertFalse(openSessions(encrypted,password).decodeToString().contains("never-export-this-password"))
            assertFails { target.restore(zip, BackupScope.ACCOUNTS to RestoreMode.REPLACE, password = "wrong") }
            assertEquals(BackupPending.NONE, target.api.pending())
            val targetVault = target.secure as Vault
            val local = StoredCredential(PortableSession("other", "user:other", "other"))
            targetVault.values = mapOf(RequestMode.WEB to local)
            target.restore(zip, BackupScope.ACCOUNTS to RestoreMode.MERGE, password = password)
            assertEquals(local,targetVault.values[RequestMode.WEB])
            target.restore(zip, BackupScope.HISTORY to RestoreMode.MERGE, BackupScope.ACCOUNTS to RestoreMode.REPLACE, password = password)
            assertEquals(local,targetVault.values[RequestMode.WEB])
            assertFalse(target.docs.rows.values.any { it.contains("fixture-token") })
            assertFalse(target.files.list("backup-work").any { target.files.read(it, memberLimit)!!.decodeToString().contains("fixture-token") })
            target.transaction.recover()
            assertEquals(session, targetVault.values[RequestMode.WEB]?.session)
            assertNull(targetVault.values[RequestMode.WEB]?.savedPassword)
            assertEquals("{}",targetVault.protected)
        } }
    }

    @Test fun sessionOnlyHostCanUnlockAfterRestartAndSkipEncryptedAccountsWithoutAPassword() = runTest {
        Device().use { source -> Device(MemorySecureCredentialStorage()).use { target ->
            (source.secure as Vault).values = mapOf(RequestMode.WEB to StoredCredential(PortableSession("fixture-token","user:fixture","fixture")))
            val zip = source.archive(BackupScope.HISTORY, BackupScope.ACCOUNTS, password = "test")
            target.restore(zip, BackupScope.HISTORY to RestoreMode.MERGE)
            target.transaction.recover()
            assertEquals(BackupPending.NONE, target.api.pending())
            target.restore(zip, BackupScope.HISTORY to RestoreMode.MERGE, BackupScope.ACCOUNTS to RestoreMode.REPLACE, password = "test")
            target.transaction.recover()
            assertEquals(BackupPending.UNLOCK_ACCOUNTS, target.api.pending())
            assertFails { target.api.unlockAccounts("wrong") }
            target.api.unlockAccounts("test")
            assertEquals("fixture-token", target.state.snapshot.webSession.token)
            assertEquals(BackupPending.NONE, target.api.pending())
        } }
    }

    @Test fun legacyJsonOffersOnlyItsRealScopesAndDoesNotEraseUnavailableParts() = runTest {
        Device().use { target ->
            fun released(name: String) = requireNotNull(javaClass.getResourceAsStream("/backup/$name-v1.1.2.json")).use { it.readBytes() }
            val settings = released("settings")
            val note = NovelAnnotation("existing","guest","WEB","book","vol","Vol","text",NovelTextRange(0,0,0,1))
            val rawNote = backupDocument(annotationsFile, listOf(note))
            target.docs.write(annotationsFile, rawNote)
            target.library(LocalReadingSnapshot(records = listOf(row("keep", 2))))
            val info = target.api.inspect(input(settings))
            assertEquals(defaultPersonal(), info.scopes)
            assertEquals(BackupFormat.LEGACY_SETTINGS, info.format)
            target.restore(settings, BackupScope.BOOKMARKS to RestoreMode.REPLACE, BackupScope.PREFERENCES to RestoreMode.REPLACE)
            target.transaction.recover()
            assertEquals("release-chapter", target.library().bookmarks.single().chapter)
            assertEquals("keep", target.library().records.single().chapter)
            assertEquals(rawNote, target.docs.read(annotationsFile))
            val prefs = readBackupDocument<ComicPreferenceDocument>("comic-reader-settings.json", target.docs.read("comic-reader-settings.json")!!)
            assertEquals("DOUBLE", prefs.global.pageLayout)
            val full = released("user-data")
            assertEquals(BackupFormat.LEGACY_USER_DATA, target.api.inspect(input(full)).format)
            target.restore(full, BackupScope.HISTORY to RestoreMode.REPLACE)
            target.transaction.recover()
            assertEquals("release-chapter", target.library().records.single().chapter)
            assertEquals(7, target.library().bookmarks.single().page)
            assertEquals(rawNote, target.docs.read(annotationsFile))
        }
    }

    @Test fun mergingPreferencesUnitesBookOverridesAndReplacingDropsOnlyLocalOverrides() = runTest {
        Device().use { source -> Device().use { target ->
            val name = "comic-reader-settings.json"
            val blacklist = "theme-blacklist.json"
            source.docs.write(name, backupDocument(name, ComicPreferenceDocument(comics = mapOf("remote" to ReaderPreferences()))))
            target.docs.write(name, backupDocument(name, ComicPreferenceDocument(comics = mapOf("mine" to ReaderPreferences()))))
            source.docs.write(blacklist, backupDocument(blacklist, BlacklistDocument(themes = listOf(BlockedTheme("A","a")))))
            target.docs.write(blacklist, backupDocument(blacklist, BlacklistDocument(themes = listOf(BlockedTheme("B","b")))))
            val zip = source.archive(BackupScope.PREFERENCES)
            target.restore(zip, BackupScope.PREFERENCES to RestoreMode.MERGE)
            target.transaction.recover()
            assertEquals(setOf("mine","remote"), readBackupDocument<ComicPreferenceDocument>(name,target.docs.read(name)!!).comics.keys)
            assertEquals(setOf("a","b"), readBackupDocument<BlacklistDocument>(blacklist,target.docs.read(blacklist)!!).themes.map { it.path }.toSet())
            target.restore(zip, BackupScope.PREFERENCES to RestoreMode.REPLACE)
            target.docs.interruptOnce = blacklist
            assertFailsWith<kotlinx.coroutines.CancellationException> { target.transaction.recover() }
            assertFails { target.api.cancel() }
            target.transaction.recover()
            assertEquals(setOf("remote"), readBackupDocument<ComicPreferenceDocument>(name,target.docs.read(name)!!).comics.keys)
            assertEquals("a", readBackupDocument<BlacklistDocument>(blacklist,target.docs.read(blacklist)!!).themes.single().path)
        } }
    }

    @Test fun restoredBlacklistKeepsRemovalsAndReblocksAgainstStalePeers() = runTest {
        val key = WebDavRows.BLACKLIST
        val tag = BlockedTheme("标签", "tag")
        val stale = BlacklistDocument(
            themes = listOf(tag), comics = mapOf("book" to "漫画"),
            versions = mapOf("path:tag" to 1L, "comic:book" to 1L, "novel:book" to 2L)
        )
        val saved = BlacklistDocument(
            enabled = false, hideBlocked = true, novels = mapOf("book" to "小说"),
            versions = mapOf("path:tag" to 2L, "comic:book" to 2L, "novel:book" to 3L)
        )
        Device().use { source ->
            source.docs.write(key, backupDocument(key, saved))
            val zip = source.archive(BackupScope.PREFERENCES)
            for (mode in listOf(RestoreMode.MERGE, RestoreMode.REPLACE)) {
                Device().use { target ->
                    target.restore(zip, BackupScope.PREFERENCES to mode)
                    target.transaction.recover()
                    val restored = readBackupDocument<BlacklistDocument>(key, assertNotNull(target.docs.read(key)))
                    assertEquals(saved, restored)
                    val synced = mergeBlacklists(restored, stale)
                    assertTrue(synced.themes.isEmpty())
                    assertTrue(synced.comics.isEmpty())
                    assertEquals(saved.novels, synced.novels)
                }
            }
        }
    }

    @Test fun blacklistRestoreResolvesConflictsWithoutRollingBackLocalRevisions() = runTest {
        val key = WebDavRows.BLACKLIST
        val local = BlacklistDocument(
            comics = mapOf("local" to "本机", "old" to "旧记录"),
            versions = mapOf("comic:local" to 5L, "comic:old" to 1L, "novel:book" to 4L)
        )
        val saved = BlacklistDocument(
            novels = mapOf("book" to "小说"),
            versions = mapOf("comic:old" to 2L, "novel:book" to 3L)
        )
        Device().use { source -> Device().use { target ->
            source.docs.write(key, backupDocument(key, saved))
            val zip = source.archive(BackupScope.PREFERENCES)
            suspend fun restore(mode: RestoreMode): BlacklistDocument {
                target.restore(zip, BackupScope.PREFERENCES to mode)
                target.transaction.recover()
                return readBackupDocument(key, assertNotNull(target.docs.read(key)))
            }
            target.docs.write(key, backupDocument(key, local))
            val merged = restore(RestoreMode.MERGE)
            assertEquals(mapOf("local" to "本机"), merged.comics)
            assertTrue(merged.novels.isEmpty())
            val replaced = restore(RestoreMode.REPLACE)
            assertEquals(saved.copy(versions = mapOf(
                "comic:local" to 6L, "comic:old" to 2L, "novel:book" to 5L
            )), replaced)
            assertEquals(replaced, mergeBlacklists(replaced, local))
            assertEquals(replaced, restore(RestoreMode.REPLACE))
        } }
    }

    @Test fun appGraphRecoversSelectedDataBeforePublishingItsRepositories() = runTest {
        val root = Files.createTempDirectory("copymanga-backup-graph")
        try {
            Device().use { source ->
                source.library(LocalReadingSnapshot(records = listOf(row("restored", 25))))
                val zip = source.archive(BackupScope.HISTORY)
                val services = com.rchdliang.copymanga_neo.multiplatform.app.services(root)
                suspend fun open() = com.rchdliang.copymanga_neo.multiplatform.app.PortableAppGraph.create(services, backgroundScope)
                val first = open()
                try {
                    val backup = first.repositories.backup.scoped
                    backup.restore(input(zip), backup.inspect(input(zip)), mapOf(BackupScope.HISTORY to RestoreMode.REPLACE), "")
                    assertTrue(first.repositories.localReading.snapshot.value.records.isEmpty())
                } finally { first.shutdown() }
                val next = open()
                try {
                    assertEquals("restored", next.repositories.localReading.snapshot.value.records.single().chapter)
                    assertEquals(BackupPending.NONE, next.repositories.backup.scoped.pending())
                } finally { next.shutdown() }
            }
        } finally { root.toFile().deleteRecursively() }
    }

    @Test fun corruptOrCancelledArchivesNeverPublishAndAFailedWriteRollsBack() = runTest {
        Device().use { source -> Device().use { target ->
            source.comic("one","fixture-file-to-corrupt")
            val remote = row("r", 5); val original = LocalReadingSnapshot(records = listOf(row("keep", 2)))
            source.library(LocalReadingSnapshot(records = listOf(remote)))
            target.library(original)
            val zip = source.archive(BackupScope.COMICS, BackupScope.HISTORY)
            val index = zip.toString(Charsets.ISO_8859_1).indexOf("fixture-file-to-corrupt")
            val bad = zip.copyOf().also { it[index] = 0 }
            for (broken in listOf(bad, zip.copyOf(zip.size - 4))) {
                assertFails { target.restore(broken,BackupScope.COMICS to RestoreMode.REPLACE) }
                assertEquals(BackupPending.NONE,target.api.pending())
                assertTrue(target.files.list("backup-work").isEmpty())
            }
            target.restore(zip,BackupScope.HISTORY to RestoreMode.REPLACE)
            target.api.cancel()
            assertEquals(original,target.library())
            target.restore(zip,BackupScope.HISTORY to RestoreMode.REPLACE, BackupScope.COMICS to RestoreMode.MERGE)
            target.docs.failOnce = comicIndex
            target.transaction.recover()
            assertEquals(original,target.library())
            assertTrue(target.files.list("downloads").isEmpty())
            assertEquals(BackupPending.NONE,target.api.pending())
        } }
    }

    companion object {
        private fun defaultPersonal() = setOf(BackupScope.PREFERENCES,BackupScope.HISTORY,BackupScope.BOOKMARKS)
        private fun row(id: String, at: Long) = LocalReadingRecord("guest","comic","book",id,"Chapter",page=3,updatedAt=at)
        private fun input(bytes: ByteArray): BackupInput {
            var offset = 0
            return BackupInput { max ->
                val end = minOf(bytes.size,offset+minOf(23,max))
                bytes.copyOfRange(offset,end).also { offset=end }
            }
        }
        private fun zipEntries(bytes: ByteArray): Map<String, ByteArray> = ZipInputStream(bytes.inputStream()).use { zip ->
            buildMap { while (true) { val entry = zip.nextEntry ?: break; put(entry.name,zip.readBytes()) } }
        }
    }
}
