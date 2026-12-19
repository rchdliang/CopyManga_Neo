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
        private val requested = mutableListOf<Pair<String, String>>()
        @Volatile var collectionExists = false
        @Volatile var createError: Int? = null
        val puts = AtomicInteger()
        val gets = AtomicInteger()
        val conflicts = AtomicInteger()
        private val files = mutableMapOf<String, String>()
        private val nextTag = AtomicInteger()
        private val revisions = mutableMapOf<String, Int>()
        private val written = mutableListOf<Pair<String, Int>>()
        private val downloaded = mutableListOf<Pair<String, Int>>()
        val content: String? get() = body(index)
        fun body(name: String): String? = synchronized(this) { files[name] }
        fun writes() = synchronized(this) { written.toList() }
        fun reads() = synchronized(this) { downloaded.toList() }
        fun requests() = synchronized(this) { requested.toList() }
        fun hasTemps() = synchronized(this) { files.keys.any(temporaryName::matches) }
        @Volatile var ignoreDestinationTag = false
        @Volatile var corruptUpload = false
        @Volatile var onUpload: (() -> Unit)? = null
        @Volatile var weakTag = false
        @Volatile var writers: CountDownLatch? = null
        @Volatile var beforeIndexRead: (() -> Unit)? = null
        @Volatile var beforeMove: (() -> Unit)? = null
        @Volatile var failedMove: MoveFailure? = null
        @Volatile var failBaseAfterStore = false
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
            val filename = path.removePrefix(appPath)
            val temporary = temporaryName.matches(filename)
            if (!path.startsWith(appPath) || (!temporary && filename !in setOf(index, baseFile)) || !collectionExists) {
                request.sendResponseHeaders(if (request.requestMethod == "PUT") 409 else 404, -1)
                return
            }
            if (request.requestMethod == "GET" && filename == index) beforeIndexRead?.invoke()
            val destinationUrl = request.requestHeaders.getFirst("Destination")
            val target = destinationUrl?.let { java.net.URI(it).path.removePrefix(appPath) }
            if (request.requestMethod == "MOVE" && target == index) {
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
                        val bytes = files[filename]?.toByteArray()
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
                        replace(if (corruptUpload && bytes.size > 2) "" else bytes.decodeToString(), filename)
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
                        val publish = target in setOf(index, baseFile)
                        check(publish || temporaryName.matches(target))
                        val failure = if (target == index) failedMove.also { failedMove = null } else null
                        if (failure == MoveFailure.BEFORE_STORE) {
                            request.sendResponseHeaders(503, -1)
                            return
                        }
                        val create = target !in files
                        val valid = request.requestHeaders.getFirst("If-Match") == tag(filename) &&
                            when (request.requestHeaders.getFirst("Overwrite")) {
                                "F" -> create
                                "T" -> ignoreDestinationTag || (!create &&
                                    request.requestHeaders.getFirst("If") == "<$destinationUrl> ([${tag(target)}])")
                                else -> false
                            }
                        if (!valid) {
                            if (publish) conflicts.incrementAndGet()
                            request.sendResponseHeaders(412, -1)
                            return
                        }
                        val value = files.remove(filename) ?: return request.sendResponseHeaders(404, -1)
                        replace(value, target)
                        if (publish) {
                            written += target to value.toByteArray().size
                            puts.incrementAndGet()
                        }
                        if (failure == MoveFailure.AFTER_STORE || target == baseFile && failBaseAfterStore) {
                            if (target == baseFile) failBaseAfterStore = false
                            request.sendResponseHeaders(503, -1)
                            return
                        }
                        request.sendResponseHeaders(if (create) 201 else 204, -1)
                    }
                    else -> request.sendResponseHeaders(405, -1)
                }
            }
        }
        fun replace(text: String, name: String = index) = synchronized(this) {
            collectionExists = true
            files[name] = text
            revisions[name] = nextTag.incrementAndGet()
        }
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
        for (name in listOf(index, baseFile)) {
            assertFalse(dav.body(name).orEmpty().contains("reader-settings"))
            assertFalse(dav.body(name).orEmpty().contains("theme-blacklist"))
        }
        assertFalse(dav.content.orEmpty().contains(password))
        assertFalse(a.backup.exportUserData().getOrThrow().contains("webdav", ignoreCase = true))
        val count = dav.puts.get()
        a.webDav.sync().getOrThrow()
        assertEquals(count, dav.puts.get())
    }

    @Test fun freshSyncUsesOnlyTheApplicationFolderAndFormatOne() = exercise {
        val first = open("first")
        first.localReading.toggleBookmark(sample).getOrThrow()
        connect(first)
        first.webDav.sync().getOrThrow()

        val requests = dav.requests()
        val folder = "/dav/sync%20root/CopyManga%20Neo/"
        val creation = requests.indexOf("MKCOL" to folder)
        val firstWrite = requests.indexOfFirst { it.first == "PUT" }
        assertTrue(creation >= 0 && firstWrite > creation)
        assertTrue(requests.all { it.second in setOf(folder, folder + index, folder + baseFile) ||
            temporaryName.matches(it.second.removePrefix(folder)) })
        assertTrue(requests.filter { it.first == "PUT" || it.first == "DELETE" }
            .all { temporaryName.matches(it.second.removePrefix(folder)) })
        assertFalse(dav.hasTemps())
        for (name in listOf(index, baseFile)) {
            val file = Json.parseToJsonElement(assertNotNull(dav.body(name))).jsonObject
            assertEquals(1, file.getValue("version").jsonPrimitive.int)
        }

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
        dav.ignoreDestinationTag = true
        assertContains(a.webDav.sync().exceptionOrNull()?.message.orEmpty(), "MOVE")
        assertEquals(previous, dav.content)
        assertFalse(dav.hasTemps())
        dav.ignoreDestinationTag = false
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
        val previous = assertNotNull(dav.content)
        val events = java.util.concurrent.CopyOnWriteArrayList<NetworkDiagnostic>()
        val client = createDesktopHttpClient(NetworkSettings(proxyMode = ProxyMode.DIRECT), 10)
        val transport = WebDavTransport({ events.add(it) }, publicationTimeoutMillis = 700) { client }
        val directory = dav.directory + "CopyManga%20Neo/"
        try {
            val tag = (transport.read(directory, "sync", password, null) as WebDavRead.File).etag
            dav.beforeMove = { Thread.sleep(1600) }
            val error = assertFailsWith<WebDavFailure> {
                transport.write(directory, "sync", password, previous, assertNotNull(tag))
            }
            assertEquals("publish_timeout", error.reason)
            assertTrue(events.any { it.method == "MOVE" && it.phase == "failure" && it.outcomeUnknown })
            assertEquals(previous, dav.content)
        } finally {
            client.close()
        }
    }

    @Test fun peerCommitsBetweenMoveAndReadbackWithoutMaskingNewerData() = exercise {
        val a = open("a")
        val b = open("b")
        connect(a)
        connect(b)
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        a.annotations.save(note).getOrThrow()
        b.localReading.toggleBookmark(sample).getOrThrow()
        val moved = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        dav.beforeMove = {
            dav.beforeMove = null
            dav.beforeIndexRead = {
                dav.beforeIndexRead = null
                moved.complete(Unit)
                check(release.await(10, TimeUnit.SECONDS))
            }
        }
        coroutineScope {
            val writer = async { a.webDav.sync().getOrThrow() }
            try {
                moved.await()
                b.webDav.sync().getOrThrow()
            } finally {
                release.countDown()
            }
            writer.await()
        }
        val writes = dav.puts.get()
        a.webDav.sync().getOrThrow()
        assertEquals(writes, dav.puts.get())
        assertEquals(sample, a.localReading.snapshot.value.bookmarks.single())
        assertEquals(note, b.annotations.annotations.first().single())
        assertFalse(dav.hasTemps())
    }

    @Test fun racingWritersRetryAndPageTurnsDuringPutSurvive() = exercise {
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
        assertTrue(dav.conflicts.get() > 0)
        b.webDav.sync().getOrThrow()
        assertEquals(note, b.annotations.annotations.first().single())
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
        assertNotNull(dav.body(index))
        assertNotNull(dav.body(baseFile))
        assertEquals(2, dav.requests().count { it.first == "MKCOL" })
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
        val acceptedWrites = dav.puts.get()
        restarted.webDav.sync().getOrThrow()
        assertEquals(listOf(note), restarted.annotations.annotations.first())
        assertEquals(acceptedWrites, dav.puts.get())
    }

    @Test fun exportedLogsLinkEmptyIndexToItsRequestWithoutLeakingPrivateData() = exercise {
        AppErrorLog.install(ErrorLogStore(ErrorLogTest.MemoryFiles()), "test")
        val a = open("a")
        connect(a)
        val logs = a.networkLog as PortableNetworkLog
        logs.setEnabled(true)
        a.localReading.record(sample.copy(title = "private-title"))
        a.webDav.sync().getOrThrow()
        val putsBefore = dav.puts.get()
        val original = requireNotNull(dav.content)
        dav.replace("")
        assertContains(a.webDav.sync().exceptionOrNull()?.message.orEmpty(), "0 字节")
        assertEquals(putsBefore, dav.puts.get())
        dav.replace(original.replace("\"version\":1", "\"version\":99"))
        assertTrue(a.webDav.sync().isFailure)
        dav.replace("<html>private-content</html>")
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
        assertFalse(network.contains(temporaryName))
        val uploads = events.filter { it["method"]?.jsonPrimitive?.content == "PUT" &&
            it["phase"]?.jsonPrimitive?.content == "response" && it["endpoint"]?.jsonPrimitive?.content != "/probe.tmp" }
        assertEquals(dav.writes(), uploads.map {
            it.getValue("endpoint").jsonPrimitive.content.removePrefix("/").removeSuffix(".tmp") to it.getValue("bytes").jsonPrimitive.int
        })
        assertTrue(events.any { it["method"]?.jsonPrimitive?.content == "MKCOL" })
        val response = events.single { it["bytes"]?.jsonPrimitive?.int == 0 }
        assertEquals("response", response.getValue("phase").jsonPrimitive.content)
        assertEquals("manual", response.getValue("trigger").jsonPrimitive.content)
        assertEquals("GET", response.getValue("method").jsonPrimitive.content)
        assertEquals("/$index", response.getValue("endpoint").jsonPrimitive.content)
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

    @Test fun invalidRemoteAndUnsafeOverwritePreserveBothCopies() = exercise {
        val a = open("a")
        connect(a)
        a.webDav.sync().getOrThrow()
        val valid = requireNotNull(dav.content)
        a.localReading.record(sample)
        dav.replace(valid)
        dav.weakTag = true
        assertTrue(a.webDav.sync().exceptionOrNull()?.message.orEmpty().contains("ETag"))
        assertEquals(valid, dav.content)
        dav.replace("""{"format":"copymanga-neo-webdav","version":99,"data":{}}""")
        assertTrue(a.webDav.sync().isFailure)
        assertEquals(1, dav.puts.get())
        assertEquals(2, a.localReading.latest("guest", "comic", "comic")?.page)
        dav.weakTag = false
        dav.replace(valid)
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

    @Test fun largeLibraryTransfersOneChangedChapterAndKeepsItsLocalBase() = exercise {
        val a = open("a")
        val b = open("b")
        connect(a)
        connect(b)
        val records = (0 until 2000).map { sample.copy(path = "series-$it", title = "测试作品 $it") }
        (a.localReading as PortableLocalReading).merge(LocalReadingSnapshot(records = records)).getOrThrow()
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        val baseBytes = dav.writes().single { it.first == baseFile }.second
        val beforeWrites = dav.writes().size
        val beforeReads = dav.reads().size
        a.localReading.record(records.last().copy(page = 19))
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        val transfer = dav.writes().drop(beforeWrites).single()
        assertEquals(index, transfer.first)
        assertTrue(transfer.second < 4096 && transfer.second < baseBytes / 100)
        assertTrue(dav.reads().drop(beforeReads).none { it.first == baseFile })
        assertEquals(2000, b.localReading.snapshot.value.records.size)
        assertEquals(19, b.localReading.latest("guest", "comic", "series-1999")?.page)
        val checkpointBytes = AppDocumentStorage(root.resolve("a").toString()).size(WEB_DAV_CHECKPOINT)
        assertTrue(checkpointBytes < 8192)
        val idleReads = dav.reads().size
        val idleGets = dav.gets.get()
        val idleWrites = dav.puts.get()
        b.webDav.sync().getOrThrow()
        assertEquals(idleGets + 1, dav.gets.get())
        assertEquals(idleReads, dav.reads().size)
        assertEquals(idleWrites, dav.puts.get())
        println("WebDAV 2000 chapters: base=$baseBytes bytes, one chapter PUT=${transfer.second} bytes, local checkpoint=$checkpointBytes bytes")
    }

    @Test fun oversizedMergedHistoryIsRejectedBeforePublishingItsRotation() = exercise {
        val a = open("a")
        val b = open("b")
        connect(a)
        connect(b)
        val title = "t".repeat(8000)
        suspend fun addLibrary(app: AppRepositories, prefix: String) {
            val records = (0 until 550).map { sample.copy(path = "$prefix-$it", title = title) }
            (app.localReading as PortableLocalReading).merge(LocalReadingSnapshot(records = records)).getOrThrow()
        }
        addLibrary(a, "a")
        a.webDav.sync().getOrThrow()
        val writes = dav.puts.get()
        val head = dav.content
        addLibrary(b, "b")
        assertTrue(b.webDav.sync().isFailure)
        assertEquals(writes, dav.puts.get())
        assertEquals(head, dav.content)
        assertEquals(550, b.localReading.snapshot.value.records.size)
    }

    @Test fun anotherDeviceFinishesAnInterruptedSnapshotRotation() = exercise {
        val a = open("a")
        val b = open("b")
        connect(a)
        connect(b)
        a.webDav.sync().getOrThrow()
        b.webDav.sync().getOrThrow()
        val records = (0 until 270).map { sample.copy(path = "volume-$it") }
        (a.localReading as PortableLocalReading).merge(LocalReadingSnapshot(records = records)).getOrThrow()
        dav.failBaseAfterStore = true
        assertTrue(a.webDav.sync().isFailure)
        val fullWrites = dav.writes().count { it.first == baseFile }
        b.webDav.sync().getOrThrow()
        assertEquals(270, b.localReading.snapshot.value.records.size)
        assertEquals(fullWrites, dav.writes().count { it.first == baseFile })
        b.localReading.record(records.first().copy(page = 7))
        b.webDav.sync().getOrThrow()
        a.webDav.sync().getOrThrow()
        assertEquals(7, a.localReading.latest("guest", "comic", "volume-0")?.page)
        assertTrue(requireNotNull(dav.content).length < 4096)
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
            delay(3500)
            assertEquals(initialGets, dav.gets.get())
            assertEquals(7, a.localReading.latest("guest", "comic", "comic")?.page)
            a.localReading.record(sample.copy(chapter = "two", page = 0))
            val chapterSync = a.webDav.state.first { it.lastSuccessAt > first && !it.syncing }.lastSuccessAt
            a.localReading.record(sample.copy(chapter = "two", page = 14))
            a.localReading.flushAsync()
            a.webDav.state.first { it.lastSuccessAt > chapterSync && !it.syncing }
            b.webDav.sync().getOrThrow()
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
}
