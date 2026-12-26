package com.rchdliang.copymanga_neo.multiplatform.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.rchdliang.copymanga_neo.data.repository.portable.MemorySecureCredentialStorage
import com.rchdliang.copymanga_neo.data.local.portable.DocumentStorage
import com.rchdliang.copymanga_neo.data.local.portable.PortableNetworkLog
import com.rchdliang.copymanga_neo.data.local.portable.WebDavFailure
import com.rchdliang.copymanga_neo.data.local.portable.WebDavRead
import com.rchdliang.copymanga_neo.data.local.portable.WebDavTransport
import com.rchdliang.copymanga_neo.data.local.portable.parseWebDavPropfind
import com.rchdliang.copymanga_neo.data.local.portable.webDavRetryDelayMillis
import com.rchdliang.copymanga_neo.data.local.portable.gzipCompress
import com.rchdliang.copymanga_neo.data.local.portable.gzipDecompress
import com.rchdliang.copymanga_neo.data.local.portable.WEB_DAV_CHAPTER_SWITCH_DEBOUNCE_MILLIS
import com.rchdliang.copymanga_neo.data.local.portable.WEB_DAV_IMMEDIATE_DEBOUNCE_MILLIS
import com.rchdliang.copymanga_neo.data.local.portable.PortableShelfReading
import com.rchdliang.copymanga_neo.data.local.portable.DocumentStore
import com.rchdliang.copymanga_neo.data.remote.portable.NetworkDiagnostic
import com.rchdliang.copymanga_neo.data.logging.AppErrorLog
import com.rchdliang.copymanga_neo.data.logging.ErrorLogStore
import com.rchdliang.copymanga_neo.data.logging.ErrorLogTest
import com.rchdliang.copymanga_neo.data.local.portable.PortableLocalReading
import com.rchdliang.copymanga_neo.data.local.portable.WEB_DAV_CHECKPOINT
import com.rchdliang.copymanga_neo.data.local.portable.backupDocument
import com.rchdliang.copymanga_neo.data.local.portable.AppDocumentStorage
import com.rchdliang.copymanga_neo.data.repository.portable.ProtectedStringStorage
import com.rchdliang.copymanga_neo.data.repository.portable.SecureCredentialStorage
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.repository.BackupInput
import com.rchdliang.copymanga_neo.domain.repository.BackupScope
import com.rchdliang.copymanga_neo.domain.repository.RestoreMode
import com.rchdliang.copymanga_neo.multiplatform.platform.createDesktopHttpClient
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ProvideWindowsWindowInput
import com.rchdliang.copymanga_neo.multiplatform.ui.components.WindowsTextClipboard
import com.rchdliang.copymanga_neo.multiplatform.ui.profile.DataSettingsPage
import com.rchdliang.copymanga_neo.multiplatform.ui.profile.WebDavSettingsSection
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

class WebDavSyncTest {
    private val index = "copymanga-neo-sync-v1.json"
    private val baseFile = "copymanga-neo-base-v1.json"
    private enum class MoveFailure { BEFORE_STORE, AFTER_STORE }
    private val temporaryName = Regex("copymanga-neo-[0-9a-f]{32}\\.tmp")
    private val deviceName = Regex("copymanga-neo-device-[0-9a-f]{32}\\.json\\.gz")
    private val password = "synthetic-webdav-password"
    private val sample = LocalReadingRecord("guest", "comic", "comic", "one", "第一话", page = 2, updatedAt = 10)
    private val note = NovelAnnotation("id", "user:alice", RequestMode.WEB.name, "novel", "vol", "卷", "正文",
        NovelTextRange(0, 0, 0, 2), createdAt = 10)

