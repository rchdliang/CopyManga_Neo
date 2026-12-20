package com.rchdliang.copymanga_neo.data.novel.portable

import com.rchdliang.copymanga_neo.data.image.portable.ReaderImageMetadata
import com.rchdliang.copymanga_neo.data.novel.portable.cache.VerifiedPortableNovelCache
import com.rchdliang.copymanga_neo.data.remote.portable.CopyMangaClient
import com.rchdliang.copymanga_neo.data.remote.portable.NetworkSnapshot
import com.rchdliang.copymanga_neo.data.remote.portable.PortableNetworkState
import com.rchdliang.copymanga_neo.data.remote.portable.PortableOfficialIdentity
import com.rchdliang.copymanga_neo.data.remote.portable.PortableSession
import com.rchdliang.copymanga_neo.data.storage.CacheStorage
import com.rchdliang.copymanga_neo.domain.model.NetworkSettings
import com.rchdliang.copymanga_neo.domain.model.OfficialAppSettings
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.*
import kotlin.test.*

class PortableNovelRecoveryTest {
    private val identity = object : PortableOfficialIdentity {
        override val tapString = "synthetic-test-key"
        override val loginDate = "2026-10-28 12:00:00.000Z"
        override fun dateHeader() = "2026.10.28"
        override fun resolve(settings: OfficialAppSettings) = settings.copy(
            pseudoId = "test-pseudo", umString = "test-um", device = "test-device", deviceInfo = "test-info", buildTime = "test-build")
    }