    /** A loopback WebDAV collection with authenticated creation and conditional member operations. */
    private inner class Dav : AutoCloseable {
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        private val executor = Executors.newCachedThreadPool()
        val directory = "http://127.0.0.1:${server.address.port}/dav/sync%20root/"
        private val appPath = "/dav/sync root/CopyManga Neo/"
        private val encodedAppPath = "/dav/sync%20root/CopyManga%20Neo/"
        private val requested = mutableListOf<Pair<String, String>>()
        @Volatile var collectionExists = false
        @Volatile var createError: Int? = null
        val puts = AtomicInteger()
        val gets = AtomicInteger()
        val propfinds = AtomicInteger()
        private val files = mutableMapOf<String, ByteArray>()
        private val nextTag = AtomicInteger()
        private val revisions = mutableMapOf<String, Int>()
        private val written = mutableListOf<Pair<String, Int>>()
        private val downloaded = mutableListOf<Pair<String, Int>>()
        private fun decodeBody(name: String, bytes: ByteArray): String =
            if (name.endsWith(".gz")) {
                try { gzipDecompress(bytes, 48 * 1024 * 1024).decodeToString() }
                catch (_: Exception) { bytes.decodeToString() }
            } else bytes.decodeToString()
        val content: String? get() = synchronized(this) {
            files.entries.filter { deviceName.matches(it.key) }.joinToString("\n") { decodeBody(it.key, it.value) }.ifEmpty { null }
        }
        fun deviceNames(): List<String> = synchronized(this) { files.keys.filter(deviceName::matches).sorted() }
        fun body(name: String): String? = synchronized(this) { files[name]?.let { decodeBody(name, it) } }
        fun rawBytes(name: String): ByteArray? = synchronized(this) { files[name]?.copyOf() }
        fun writes() = synchronized(this) { written.toList() }
        fun reads() = synchronized(this) { downloaded.toList() }
        fun requests() = synchronized(this) { requested.toList() }
        fun hasTemps() = synchronized(this) { files.keys.any(temporaryName::matches) }
        @Volatile var rejectMove = false
        @Volatile var corruptUpload = false
        @Volatile var onUpload: (() -> Unit)? = null
        @Volatile var weakTag = false
        @Volatile var writers: CountDownLatch? = null
        @Volatile var beforeMove: (() -> Unit)? = null
        @Volatile var failedMove: MoveFailure? = null
        init {
            server.executor = executor
            server.createContext("/dav/") { exchange -> exchange.use(::handle) }
            server.start()
        }
        private fun handle(request: HttpExchange) {
            val path = request.requestURI.path
            synchronized(this) { requested += request.requestMethod to request.requestURI.rawPath }
            val auth = "Basic " + Base64.getEncoder().encodeToString("sync:$password".toByteArray())
            if (request.requestHeaders.getFirst("Authorization") != auth || request.requestHeaders.containsKey("Cookie")) {
                request.sendResponseHeaders(401, -1)
                return
            }
            if (path == appPath && request.requestMethod == "MKCOL") {
                synchronized(this) {
                    val status = createError ?: if (collectionExists) 405 else 201
                    if (status == 201) collectionExists = true
                    request.sendResponseHeaders(status, -1)
                }
                return
            }
            if (path == appPath && request.requestMethod == "PROPFIND") {
                synchronized(this) {
                    propfinds.incrementAndGet()
                    if (!collectionExists) {
                        request.sendResponseHeaders(404, -1)
                        return
                    }
                    fun tag(name: String) = (if (weakTag) "W/" else "") + "\"${revisions[name] ?: 0}\""
                    val body = buildString {
                        append("""<?xml version="1.0" encoding="utf-8"?><D:multistatus xmlns:D="DAV:">""")
                        append("<D:response><D:href>$encodedAppPath</D:href><D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>")
                        for (name in files.keys.sorted()) {
                            val etagXml = tag(name).replace("\"", "&quot;")
                            append("<D:response><D:href>$encodedAppPath$name</D:href><D:propstat><D:prop><D:getetag>$etagXml</D:getetag><D:resourcetype/></D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>")
                        }
                        append("</D:multistatus>")
                    }.toByteArray()
                    request.responseHeaders.set("Content-Type", "application/xml; charset=utf-8")
                    request.sendResponseHeaders(207, body.size.toLong())
                    request.responseBody.write(body)
                }
                return
            }
            val filename = path.removePrefix(appPath)
            val temporary = temporaryName.matches(filename)
            val allowed = temporary || deviceName.matches(filename) || filename in setOf(index, baseFile)
            if (!path.startsWith(appPath) || !allowed || !collectionExists) {
                request.sendResponseHeaders(if (request.requestMethod == "PUT") 409 else 404, -1)
                return
            }
            val destinationUrl = request.requestHeaders.getFirst("Destination")
            val target = destinationUrl?.let { java.net.URI(it).path.removePrefix(appPath) }
            if (request.requestMethod == "MOVE" && target != null && deviceName.matches(target)) {
                writers?.let { it.countDown(); check(it.await(10, TimeUnit.SECONDS)) }
                beforeMove?.invoke()
            }
            if (request.requestMethod == "PUT" && temporary && (request.requestHeaders.getFirst("Content-Length")?.toInt() ?: 0) > 2) {
                onUpload?.invoke()
            }
            synchronized(this) {
                fun tag(name: String) = (if (weakTag) "W/" else "") + "\"${revisions[name] ?: 0}\""
                when (request.requestMethod) {
                    "GET" -> {
                        gets.incrementAndGet()
                        val bytes = files[filename]
                        if (bytes == null) request.sendResponseHeaders(404, -1)
                        else if (request.requestHeaders.getFirst("If-None-Match") == tag(filename)) request.sendResponseHeaders(304, -1)
                        else {
                            downloaded += filename to bytes.size
                            request.responseHeaders.set("ETag", tag(filename))
                            request.sendResponseHeaders(200, bytes.size.toLong())
                            request.responseBody.write(bytes)
                        }
                    }
                    "PUT" -> {
                        if (!temporary || request.requestHeaders.getFirst("If-None-Match") != "*" || filename in files) {
                            request.sendResponseHeaders(412, -1)
                            return
                        }
                        val bytes = request.requestBody.readAllBytes()
                        replace(if (corruptUpload && bytes.size > 2) ByteArray(0) else bytes, filename)
                        request.responseHeaders.set("ETag", tag(filename))
                        request.sendResponseHeaders(201, -1)
                    }
                    "DELETE" -> {
                        check(temporary)
                        val deleted = files.remove(filename) != null
                        request.sendResponseHeaders(if (deleted) 204 else 404, -1)
                    }
                    "MOVE" -> {
                        check(temporary && target != null)
                        val publish = deviceName.matches(target)
                        check(publish || temporaryName.matches(target))
                        if (rejectMove) {
                            request.sendResponseHeaders(405, -1)
                            return
                        }
                        // Simulate Koofr / Nutstore rejecting WebDAV If header on MOVE.
                        if (request.requestHeaders.containsKey("If")) {
                            request.sendResponseHeaders(412, -1)
                            return
                        }
                        if (request.requestHeaders.getFirst("Overwrite") != "T") {
                            request.sendResponseHeaders(412, -1)
                            return
                        }
                        val failure = if (publish) failedMove.also { failedMove = null } else null
                        if (failure == MoveFailure.BEFORE_STORE) {
                            request.sendResponseHeaders(503, -1)
                            return
                        }
                        val create = target !in files
                        val value = files.remove(filename) ?: return request.sendResponseHeaders(404, -1)
                        replace(value, target)
                        if (publish) {
                            written += target to value.size
                            puts.incrementAndGet()
                        }
                        if (failure == MoveFailure.AFTER_STORE) {
                            request.sendResponseHeaders(503, -1)
                            return
                        }
                        request.sendResponseHeaders(if (create) 201 else 204, -1)
                    }
                    else -> request.sendResponseHeaders(405, -1)
                }
            }
        }
        fun replace(bytes: ByteArray, name: String = index) = synchronized(this) {
            collectionExists = true
            files[name] = bytes
            revisions[name] = nextTag.incrementAndGet()
        }
        fun replace(text: String, name: String = index) = replace(text.encodeToByteArray(), name)
        override fun close() { server.stop(0); executor.shutdownNow() }
    }

    private inner class Devices(val dav: Dav) {
        val root = Files.createTempDirectory("cmp-webdav-")
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val graphs = mutableListOf<PortableAppGraph>()
        suspend fun open(name: String, secure: ProtectedStringStorage? = null,
            wrapStorage: (DocumentStorage) -> DocumentStorage = { it }): AppRepositories {
            val base = services(root.resolve(name))
            val options = base.copy(documents = wrapStorage(base.documents),
                secureCredentials = object : SecureCredentialStorage by MemorySecureCredentialStorage() {
                    override val webDav = secure
                },
                createHttpClient = { _, _ -> createDesktopHttpClient(NetworkSettings(proxyMode = ProxyMode.DIRECT), 10) }
            )
            return PortableAppGraph.create(options, scope).also(graphs::add).repositories
        }
        suspend fun connect(r: AppRepositories, automatic: Boolean = false) =
            r.webDav.configure(dav.directory, "sync", password, automatic).getOrThrow()
        suspend fun close() {
            graphs.forEach { it.shutdown() }
            scope.cancel()
            root.toFile().deleteRecursively()
        }
    }

    private fun exercise(test: suspend Devices.() -> Unit) = runBlocking {
        Dav().use { dav ->
            val devices = Devices(dav)
            try { withTimeout(30_000) { devices.test() } } finally { devices.close() }
        }
    }

    @Test fun twoDevicesMergeOfflineChangesAndDeletionsThroughLiveRepositories() = exercise {
        val a = open("a")
        val b = open("b")
        a.localReading.record(sample)
        a.readingProgress.recordRead("guest", "comic", "one", "第一话", "default")
        a.readingProgress.progress.first { it.records["comic"]?.chapterUuid == "one" }
        a.localReading.toggleBookmark(sample).getOrThrow()
        a.annotations.save(note).getOrThrow()
        a.readerPreferences.updateComic("comic") { it.copy(pageScale = "FIT_HEIGHT") }.getOrThrow()
        a.appSettings.setCredentialExportPassword(true).getOrThrow()
        b.localReading.record(sample.copy(owner = "user:alice", kind = "novel", character = 13))
        b.novelPreferences.update(NovelReaderPreferences(fontSize = 24f)).getOrThrow()
        connect(a)
        connect(b)
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        a.webDav.sync().getOrThrow()
        assertEquals(2, a.localReading.snapshot.value.records.size)
        assertEquals(13, a.localReading.latest("user:alice", "novel", "comic")?.character)
        assertEquals(2, b.localReading.latest("guest", "comic", "comic")?.page)
        assertFalse(b.readingProgress.progress.first { it.records.containsKey("comic") }.records.getValue("comic").pendingSync)
        assertEquals(sample, b.localReading.snapshot.value.bookmarks.single())
        assertEquals(listOf(note), b.annotations.annotations.first())
        assertEquals(18f, a.novelPreferences.settings.first().fontSize)
        assertEquals("FIT_SCREEN", b.readerPreferences.comicPreferences("comic").first().pageScale)
        assertFalse(b.appSettings.settings.first().includePasswordInCredentialExport)
        assertTrue(a.appSettings.settings.first().includePasswordInCredentialExport)
        b.localReading.removeBookmark(sample).getOrThrow()
        b.localReading.removeHistory(sample).getOrThrow()
        b.annotations.remove(note).getOrThrow()
        a.novelPreferences.update(a.novelPreferences.settings.first().copy(fontWeight = 600)).getOrThrow()
        b.novelPreferences.update(b.novelPreferences.settings.first().copy(fontSize = 26f)).getOrThrow()
        b.webDav.sync().getOrThrow()
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        assertTrue(a.annotations.annotations.first().isEmpty())
        assertTrue(a.localReading.snapshot.value.bookmarks.isEmpty())
        assertNull(a.localReading.latest("guest", "comic", "comic"))
        assertEquals(18f, a.novelPreferences.settings.first().fontSize)
        assertEquals(400, b.novelPreferences.settings.first().fontWeight)
        for (name in dav.deviceNames()) {
            assertFalse(dav.body(name).orEmpty().contains("reader-settings"))
            assertFalse(dav.body(name).orEmpty().contains("theme-blacklist"))
        }
        assertFalse(dav.content.orEmpty().contains(password))
        assertFalse(a.backup.exportUserData().getOrThrow().contains("webdav", ignoreCase = true))
        val count = dav.puts.get()
        a.webDav.sync().getOrThrow()
        assertEquals(count, dav.puts.get())
    }

    @Test fun blacklistMergesOfflineEditsWithoutSharingPreferencesOrRevivingRemovedBooks() = exercise {
        val a = open("a")
        val b = open("b")
        val stale = open("stale")
        val tag = com.rchdliang.copymanga_neo.domain.model.Theme("测试", "test")
        a.blacklist.setEnabled(false).getOrThrow()
        a.blacklist.setHideBlocked(true).getOrThrow()
        a.blacklist.setBlocked(tag, true).getOrThrow()
        a.blacklist.setComicBlocked("same", "漫画", true).getOrThrow()
        b.blacklist.setNovelBlocked("same", "小说", true).getOrThrow()
        for (device in listOf(a, b, stale)) {
            connect(device)
            device.webDav.sync().getOrThrow()
        }
        assertEquals(listOf(tag), b.blacklist.blockedThemes.first())
        assertTrue(b.blacklist.isEnabled.first())
        assertFalse(b.blacklist.hideBlocked.first())
        assertEquals("漫画", b.blacklist.blockedComics.first()["same"])
        b.blacklist.setComicBlocked("same", "", false).getOrThrow()
        b.blacklist.setBlocked(tag, false).getOrThrow()
        b.webDav.sync().getOrThrow()
        a.webDav.sync().getOrThrow()
        assertTrue(a.blacklist.blockedThemes.first().isEmpty())
        assertTrue(a.blacklist.blockedComics.first().isEmpty())
        assertEquals("小说", a.blacklist.blockedNovels.first()["same"])
        assertFalse(a.blacklist.isEnabled.first())
        assertTrue(a.blacklist.hideBlocked.first())
        val fresh = open("fresh")
        connect(fresh)
        fresh.webDav.sync().getOrThrow()
        assertTrue(fresh.blacklist.blockedComics.first().isEmpty())
        assertTrue(fresh.blacklist.blockedThemes.first().isEmpty())
        stale.webDav.sync().getOrThrow()
        assertTrue(stale.blacklist.blockedComics.first().isEmpty())
        stale.blacklist.setComicBlocked("same", "重新屏蔽", true).getOrThrow()
        stale.webDav.sync().getOrThrow()
        a.webDav.sync().getOrThrow()
        assertEquals("重新屏蔽", a.blacklist.blockedComics.first()["same"])
        val count = dav.puts.get()
        a.blacklist.setHideBlocked(false).getOrThrow()
        a.blacklist.setEnabled(true).getOrThrow()
        a.webDav.sync().getOrThrow()
        assertEquals(count, dav.puts.get())
        for (name in dav.deviceNames()) {
            val body = assertNotNull(dav.body(name))
            assertFalse(body.contains("hideBlocked"))
            assertFalse(body.contains("enabled"))
        }
    }

    @Test fun freshSyncUsesOnlyTheApplicationFolderAndFormatTwo() = exercise {
        val first = open("first")
        first.localReading.toggleBookmark(sample).getOrThrow()
        connect(first)
        first.webDav.sync().getOrThrow()

        val requests = dav.requests()
        val folder = "/dav/sync%20root/CopyManga%20Neo/"
        val creation = requests.indexOf("MKCOL" to folder)
        val firstWrite = requests.indexOfFirst { it.first == "PUT" }
        assertTrue(creation >= 0 && firstWrite > creation)
        assertTrue(requests.all { it.second == folder ||
            temporaryName.matches(it.second.removePrefix(folder)) ||
            deviceName.matches(it.second.removePrefix(folder)) })
        assertTrue(requests.filter { it.first == "PUT" || it.first == "DELETE" }
            .all { temporaryName.matches(it.second.removePrefix(folder)) })
        assertFalse(dav.hasTemps())
        val deviceFile = dav.deviceNames().single()
        val file = Json.parseToJsonElement(assertNotNull(dav.body(deviceFile))).jsonObject
        assertEquals(2, file.getValue("version").jsonPrimitive.int)

        val second = open("explicit-folder")
        second.webDav.configure(dav.directory + "CopyManga%20Neo/", "sync", password, false).getOrThrow()
        second.webDav.sync().getOrThrow()
        assertEquals(sample, second.localReading.snapshot.value.bookmarks.single())
        second.webDav.sync().getOrThrow()
        assertEquals(1, dav.requests().count { it.first == "MKCOL" })
        assertTrue(dav.requests().all { it.second.startsWith(folder) && !it.second.removePrefix(folder).contains('/') })
    }

    private suspend fun replaceHistoryFrom(source: AppRepositories, target: AppRepositories) {
        val output = java.io.ByteArrayOutputStream()
        source.backup.scoped.export(setOf(BackupScope.HISTORY), "") { output.write(it) }
        val bytes = output.toByteArray()
        fun input(): BackupInput {
            val stream = bytes.inputStream()
            return BackupInput { stream.readNBytes(it) }
        }
        val backup = target.backup.scoped
        backup.restore(input(), backup.inspect(input()), mapOf(BackupScope.HISTORY to RestoreMode.REPLACE), "")
    }

    @Test fun restoringHistoryPreservesRemoteDeletionInUntouchedAnnotations() = exercise {
        val a = open("a")
        val b = open("b")
        connect(a); connect(b)
        a.annotations.save(note).getOrThrow()
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        b.annotations.remove(note).getOrThrow()
        b.webDav.sync().getOrThrow()
        replaceHistoryFrom(b, a)
        val restarted = open("a")
        connect(restarted)
        restarted.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        assertTrue(restarted.annotations.annotations.first().isEmpty())
        assertTrue(b.annotations.annotations.first().isEmpty())
    }

    @Test fun pendingReplayHonorsReplacedHistoryAndKeepsUnselectedAnnotations() = exercise {
        val a = open("a")
        val b = open("b") { disk -> object : DocumentStorage by disk {
            override suspend fun write(key: String, value: String) {
                if (key == "reading-progress.json") error("simulated storage failure")
                disk.write(key, value)
            }
        } }
        connect(a); connect(b)
        a.annotations.save(note).getOrThrow()
        a.readingProgress.recordRead("guest", "book", "one", "第一话", "default")
        a.readingProgress.progress.first { "book" in it.records }
        a.webDav.sync().getOrThrow()
        assertTrue(b.webDav.sync().isFailure)
        replaceHistoryFrom(open("empty"), b)
        val restarted = open("b")
        connect(restarted)
        restarted.webDav.sync().getOrThrow()
        a.webDav.sync().getOrThrow()
        assertEquals(listOf(note), restarted.annotations.annotations.first())
        restarted.readingProgress.progress.first { it.isReady && it.records.isEmpty() }
        a.readingProgress.progress.first { it.isReady && it.records.isEmpty() }
    }