    @Test fun publicDetailAndDirectoryFallbackAreSharedAcrossAccountsAndProtocols() = runTest {
        val files = Files()
        val cache = VerifiedPortableNovelCache(files)
        var offline = false
        val state = PortableNetworkState(NetworkSnapshot(settings = NetworkSettings(requestMode = RequestMode.WEB)))
        val engine = HttpClient(MockEngine { request ->
            if (offline) throw com.rchdliang.copymanga_neo.domain.platform.PlatformIOException("offline")
            val result = if (request.url.encodedPath.endsWith("/volumes"))
                """{"list":[{"id":"v1","name":"Volume","index":1}]}"""
            else """{"book":{"path_word":"book","name":"Public title","author":[]}}"""
            respond("""{"code":200,"results":$result}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
        })
        val client = CopyMangaClient(engine, state, identity = identity)
        try {
            val repository = PortableNovelRepository(client, cache)
            val book = repository.detail(RequestMode.WEB, "guest", "book").getOrThrow()
            val volumes = repository.volumes(RequestMode.WEB, "guest", "book").getOrThrow()
            offline = true
            state.update { it.copy(settings = it.settings.copy(requestMode = RequestMode.OFFICIAL_APP),
                appSession = com.rchdliang.copymanga_neo.data.remote.portable.PortableSession("token", "user:another", "another")) }
            assertEquals(book, repository.detail(RequestMode.OFFICIAL_APP, "user:another", "book").getOrThrow())
            assertEquals(volumes, repository.volumes(RequestMode.OFFICIAL_APP, "user:another", "book").getOrThrow())
            assertEquals(2, files.list("novel/metadata").size)
        } finally { client.close(); engine.close() }
    }
    private class Files : CacheStorage {
        val data = mutableMapOf<String, ByteArray>()
        override suspend fun read(path: String, limit: Int) = data[path]?.also { require(it.size <= limit) }
        override suspend fun write(path: String, bytes: ByteArray) { data[path] = bytes.copyOf() }
        override suspend fun list(prefix: String) = data.keys.filter { it == prefix || it.startsWith("$prefix/") }
        override suspend fun remove(path: String) { list(path).forEach(data::remove) }
        override suspend fun size(path: String) = data.getValue(path).size.toLong()
        override suspend fun availableBytes() = Long.MAX_VALUE
        override suspend fun imageLocation(path: String) = "memory://$path"
    }
    private val mode = RequestMode.WEB
    private fun metadata(image: Boolean = false) = """{"book":{"path_word":"book","name":"Title","author":[]},"volume":{"id":"v1","name":"Volume","txt_encoding":"UTF-8","txt_addr":"https://assets.example.org/text","contents":[{"content_type":1,"name":"Chapter","start_lines":0,"end_lines":1}${if (image) ",{\"content_type\":2,\"name\":\"Image\",\"start_lines\":0,\"end_lines\":1,\"content\":\"https://assets.example.org/image\"}" else ""}]}}"""

    @Test fun signedInSearchUsesCachedTextAndOnlyGuestRequestsOnMisses() = runTest {
        for (mode in listOf(RequestMode.WEB, RequestMode.OFFICIAL_APP)) {
            val account = PortableSession("account-token", "user:reader")
            val state = PortableNetworkState(NetworkSnapshot(
                settings = NetworkSettings(requestMode = mode), webSession = account, appSession = account
            ))
            val cache = VerifiedPortableNovelCache(Files())
            cache.publish(mode, account.owner, "book", "v1", metadata(), "cached".encodeToByteArray())
            val requests = mutableListOf<Pair<String, String?>>()
            val engine = HttpClient(MockEngine { request ->
                val path = request.url.encodedPath
                requests += path to request.headers[HttpHeaders.Authorization]
                assertNull(request.headers[HttpHeaders.Cookie])
                when (path) {
                    "/api/v3/book/book/volumes" -> respond("""{"code":200,"results":{"list":[]}}""")
                    "/api/v3/book/book/volume/locked" -> respond("""{"code":401}""", HttpStatusCode.Unauthorized)
                    "/api/v3/book/book/volume/v2" -> respond("""{"code":200,"results":${metadata(image = true).replace("v1", "v2")}}""")
                    "/text" -> respond("guest text")
                    else -> error("Unexpected request: $path")
                }
            })
            val client = CopyMangaClient(engine, state, identity = identity)
            try {
                val repository = PortableNovelRepository(client, cache)
                suspend fun read(id: String) = repository.readVolume(mode, account.owner, "book", id, guestOnly = true)

                assertTrue(repository.cachedVolumes.value.isEmpty())
                assertEquals(listOf("cached"), read("v1").getOrThrow().document.lines)
                assertEquals("v1", repository.cachedVolumes.value.single().volume.id)
                assertEquals(1, repository.cachedVolumes.value.single().chapterCount)
                assertTrue(requests.isEmpty())
                assertTrue(repository.cachedVolumes.value.none { it.volume.id == "v2" })
                assertNull(repository.volumes(mode, account.owner, "book", guestOnly = true).exceptionOrNull())
                assertTrue(read("locked").isFailure)
                val volume = read("v2").getOrThrow()
                assertEquals(listOf("Chapter"), volume.directoryChapters().map { it.name })
                assertEquals(listOf("guest text"), volume.document.lines)
                assertEquals(volume.document.lines, read("v2").getOrThrow().document.lines)
                val cached = repository.cachedVolumes.value.single { it.volume.id == "v2" }
                assertEquals(1, cached.chapterCount)
                assertEquals(1, cached.totalImages)
                assertEquals(0, cached.cachedImages)
                assertFalse(cached.visibleInDownloads)
                val guestHeader = if (mode == RequestMode.OFFICIAL_APP) "Token" else null
                assertEquals(listOf(
                    "/api/v3/book/book/volumes" to guestHeader,
                    "/api/v3/book/book/volume/locked" to guestHeader,
                    "/api/v3/book/book/volume/v2" to guestHeader,
                    "/text" to null
                ), requests)
                assertEquals(account, state.snapshot.session(mode))
            } finally { client.close(); engine.close() }
        }
    }

    @Test fun corruptTextAndManifestRecoverWithAndWithoutExplicitRefresh() = runTest {
        for (refresh in listOf(false, true)) for (corruptManifest in listOf(false, true)) {
            val files = Files(); val cache = VerifiedPortableNovelCache(files)
            cache.publish(mode, "guest", "book", "v1", metadata(), "old".encodeToByteArray())
            val damaged = files.data.keys.single { if (corruptManifest) it.endsWith("manifest.json") else it.endsWith(".txt") }
            files.data[damaged] = "corrupt".encodeToByteArray()
            var requests = 0
            val engine = HttpClient(MockEngine { request ->
                requests++
                if (request.url.host == "assets.example.org") respond("repaired", headers = headersOf(HttpHeaders.ContentType, "text/plain"))
                else respond("""{"code":200,"results":${metadata()}}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
            })
            val client = CopyMangaClient(engine, PortableNetworkState(NetworkSnapshot(settings = NetworkSettings(requestMode = RequestMode.WEB))))
            try {
                val repository = PortableNovelRepository(client, cache)
                val reading = repository.readVolume(mode, "guest", "book", "v1", false, refresh, {}).getOrThrow()
                assertEquals(listOf("repaired"), reading.document.lines)
                assertEquals(2, requests)
                assertEquals(listOf("repaired"), cache.read(mode, "guest", "book", "v1")!!.document.lines)
            } finally { client.close(); engine.close() }
        }
    }