    @Test fun offlineSelectionsWithDifferentIdsMergeIntoOneRemovableAnnotation() = exercise {
        val a = open("a")
        val b = open("b")
        connect(a); connect(b)
        a.annotations.save(note).getOrThrow()
        val latest = note.copy(id = "other-id", mode = RequestMode.OFFICIAL_APP.name, note = "后来补充", updatedAt = 15)
        b.annotations.save(latest).getOrThrow()
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        a.webDav.sync().getOrThrow()
        assertEquals(listOf(latest), a.annotations.annotations.first())
        a.annotations.remove(latest).getOrThrow()
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        assertTrue(b.annotations.annotations.first().isEmpty())
    }

    @Test fun laterOfflineNovelReadKeepsItsCaughtUpStateAfterAnotherDeviceClearsHistory() = exercise {
        val key = ShelfReadingKey("guest", RequestMode.WEB, "novel", "book")
        suspend fun seedOfflineShelf(device: String, chapter: String, time: Long) {
            val record = ShelfReadingRecord(key).read(chapter, chapter, true, time)
                .observeCatalog(listOf(ShelfChapter(chapter, chapter, latest = true)))
            val shelf = ShelfReadingSnapshot(mapOf(key.id to record))
            AppDocumentStorage(root.resolve(device).toString())
                .write("shelf-reading.json", backupDocument("shelf-reading.json", shelf))
        }
        seedOfflineShelf("a", "v1", 1)
        val a = open("a")
        val b = open("b")
        connect(a); connect(b)
        val firstVolume = sample.copy(kind = "novel", path = "book", chapter = "v1", completed = true)
        a.localReading.record(firstVolume)
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        a.localReading.clearHistory("guest").getOrThrow()
        a.shelfReading.snapshot.first { it.records.isEmpty() }
        a.webDav.sync().getOrThrow()
        val cutoff = a.localReading.snapshot.value.clearedOwners.getValue("guest")
        while (System.currentTimeMillis() <= cutoff) delay(2)
        seedOfflineShelf("b", "v2", System.currentTimeMillis())
        val offline = open("b")
        connect(offline)
        offline.localReading.record(firstVolume.copy(chapter = "v2"))
        offline.webDav.sync().getOrThrow()
        a.webDav.sync().getOrThrow()
        assertEquals("v2", a.localReading.latest("guest", "novel", "book")?.chapter)
        assertEquals(ShelfReadingStatus.CAUGHT_UP, a.shelfReading.snapshot.value.records.getValue(key.id).status)
    }

    @Test fun ignoresUnsafeMoveServersAndRejectsTruncatedTemporaryCopies() = exercise {
        val original = open("original")
        connect(original)
        original.webDav.sync().getOrThrow()
        val previous = assertNotNull(dav.content)
        val a = open("new")
        connect(a)
        a.annotations.save(note).getOrThrow()
        dav.rejectMove = true
        assertContains(a.webDav.sync().exceptionOrNull()?.message.orEmpty(), "MOVE")
        assertEquals(previous, dav.content)
        assertFalse(dav.hasTemps())
        dav.rejectMove = false
        dav.corruptUpload = true
        assertContains(a.webDav.sync().exceptionOrNull()?.message.orEmpty(), "校验失败")
        assertEquals(previous, dav.content)
        assertFalse(dav.hasTemps())
        dav.corruptUpload = false
        a.webDav.sync().getOrThrow()
        original.webDav.sync().getOrThrow()
        assertEquals(note, original.annotations.annotations.first().single())
    }

    @Test fun leavingForegroundDuringUploadFinishesOnlyTheCurrentPublication() = exercise {
        val a = open("tablet")
        connect(a, automatic = true)
        a.webDav.sync().getOrThrow()
        a.annotations.save(note).getOrThrow()
        val logs = a.networkLog as PortableNetworkLog
        logs.setEnabled(true)
        val uploading = CompletableDeferred<Unit>()
        val resume = CountDownLatch(1)
        dav.onUpload = { uploading.complete(Unit); check(resume.await(8, TimeUnit.SECONDS)) }
        coroutineScope {
            val foreground = launch { a.webDav.runWhileForeground() }
            try {
                uploading.await()
                foreground.cancel()
                yield()
                assertFalse(foreground.isCompleted)
            } finally {
                resume.countDown()
            }
            foreground.join()
        }
        assertContains(assertNotNull(dav.content), note.text)
        assertFalse(dav.hasTemps())
        withTimeout(5_000) {
            while (true) {
                val out = StringBuilder()
                logs.exportChunks { out.append(it.decodeToString()) }.getOrThrow()
                if ("foreground_exit" in out && "\"method\":\"MOVE\"" in out && "foreground_enter" in out) break
                delay(20)
            }
        }
        val count = dav.puts.get()
        a.webDav.sync().getOrThrow()
        assertEquals(count, dav.puts.get())
    }

    @Test fun publicationTimeoutIsReportedBeforeCancellationAndKeepsOldIndex() = exercise {
        val a = open("a")
        connect(a)
        a.webDav.sync().getOrThrow()
        val targetName = dav.deviceNames().single()
        val previous = assertNotNull(dav.body(targetName))
        val events = java.util.concurrent.CopyOnWriteArrayList<NetworkDiagnostic>()
        val client = createDesktopHttpClient(NetworkSettings(proxyMode = ProxyMode.DIRECT), 10)
        val transport = WebDavTransport({ events.add(it) }, publicationTimeoutMillis = 700) { client }
        val directory = dav.directory + "CopyManga%20Neo/"
        try {
            assertTrue(transport.read(directory, "sync", password, targetName, null) is WebDavRead.File)
            dav.beforeMove = { Thread.sleep(1600) }
            val error = assertFailsWith<WebDavFailure> {
                transport.writeAtomic(directory, "sync", password, targetName, previous.encodeToByteArray())
            }
            assertEquals("publish_timeout", error.reason)
            assertTrue(events.any { it.method == "MOVE" && it.phase == "failure" && it.outcomeUnknown })
            assertEquals(previous, dav.body(targetName))
        } finally {
            client.close()
        }
    }

    @Test fun racingWritersNeverConflictAndPageTurnsDuringPutSurvive() = exercise {
        val a = open("a")
        val b = open("b")
        connect(a)
        connect(b)
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        a.annotations.save(note).getOrThrow()
        b.localReading.toggleBookmark(sample).getOrThrow()
        dav.writers = CountDownLatch(2)
        coroutineScope { awaitAll(async { a.webDav.sync().getOrThrow() }, async { b.webDav.sync().getOrThrow() }) }
        assertFalse(dav.hasTemps())
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        assertEquals(note, b.annotations.annotations.first().single())
        assertEquals(sample, a.localReading.snapshot.value.bookmarks.single())
        a.localReading.record(sample.copy(page = 4))
        dav.beforeMove = {
            dav.beforeMove = null
            a.localReading.record(sample.copy(page = 7))
            runBlocking { a.localReading.flush().getOrThrow() }
        }
        a.webDav.sync().getOrThrow()
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        assertEquals(7, b.localReading.latest("guest", "comic", "comic")?.page)
    }

    @Test fun deniedCollectionCreationCanRetryWithAnExistingEmptyFolder() = exercise {
        val app = open("retry")
        app.localReading.toggleBookmark(sample).getOrThrow()
        connect(app)
        dav.createError = 403
        val error = app.webDav.sync().exceptionOrNull()
        assertContains(assertNotNull(error?.message), "403")
        assertEquals(0, dav.puts.get())
        assertNull(dav.content)
        assertEquals(sample, app.localReading.snapshot.value.bookmarks.single())

        dav.createError = null
        dav.collectionExists = true
        app.webDav.sync().getOrThrow()
        assertEquals(1, dav.deviceNames().size)
        assertEquals(1, dav.requests().count { it.first == "MKCOL" })
    }

    @Test fun lostMoveAcknowledgementDistinguishesUnsentEditsFromSubsequentRemoteDeletion() = exercise {
        val a = open("a")
        val b = open("b")
        connect(a)
        connect(b)
        a.annotations.save(note).getOrThrow()
        dav.failedMove = MoveFailure.BEFORE_STORE
        assertTrue(a.webDav.sync().isFailure)
        assertNull(dav.content)
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        assertEquals(note, b.annotations.annotations.first().single())

        val other = note.copy(id = "other", range = NovelTextRange(1, 0, 1, 2))
        a.annotations.save(other).getOrThrow()
        dav.failedMove = MoveFailure.AFTER_STORE
        assertTrue(a.webDav.sync().isFailure)
        b.webDav.sync().getOrThrow()
        assertEquals(2, b.annotations.annotations.first().size)
        b.annotations.remove(other).getOrThrow()
        b.webDav.sync().getOrThrow()

        val restarted = open("a")
        connect(restarted)
        restarted.webDav.sync().getOrThrow()
        assertEquals(listOf(note), restarted.annotations.annotations.first())
    }

    @Test fun exportedLogsLinkEmptyIndexToItsRequestWithoutLeakingPrivateData() = exercise {
        AppErrorLog.install(ErrorLogStore(ErrorLogTest.MemoryFiles()), "test")
        val a = open("a")
        val b = open("b")
        connect(a)
        connect(b)
        val logs = a.networkLog as PortableNetworkLog
        logs.setEnabled(true)
        a.localReading.record(sample.copy(title = "private-title"))
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        val peerFile = dav.deviceNames().single { it != dav.writes().first().first }
        val putsBefore = dav.puts.get()
        val original = requireNotNull(dav.body(peerFile))
        dav.replace("", peerFile)
        assertContains(a.webDav.sync().exceptionOrNull()?.message.orEmpty(), "0 字节")
        assertEquals(putsBefore, dav.puts.get())
        dav.replace(gzipCompress(original.replace("\"version\":2", "\"version\":99").encodeToByteArray()), peerFile)
        assertTrue(a.webDav.sync().isFailure)
        dav.replace("<html>private-content</html>", peerFile)
        assertTrue(a.webDav.sync().isFailure)
        a.webDav.configure(dav.directory, "private-user", password, false).getOrThrow()
        assertTrue(a.webDav.sync().isFailure)

        val errors = AppErrorLog.export().getOrThrow().decodeToString()
        assertContains(errors, "WebDAV")
        assertContains(errors, "unsupported_version_99")
        assertContains(errors, "markup_response")
        assertContains(errors, "http_401")
        val empty = errors.lineSequence().single { "empty_file" in it }
        val network = withTimeout(5_000) {
            var text: String
            do {
                val output = StringBuilder()
                logs.exportChunks { output.append(it.decodeToString()) }.getOrThrow()
                text = output.toString()
                if ("http_401" !in text) delay(20)
            } while ("http_401" !in text)
            text
        }
        val events = network.lineSequence().filter(String::isNotBlank).map { Json.parseToJsonElement(it).jsonObject }
            .filter { it["source"]?.jsonPrimitive?.content == "webdav" }.toList()
        assertTrue(events.any { it["method"]?.jsonPrimitive?.content == "MOVE" })
        assertTrue(events.any { it["method"]?.jsonPrimitive?.content == "PROPFIND" })
        assertFalse(network.contains(temporaryName))
        assertTrue(events.any { it["method"]?.jsonPrimitive?.content == "MKCOL" })
        val response = events.single { it["bytes"]?.jsonPrimitive?.int == 0 }
        assertEquals("response", response.getValue("phase").jsonPrimitive.content)
        assertEquals("manual", response.getValue("trigger").jsonPrimitive.content)
        assertEquals("GET", response.getValue("method").jsonPrimitive.content)
        assertEquals("/device.json.gz", response.getValue("endpoint").jsonPrimitive.content)
        assertEquals(200, response.getValue("status").jsonPrimitive.int)
        assertContains(empty, "operationId=" + response.getValue("operationId").jsonPrimitive.content)
        assertEquals(2, events.count { it.getValue("requestId") == response.getValue("requestId") })
        for (secret in listOf("private-content", "private-title", "private-user", password, "127.0.0.1", "/dav/", "Authorization")) {
            assertFalse(secret in errors || secret in network)
        }
        logs.setEnabled(false)
        logs.clear().getOrThrow()
        AppErrorLog.clear().getOrThrow()
        assertTrue(a.webDav.sync().isFailure)
        assertContains(AppErrorLog.export().getOrThrow().decodeToString(), "http_401")
        assertEquals(0L, logs.state.value.bytes)
    }

    @Test fun invalidPeerAndWeakEtagPreserveLocalCopyAndRecover() = exercise {
        val a = open("a")
        val b = open("b")
        connect(a)
        connect(b)
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        val peerFile = dav.deviceNames().single { it != dav.writes().first().first }
        val valid = requireNotNull(dav.rawBytes(peerFile))
        a.localReading.record(sample)
        dav.weakTag = true
        a.webDav.sync().getOrThrow()
        assertEquals(2, a.localReading.latest("guest", "comic", "comic")?.page)
        dav.replace("""{"format":"copymanga-neo-webdav-device","version":99,"writer":"00000000000000000000000000000000","revision":"00000000000000000000000000000000","updatedAt":1,"data":{}}""", peerFile)
        assertTrue(a.webDav.sync().isFailure)
        assertEquals(2, a.localReading.latest("guest", "comic", "comic")?.page)
        dav.weakTag = false
        dav.replace(valid, peerFile)
        a.webDav.sync().getOrThrow()
        assertNull(a.webDav.state.value.error)
    }

    @Test fun aNewReadAfterAnotherDevicesDeletionSurvivesTheCutoff() = exercise {
        val a = open("a")
        val b = open("b")
        connect(a)
        connect(b)
        a.localReading.record(sample)
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        a.localReading.clearHistory("guest").getOrThrow()
        a.webDav.sync().getOrThrow()
        val cutoff = a.localReading.snapshot.value.clearedOwners.getValue("guest")
        while (System.currentTimeMillis() <= cutoff) delay(2)
        b.localReading.record(sample.copy(page = 12))
        b.webDav.sync().getOrThrow()
        a.webDav.sync().getOrThrow()
        assertEquals(12, a.localReading.latest("guest", "comic", "comic")?.page)
        assertEquals(cutoff, b.localReading.snapshot.value.clearedOwners["guest"])
    }

    @Test fun interruptedLocalApplyRecoversOfflineAndPreservesLaterEdits() = exercise {
        val a = open("a")
        val b = open("b") { disk -> object : DocumentStorage by disk {
            override suspend fun write(key: String, value: String) {
                if (key == "reading-progress.json") error("simulated storage failure")
                disk.write(key, value)
            }
        } }
        connect(a)
        connect(b)
        a.annotations.save(note).getOrThrow()
        a.readingProgress.recordRead("guest", "book", "one", "第一话", "default")
        a.readingProgress.progress.first { it.records.containsKey("book") }
        a.webDav.sync().getOrThrow()
        assertTrue(b.webDav.sync().isFailure)
        b.annotations.save(note.copy(note = "本机新编辑", updatedAt = 20)).getOrThrow()
        val reads = dav.gets.get()
        val restarted = open("b")
        coroutineScope {
            val recovery = launch { restarted.webDav.runWhileForeground() }
            restarted.readingProgress.progress.first { it.records["book"]?.chapterUuid == "one" }
            recovery.cancelAndJoin()
        }
        assertEquals("本机新编辑", restarted.annotations.annotations.first().single().note)
        assertEquals(reads, dav.gets.get())
    }