    @Test fun publicDownloadCanBeDeletedAfterChangingAccount() = runTest {
        val cache = VerifiedPortableNovelCache(Files())
        cache.publish(mode, "guest", "book", "v1", metadata(), "text".encodeToByteArray())
        cache.markDownloadRequested(mode, "guest", "book", "v1")
        val engine = HttpClient(MockEngine { error("no requests expected") })
        val account = PortableSession("new-token", "user:new")
        val state = PortableNetworkState(NetworkSnapshot(settings = NetworkSettings(requestMode = RequestMode.OFFICIAL_APP), appSession = account))
        val client = CopyMangaClient(engine, state)
        try {
            val repository = PortableNovelRepository(client, cache)
            repository.clearCache().getOrThrow()
            val old = repository.cachedVolumes.value.single()
            repository.removeBook(old.mode, old.owner, old.book.path).getOrThrow()
            assertTrue(cache.list().isEmpty())
            assertTrue(repository.cachedVolumes.value.isEmpty())
        } finally { client.close(); engine.close() }
    }

    @Test fun stalledBookDoesNotBlockAnotherBookAndClearPreventsLatePublication() = runTest {
        val cache = VerifiedPortableNovelCache(Files())
        val pending = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val engine = HttpClient(MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v3/book/book/volume/v1" -> {
                    pending.complete(Unit)
                    resume.await()
                    respond("""{"code":200,"results":${metadata()}}""")
                }
                "/api/v3/book/other/volume/v1" -> respond("""{"code":200,"results":${metadata().replace("\"path_word\":\"book\"", "\"path_word\":\"other\"")}}""")
                "/text" -> respond("text")
                else -> error("Unexpected request")
            }
        })
        val client = CopyMangaClient(engine, PortableNetworkState(NetworkSnapshot(settings = NetworkSettings(requestMode = mode))))
        try {
            val repository = PortableNovelRepository(client, cache)
            val stalled = async { repository.readVolume(mode, "guest", "book", "v1") }
            pending.await()
            assertEquals("other", repository.readVolume(mode, "guest", "other", "v1").getOrThrow().book.path)
            repository.clearCache().getOrThrow()
            resume.complete(Unit)
            assertTrue(stalled.await().isFailure)
            assertTrue(cache.list().isEmpty())
        } finally { resume.complete(Unit); client.close(); engine.close() }
    }

    @Test fun explicitDownloadSurvivesClearingDuringTextAndIllustrationRequests() = runTest {
        val cache = VerifiedPortableNovelCache(Files())
        val textStarted = CompletableDeferred<Unit>()
        val allowText = CompletableDeferred<Unit>()
        val imageStarted = CompletableDeferred<Unit>()
        val allowImage = CompletableDeferred<Unit>()
        val engine = HttpClient(MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v3/book/book/volume/v1" -> respond("""{"code":200,"results":${metadata(true)}}""")
                "/text" -> { textStarted.complete(Unit); allowText.await(); respond("downloaded") }
                "/image" -> { imageStarted.complete(Unit); allowImage.await(); respond(byteArrayOf(1, 2, 3)) }
                else -> error("Unexpected request")
            }
        })
        val client = CopyMangaClient(engine, PortableNetworkState(NetworkSnapshot(settings = NetworkSettings(requestMode = mode))))
        try {
            val repository = PortableNovelRepository(client, cache, requireDownloadNetwork = {}, downloadClient = { client },
                inspectImage = { ReaderImageMetadata("image/png", 1, 1) })
            val download = async { repository.readVolume(mode, "guest", "book", "v1", allImages = true, forDownload = true) }
            textStarted.await()
            repository.clearCache().getOrThrow()
            allowText.complete(Unit)
            imageStarted.await()
            repository.clearCache().getOrThrow()
            val partial = repository.cachedVolumes.value.single()
            assertTrue(partial.visibleInDownloads)
            assertFalse(partial.offlineReady)
            allowImage.complete(Unit)
            assertTrue(download.await().getOrThrow().offlineReady)
            repository.clearCache().getOrThrow()
            assertTrue(repository.cachedVolumes.value.single().offlineReady)
            assertEquals(listOf("downloaded"), repository.readVolume(mode, "guest", "book", "v1").getOrThrow().document.lines)
        } finally { allowText.complete(Unit); allowImage.complete(Unit); client.close(); engine.close() }
    }

    @Test fun cancelledCacheReadDoesNotStartRepairRequest() = runTest {
        val underlying = VerifiedPortableNovelCache(Files())
        val cache = object : PortableNovelCache by underlying {
            override suspend fun read(mode: RequestMode, owner: String, path: String, id: String): com.rchdliang.copymanga_neo.domain.model.NovelReadingVolume? {
                throw CancellationException("cancelled read")
            }
        }
        var requests = 0
        val engine = HttpClient(MockEngine { requests++; error("must not request") })
        val client = CopyMangaClient(engine, PortableNetworkState(NetworkSnapshot(settings = NetworkSettings(requestMode = RequestMode.WEB))))
        try {
            assertFailsWith<CancellationException> {
                PortableNovelRepository(client, cache).readVolume(mode, "guest", "book", "v1", false, false, {})
            }
            assertEquals(0, requests)
        } finally { client.close(); engine.close() }
    }

    @Test fun rejectedIllustrationRemainsMissingAndCanBeRetried() = runTest {
        val files = Files(); val cache = VerifiedPortableNovelCache(files)
        cache.publish(mode, "guest", "book", "v1", metadata(true), "text".encodeToByteArray())
        var valid = false
        var inspections = 0
        val engine = HttpClient(MockEngine {
            respond(if (valid) "valid-image-fixture" else "<html>error</html>")
        })
        val client = CopyMangaClient(engine, PortableNetworkState(NetworkSnapshot(settings = NetworkSettings(requestMode = RequestMode.WEB))))
        try {
            val repository = PortableNovelRepository(client, cache, inspectImage = { bytes ->
                inspections++
                if (bytes.decodeToString().startsWith("<html>")) ReaderImageMetadata("text/html", 0, 0)
                else ReaderImageMetadata("image/png", 1, 1)
            })
            assertTrue(repository.readVolume(mode, "guest", "book", "v1", true, false, {}).isFailure)
            assertFalse(cache.read(mode, "guest", "book", "v1")!!.offlineReady)
            assertTrue(files.data.keys.none { it.endsWith(".img") })
            valid = true
            assertTrue(repository.readVolume(mode, "guest", "book", "v1", true, false, {}).getOrThrow().offlineReady)
            assertEquals(2, inspections)
        } finally { client.close(); engine.close() }
    }
}