    @Test fun scheduledManualRestoreSuspendsWebDavUntilCancelled() = exercise {
        val a = open("a")
        connect(a)
        a.backup.importUserData(a.backup.exportUserData().getOrThrow()).getOrThrow()
        assertTrue(a.webDav.sync().exceptionOrNull()?.message.orEmpty().contains("待恢复"))
        assertEquals(0, dav.gets.get())
        a.backup.cancelUserDataRestore().getOrThrow()
        a.webDav.sync().getOrThrow()
        assertEquals(1, dav.puts.get())
    }

    @Test fun idleSyncUsesSinglePropfindWithZeroDownloadsAndCompactCheckpoint() = exercise {
        val a = open("a")
        val b = open("b")
        connect(a)
        connect(b)
        val records = (0 until 2000).map { sample.copy(path = "series-$it", title = "测试作品 $it") }
        (a.localReading as PortableLocalReading).merge(LocalReadingSnapshot(records = records)).getOrThrow()
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        a.localReading.record(records.last().copy(page = 19))
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        assertEquals(2000, b.localReading.snapshot.value.records.size)
        assertEquals(19, b.localReading.latest("guest", "comic", "series-1999")?.page)
        val checkpointBytes = AppDocumentStorage(root.resolve("a").toString()).size(WEB_DAV_CHECKPOINT)
        assertTrue(checkpointBytes < 8192)
        val idleReads = dav.reads().size
        val idleGets = dav.gets.get()
        val idleWrites = dav.puts.get()
        val idlePropfinds = dav.propfinds.get()
        b.webDav.sync().getOrThrow()
        assertEquals(idlePropfinds + 1, dav.propfinds.get())
        assertEquals(idleGets, dav.gets.get())
        assertEquals(idleReads, dav.reads().size)
        assertEquals(idleWrites, dav.puts.get())
    }

    @Test fun oversizedMergedHistoryIsRejectedBeforePublishingItsRotation() = exercise {
        val a = open("a")
        val b = open("b")
        connect(a)
        connect(b)
        val chapterName = "n".repeat(8000)
        suspend fun addLibrary(app: AppRepositories, prefix: String) {
            val records = (0 until 550).map { sample.copy(path = "$prefix-$it", name = chapterName) }
            (app.localReading as PortableLocalReading).merge(LocalReadingSnapshot(records = records)).getOrThrow()
        }
        addLibrary(a, "a")
        a.webDav.sync().getOrThrow()
        val writes = dav.puts.get()
        val head = dav.deviceNames().associateWith { dav.body(it) }
        addLibrary(b, "b")
        assertTrue(b.webDav.sync().isFailure)
        assertEquals(writes, dav.puts.get())
        assertEquals(head, dav.deviceNames().associateWith { dav.body(it) })
        assertEquals(550, b.localReading.snapshot.value.records.size)
    }

    @Test fun threeDevicesPropagateDeletionsWithoutResurrection() = exercise {
        val a = open("a")
        val b = open("b")
        val c = open("c")
        connect(a); connect(b); connect(c)
        val firstNote = note
        val secondNote = note.copy(id = "n2", range = NovelTextRange(2, 0, 2, 4))
        a.annotations.save(firstNote).getOrThrow()
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        c.webDav.sync().getOrThrow()
        a.annotations.remove(firstNote).getOrThrow()
        a.webDav.sync().getOrThrow()
        b.annotations.save(secondNote).getOrThrow()
        b.webDav.sync().getOrThrow()
        c.webDav.sync().getOrThrow()
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        assertEquals(listOf(secondNote), a.annotations.annotations.first())
        assertEquals(listOf(secondNote), b.annotations.annotations.first())
        assertEquals(listOf(secondNote), c.annotations.annotations.first())
    }

    @Test fun ignoresCorruptedZeroByteLegacyV1FileAndMigratesCleanly() = exercise {
        dav.replace("", index)
        val a = open("a")
        connect(a)
        a.annotations.save(note).getOrThrow()
        a.webDav.sync().getOrThrow()
        assertEquals(1, dav.deviceNames().size)
        assertEquals(listOf(note), a.annotations.annotations.first())
    }

    @Test fun upgradesLegacyV1CheckpointFileCleanly() = exercise {
        val storage = AppDocumentStorage(root.resolve("legacy").toString())
        val legacyWriter = "0123456789abcdef0123456789abcdef"
        storage.write(
            WEB_DAV_CHECKPOINT,
            """{"format":"copymanga.document/$WEB_DAV_CHECKPOINT","schemaVersion":1,"payload":{"directory":"${dav.directory}CopyManga%20Neo/","username":"sync","etag":"\"old\"","pendingBase":null,"writer":"$legacyWriter","uploading":null,"head":{"format":"copymanga-neo-webdav","version":1,"revision":"$legacyWriter","base":null,"changes":{},"receipts":{},"compacting":false,"snapshot":null},"baseSlot":0}}"""
        )
        val app = open("legacy")
        connect(app)
        app.annotations.save(note).getOrThrow()
        app.webDav.sync().getOrThrow()
        assertEquals(listOf("copymanga-neo-device-$legacyWriter.json.gz"), dav.deviceNames())
        assertEquals(listOf(note), app.annotations.annotations.first())
    }

    @Test fun propfindXmlParserHandlesDifferentNamespacesAndDecodedPaths() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <multistatus xmlns="DAV:">
              <response>
                <href>/dav/Koofr/CopyManga%20Neo/</href>
                <propstat><prop><resourcetype><collection/></resourcetype></prop></propstat>
              </response>
              <response>
                <href>/dav/Koofr/CopyManga Neo/copymanga-neo-device-0123456789abcdef0123456789abcdef.json.gz</href>
                <propstat><prop><getetag>&quot;abc123&quot;</getetag><resourcetype/></prop></propstat>
              </response>
              <response>
                <href>https://app.koofr.net/dav/Koofr/CopyManga%20Neo/copymanga-neo-sync-v1.json</href>
                <propstat><prop><getetag>"def456"</getetag></prop></propstat>
              </response>
            </multistatus>
        """.trimIndent()
        val entries = parseWebDavPropfind(xml, "https://app.koofr.net/dav/Koofr/CopyManga%20Neo/")
        assertEquals(2, entries.size)
        assertEquals("copymanga-neo-device-0123456789abcdef0123456789abcdef.json.gz", entries[0].name)
        assertEquals("\"abc123\"", entries[0].etag)
        assertEquals("copymanga-neo-sync-v1.json", entries[1].name)
        assertEquals("\"def456\"", entries[1].etag)
    }

    @Test fun pagesAndDeviceSettingsStayLocalUntilAChapterChangeOrReaderExit() = exercise {
        val a = open("a")
        val b = open("b")
        connect(a, automatic = true)
        connect(b)
        coroutineScope {
            val foreground = launch { a.webDav.runWhileForeground() }
            val first = a.webDav.state.first { it.lastSuccessAt > 0 && !it.syncing }.lastSuccessAt
            val initialGets = dav.gets.get()
            a.localReading.record(sample)
            a.localReading.record(sample.copy(page = 7))
            a.localReading.flush().getOrThrow()
            a.novelPreferences.update(NovelReaderPreferences(fontSize = 27f, lineHeight = 2f)).getOrThrow()
            a.blacklist.setEnabled(false).getOrThrow()
            delay(2000)
            assertEquals(initialGets, dav.gets.get())
            assertEquals(7, a.localReading.latest("guest", "comic", "comic")?.page)
            // 切章使用 5 分钟防抖，短时间内不会立即上传。
            a.localReading.record(sample.copy(chapter = "two", page = 0))
            delay(2000)
            assertEquals(first, a.webDav.state.value.lastSuccessAt)
            a.localReading.record(sample.copy(chapter = "two", page = 14))
            // 退出阅读器（flushAsync）属于立即边界，会打断 5 分钟切章防抖并尽快上传。
            a.localReading.flushAsync()
            a.webDav.state.first { it.lastSuccessAt > first && !it.syncing }
            b.webDav.sync().getOrThrow()
            assertEquals(setOf("one", "two"), b.localReading.snapshot.value.records.map { it.chapter }.toSet())
            assertEquals(14, b.localReading.latest("guest", "comic", "comic")?.page)
            assertEquals(18f, b.novelPreferences.settings.first().fontSize)
            assertTrue(b.blacklist.isEnabled.first())
            foreground.cancelAndJoin()
        }
    }

    @Test fun foregroundSyncReactsToChangesAndChecksRemoteOnResume() = exercise {
        val a = open("a")
        val b = open("b")
        coroutineScope {
            var foreground = launch { a.webDav.runWhileForeground() }
            a.webDav.state.first { it.ready }
            assertEquals(0, dav.gets.get())
            connect(a, automatic = true)
            a.webDav.state.first { !it.syncing && it.lastSuccessAt > 0 }
            a.annotations.save(note).getOrThrow()
            while (dav.content?.contains(note.text) != true) delay(30)
            foreground.cancelAndJoin()
            connect(b)
            b.webDav.sync().getOrThrow()
            b.annotations.remove(note).getOrThrow()
            b.webDav.sync().getOrThrow()
            assertTrue(a.annotations.annotations.first().isNotEmpty())
            foreground = launch { a.webDav.runWhileForeground() }
            a.annotations.annotations.first { it.isEmpty() }
            a.webDav.setAutomatic(false).getOrThrow()
            foreground.cancelAndJoin()
            val count = dav.gets.get()
            foreground = launch { a.webDav.runWhileForeground() }
            a.appSettings.setThemeMode(AppThemeMode.DARK).getOrThrow()
            delay(100)
            assertEquals(count, dav.gets.get())
            foreground.cancelAndJoin()
        }
    }

    @Test fun nativeCredentialsRestoreAndSessionOnlyHostRequiresPasswordAgain() = exercise {
        val keyring = object : ProtectedStringStorage {
            var envelope: String? = null
            override suspend fun readEnvelope() = envelope
            override suspend fun writeEnvelope(value: String) { envelope = value }
        }
        connect(open("native", keyring))
        val reopened = open("native", keyring)
        reopened.webDav.sync().getOrThrow()
        assertTrue(reopened.webDav.configure(dav.directory + "other/", "sync", null, false).isFailure)
        connect(open("no-keyring"))
        val sessionOnly = open("no-keyring")
        assertTrue(sessionOnly.webDav.sync().isFailure)
        assertEquals(dav.directory, sessionOnly.webDav.state.value.settings.directory)
        Files.walk(root).use { paths ->
            paths.filter { Files.isRegularFile(it) && it.toString().endsWith(".json") }
                .forEach { assertFalse(Files.readString(it).contains(password)) }
        }
        reopened.webDav.disconnect().getOrThrow()
        assertFalse(keyring.envelope.orEmpty().contains(password))
        assertTrue(open("native", keyring).webDav.sync().isFailure)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun connectionCanBeConfiguredAndSyncedFromDataSettings() = exercise {
        val repository = open("ui").webDav
        runSkikoComposeUiTest(size = Size(460f, 840f)) {
            var nativeText = ""
            val nativeReads = AtomicInteger()
            val emptyClipboard = object : Clipboard {
                override suspend fun getClipEntry(): ClipEntry? = null
                override suspend fun setClipEntry(clipEntry: ClipEntry?) = Unit
            }
            val windowsClipboard = WindowsTextClipboard(emptyClipboard,
                { nativeReads.incrementAndGet(); Result.success(nativeText) },
                { nativeText = it.orEmpty() }, { 1 }, { nativeText.isNotEmpty() }, { error(it) })
            setContent {
                ProvideWindowsWindowInput(windowsClipboard) {
                    MaterialTheme { DataSettingsPage(webDavSection = { WebDavSettingsSection(repository) }) }
                }
            }
            val shortcut = if (System.getProperty("os.name").startsWith("Mac", true)) Key.MetaLeft else Key.CtrlLeft
            fun SemanticsNodeInteraction.shortcut(key: Key) = performKeyInput {
                keyDown(shortcut)
                pressKey(key)
                keyUp(shortcut)
            }
            fun SemanticsNodeInteraction.paste(text: String, expectedLength: Int = text.length) {
                runOnIdle { nativeText = text }
                val previousReads = nativeReads.get()
                shortcut(Key.V)
                waitUntil("The focused editor reads the Windows clipboard", timeoutMillis = 5_000) {
                    nativeReads.get() > previousReads
                }
                waitUntil("Pasted text is present in the editor", timeoutMillis = 5_000) {
                    fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].length == expectedLength
                }
            }
            val automatic = onNodeWithText("自动同步")
            val syncNow = onNodeWithContentDescription("立即同步")
            automatic.performScrollTo().assertIsDisplayed().assertIsNotEnabled().assertIsOff()
            syncNow.assertIsNotEnabled()
            onNodeWithText("未配置 WebDAV 服务器").assertIsDisplayed()
            onNodeWithText("连接设置").performScrollTo().performClick()
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("WebDAV 连接").fetchSemanticsNodes().isNotEmpty() }
            val directory = onNode(hasSetTextAction() and hasText("WebDAV 目录地址")).performClick()
            directory.performTextInput("旧地址")
            directory.shortcut(Key.A)
            directory.paste(dav.directory)
            directory.assertTextContains(dav.directory)
            val user = onNode(hasSetTextAction() and hasText("用户名")).performClick()
            user.performTextInput("sc")
            user.performKeyInput { pressKey(Key.DirectionLeft) }
            user.paste("yn", expectedLength = 4)
            user.assertTextContains("sync")
            user.shortcut(Key.A)
            user.shortcut(Key.X)
            waitUntil(timeoutMillis = 5_000) { nativeText == "sync" }
            user.shortcut(Key.V)
            user.assertTextContains("sync")
            onNode(hasSetTextAction() and hasText("密码或应用密码")).performClick().paste(password)
            onNodeWithText("保存并开启同步").performClick()
            waitUntil(timeoutMillis = 5_000) { repository.state.value.settings.automatic }
            automatic.performScrollTo().assertIsEnabled().assertIsOn().performClick()
            waitUntil(timeoutMillis = 5_000) { !repository.state.value.settings.automatic }
            syncNow.performScrollTo().assertIsEnabled().performTouchInput { click() }
            waitUntil(timeoutMillis = 8_000) { repository.state.value.lastSuccessAt > 0 }
            automatic.assertIsOff()
            assertEquals(1, dav.puts.get())
        }
    }

    @Test fun retryBackoffAvoidsMinuteBoundaryAndSlowsDownPersistentFailures() {
        val transient = WebDavFailure("连接中断，请稍后重试", "connection_interrupted")
        assertEquals(45_000L, webDavRetryDelayMillis(transient, 1))
        assertEquals(90_000L, webDavRetryDelayMillis(transient, 2))
        assertEquals(180_000L, webDavRetryDelayMillis(transient, 3))
        assertEquals(300_000L, webDavRetryDelayMillis(transient, 4))
        assertEquals(600_000L, webDavRetryDelayMillis(transient, 5))
        assertEquals(600_000L, webDavRetryDelayMillis(transient, 10))

        for (reason in listOf("unsafe_move", "empty_file", "http_401", "http_403", "unsupported_version_2")) {
            assertEquals(
                15 * 60_000L,
                webDavRetryDelayMillis(WebDavFailure("持久失败", reason), 1),
                "reason=$reason"
            )
        }
    }

    @Test fun stripsDisplayMetadataAndShelfCatalogFromWirePayloadAndPreservesLocalCopies() = exercise {
        val shelfKey = ShelfReadingKey("guest", RequestMode.WEB, "comic", "frieren")
        val catalog = (1..20).map { ShelfChapter("ch-$it", "第${it}话") }
        val shelfRecord = ShelfReadingRecord(
            key = shelfKey,
            chapter = "ch-20",
            chapterName = "第20话",
            completed = true,
            readAt = 200L
        ).observeCatalog(catalog)
        val storageA = AppDocumentStorage(root.resolve("a").toString())
        DocumentStore(
            storageA, "shelf-reading.json", ShelfReadingSnapshot.serializer(), ShelfReadingSnapshot(),
            schemaVersion = PortableShelfReading.SCHEMA_VERSION, migrations = PortableShelfReading.migrations
        ).update { ShelfReadingSnapshot(mapOf(shelfKey.id to shelfRecord)) }.getOrThrow()

        val a = open("a")
        val b = open("b")
        connect(a)
        connect(b)
        for (index in 1..10) {
            a.localReading.record(
                LocalReadingRecord(
                    owner = "guest",
                    kind = "comic",
                    path = "frieren",
                    chapter = "ch-$index",
                    name = "第${index}话",
                    title = "葬送的芙莉莲",
                    cover = "https://example.invalid/covers/frieren-very-long-cover-url.webp",
                    authors = "山田钟人 / 阿部司",
                    page = index,
                    completed = index < 10,
                    updatedAt = 100L + index
                )
            )
        }
        a.localReading.flush().getOrThrow()

        a.webDav.sync().getOrThrow()
        val deviceFile = dav.deviceNames().single()
        val compressed = assertNotNull(dav.rawBytes(deviceFile))
        assertTrue(compressed.size >= 2 && compressed[0] == 0x1f.toByte() && compressed[1] == 0x8b.toByte(), "device file must be gzip compressed")
        val wireJson = assertNotNull(dav.body(deviceFile))
        assertTrue(compressed.size < wireJson.encodeToByteArray().size, "gzip payload should be smaller than raw json")
        assertFalse("葬送的芙莉莲" in wireJson)
        assertFalse("frieren-very-long-cover-url" in wireJson)
        assertFalse("山田钟人" in wireJson)
        assertFalse("\"knownWhenCaughtUp\"" in wireJson)
        assertFalse("\"catalog\"" in wireJson)
        // 所有已读章节 UUID 完整保留在远端载荷中。
        for (index in 1..10) assertTrue("ch-$index" in wireJson)

        // 本机 A 合并后仍保留本地作品元数据与目录缓存。
        val localOnA = a.localReading.latest("guest", "comic", "frieren")
        assertEquals("葬送的芙莉莲", localOnA?.title)
        assertEquals("https://example.invalid/covers/frieren-very-long-cover-url.webp", localOnA?.cover)
        assertEquals("山田钟人 / 阿部司", localOnA?.authors)
        assertEquals(20, a.shelfReading.snapshot.value.records[shelfKey.id]?.catalog?.size)
        assertEquals(20, a.shelfReading.snapshot.value.records[shelfKey.id]?.knownWhenCaughtUp?.size)

        // 设备 B 同步后拿到全部 10 个已读章节记录及追平状态，且不含冗余元数据。
        b.webDav.sync().getOrThrow()
        assertEquals((1..10).map { "ch-$it" }.toSet(), b.localReading.snapshot.value.records.map { it.chapter }.toSet())
        assertEquals("", b.localReading.latest("guest", "comic", "frieren")?.title)
        val shelfOnB = b.shelfReading.snapshot.value.records[shelfKey.id]
        assertEquals("ch-20", shelfOnB?.caughtUpChapter)
        assertEquals(true, shelfOnB?.cloudCatchUpNeedsCatalog)
        assertTrue(shelfOnB?.catalog.orEmpty().isEmpty())
        // 设备 B 联网刷新目录后，追平与更新检测恢复正常。
        val updatedCatalog = catalog + ShelfChapter("ch-21", "第21话")
        val refreshed = assertNotNull(shelfOnB).observeCatalog(updatedCatalog)
        assertEquals(ShelfReadingStatus.UPDATED, refreshed.status)
        assertFalse(refreshed.cloudCatchUpNeedsCatalog)
    }

    @Test fun migratesLegacyV1ChangesWithoutLeakingDisplayMetadataOrShelfCatalog() = exercise {
        val legacyRecord = LocalReadingRecord(
            owner = "guest",
            kind = "comic",
            path = "legacy-comic",
            chapter = "legacy-ch-1",
            name = "第1话",
            title = "旧版标题不应上传",
            cover = "https://example.invalid/legacy-cover.jpg",
            authors = "旧版作者",
            page = 5,
            completed = true,
            updatedAt = 123L
        )
        val shelfKey = ShelfReadingKey("guest", RequestMode.WEB, "comic", "legacy-comic")
        val legacyShelf = ShelfReadingRecord(
            key = shelfKey,
            chapter = "legacy-ch-2",
            chapterName = "第2话",
            completed = true,
            readAt = 456L
        ).observeCatalog(listOf(ShelfChapter("legacy-ch-1", "第1话"), ShelfChapter("legacy-ch-2", "第2话")))
        val fullJson = Json { encodeDefaults = true }
        val legacyChanges = buildJsonObject {
            put("reading-library.json", buildJsonObject {
                put("records", buildJsonObject { put(legacyRecord.key, fullJson.encodeToJsonElement(legacyRecord)) })
            })
            put("shelf-reading.json", buildJsonObject {
                put("records", buildJsonObject { put(shelfKey.id, fullJson.encodeToJsonElement(legacyShelf)) })
            })
        }
        val rev = "11111111111111111111111111111111"
        dav.replace("""{"format":"copymanga-neo-webdav","version":1,"revision":"$rev","base":null,"changes":$legacyChanges,"receipts":{},"compacting":false}""", index)

        val a = open("a")
        connect(a)
        a.webDav.sync().getOrThrow()
        val wireJson = assertNotNull(dav.body(dav.deviceNames().single()))
        assertTrue("legacy-ch-1" in wireJson)
        assertFalse("旧版标题不应上传" in wireJson)
        assertFalse("legacy-cover.jpg" in wireJson)
        assertFalse("旧版作者" in wireJson)
        assertFalse("\"catalog\"" in wireJson)
        assertFalse("\"knownWhenCaughtUp\"" in wireJson)
        assertEquals("legacy-ch-2", a.shelfReading.snapshot.value.records[shelfKey.id]?.caughtUpChapter)
    }

    @Test fun chapterSwitchDebounceDefaultsToFiveMinutes() {
        assertEquals(1_000L, WEB_DAV_IMMEDIATE_DEBOUNCE_MILLIS)
        assertEquals(5 * 60_000L, WEB_DAV_CHAPTER_SWITCH_DEBOUNCE_MILLIS)
    }
}
