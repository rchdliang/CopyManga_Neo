package com.rchdliang.copymanga_neo.data.repository.portable

import com.rchdliang.copymanga_neo.data.local.portable.DocumentStorage
import com.rchdliang.copymanga_neo.data.local.portable.PortableThemeBlacklist
import com.rchdliang.copymanga_neo.data.remote.portable.*
import com.rchdliang.copymanga_neo.domain.model.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class ComicMetadataRepositoryTest {
    @Test fun publicCardMetadataSurvivesAccountModeAndHostChanges() = runTest {
        val f = Fixture(this)
        try {
            f.repo.preload(listOf("book")); runCurrent()
            assertEquals(1, f.calls)
            val scope = f.repo.cacheScope.value
            f.state.update { it.copy(settings = it.settings.copy(requestMode = RequestMode.OFFICIAL_APP, apiHost = "other.example"),
                appSession = PortableSession("other-token", "user:other", "other")) }
            f.repo.preload(listOf("book")); runCurrent()
            assertEquals("public summary", f.repo.metadata.value["book"]?.brief)
            assertEquals(scope, f.repo.cacheScope.value)
            assertEquals(1, f.calls)
        } finally { f.close() }
    }
    @Test fun preloadBatchesWritesAndKeepsLatestValueAcrossExplicitSave() = runTest {
        val storage = Storage()
        val cache = PortableComicCardCache(storage)
        fun entry(path: String, time: Long) = ComicCardMetadata(path, emptyList(), null, null, null, time)
        cache.enqueue(backgroundScope, "a", entry("a", 1))
        advanceTimeBy(1_000)
        cache.enqueue(backgroundScope, "b", entry("b", 2))
        assertTrue(storage.documents.isEmpty())
        advanceTimeBy(1_001)
        assertEquals(mapOf("a" to entry("a", 1), "b" to entry("b", 2)), PortableComicCardCache(storage).read())
        cache.enqueue(backgroundScope, "a", entry("a", 3))
        cache.save("a", entry("a", 4))
        advanceTimeBy(2_001)
        assertEquals(entry("a", 4), PortableComicCardCache(storage).read()["a"])
    }

    private class Storage : DocumentStorage {
        val documents = mutableMapOf<String, String>()
        override suspend fun read(key: String) = documents[key]
        override suspend fun write(key: String, value: String) { documents[key] = value }
        override suspend fun remove(key: String) { documents.remove(key) }
    }
    private val response = """
        {"code":200,"results":{"is_banned":false,"is_lock":false,"is_login":true,"is_mobile_bind":false,"is_vip":false,
        "popular":100,"groups":{},"comic":{"uuid":"id","b_404":false,"b_hidden":false,"ban":0,"name":"Book",
        "path_word":"book","close_comment":false,"close_roast":false,"brief":"public summary",
        "parodies":[{"name":"Love Live!","path_word":"love_live"}],
        "free_type":{"display":"","value":0},"restrict":{"display":"","value":0},"reclass":{"display":"","value":0},
        "region":{"display":"","value":0},"status":{"display":"","value":0},"theme":[]}}}
    """.trimIndent()
    private val unavailableMessage = "該作品已下架或已合并入其他同系列作品。【您可以用作品名稱搜索，找到合并后的作品集】"

    private inner class Fixture(val test: TestScope, val storage: Storage = Storage()) {
        val state = PortableNetworkState(NetworkSnapshot(settings = NetworkSettings(comicLoadingMode = ComicLoadingMode.FULL, requestMode = RequestMode.WEB, themeFetchConcurrency = 1, themeFetchIntervalMillis = 0)))
        var calls = 0
        var fail = false
        var closed = false
        var risk = false
        var unavailable = false
        var tags = "[]"
        var wait: CompletableDeferred<Unit>? = null
        val http = HttpClient(MockEngine(MockEngineConfig().apply {
            dispatcher = StandardTestDispatcher(test.testScheduler)
            addHandler {
                calls++
                wait?.await()
                when {
                    unavailable -> respond("""{"code":210,"message":"$unavailableMessage","results":null}""",
                        HttpStatusCode(210, "Unavailable"), headersOf(HttpHeaders.ContentType, "application/json"))
                    risk -> respond("""{"code":210,"message":"blocked"}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
                    fail -> respondError(HttpStatusCode.ServiceUnavailable)
                    else -> respond(response.replace("\"close_roast\":false", "\"close_roast\":$closed")
                        .replace("\"theme\":[]", "\"theme\":$tags"), headers = headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
        }))
        val client = CopyMangaClient(http, state)
        val blacklist = PortableThemeBlacklist(storage)
        fun repository() = PortableComicMetadataRepository(client, PortableComicCardCache(storage),
            blacklist = blacklist, scope = test.backgroundScope, now = { 10_000 + test.testScheduler.currentTime })
        val repo = repository()
        fun close() { client.close(); http.close() }
    }
    @Test fun automaticRequestsRespectModeAndManualBlocksEvenAfterRestore() = runTest {
        val f = Fixture(this)
        try {
            f.blacklist.initialize().getOrThrow()
            f.blacklist.setComicBlocked("blocked", "Title", true).getOrThrow()
            f.blacklist.setEnabled(false).getOrThrow()
            val restored = PortableThemeBlacklist(f.storage)
            restored.initialize().getOrThrow()
            assertEquals("Title", restored.blockedComics.first()["blocked"])
            fun mode(mode: ComicLoadingMode) {
                val snapshot = f.state.snapshot
                assertTrue(f.state.updateThemeLoading(snapshot.generation, snapshot.settings.copy(comicLoadingMode = mode)))
            }
            mode(ComicLoadingMode.ON_DEMAND)
            f.repo.preload(listOf("compact"))
            runCurrent()
            f.repo.loadCard("blocked")
            assertEquals(0, f.calls)
            f.repo.loadCard("wide")
            assertEquals(1, f.calls)
            mode(ComicLoadingMode.OFF)
            f.repo.loadCard("another")
            assertEquals(1, f.calls)
            assertTrue(f.repo.detail("blocked").isSuccess)
            assertEquals(2, f.calls)
            mode(ComicLoadingMode.FULL)
            advanceTimeBy(8L * 86_400_000L)
            f.repo.preload(listOf("blocked", "compact"))
            runCurrent()
            assertEquals(3, f.calls)
        } finally { f.close() }
    }

    @Test fun novelsShareTagRulesButKeepSeparatePathsAndPersistedMetadata() = runTest {
        val f = Fixture(this)
        try {
            val comicTag = Theme("奇幻", "comic-fantasy")
            f.blacklist.setBlocked(comicTag, true).getOrThrow()
            f.blacklist.setNovelBlocked("book", "轻小说", true).getOrThrow()
            val book = NovelBook("book", "轻小说", "", emptyList(), listOf(NovelTag("奇幻", "novel-fantasy")))
            f.repo.rememberNovel(book)
            f.repo.preload(listOf("book", novelCardKey("book")))
            runCurrent()
            assertEquals(1, f.calls)
            advanceTimeBy(2_100)
            val restored = f.repository()
            restored.preload(emptyList())
            runCurrent()
            assertEquals("public summary", restored.metadata.value["book"]?.brief)
            val tag = restored.metadata.value.getValue(novelCardKey("book")).themes!!.single()
            val rules = PortableThemeBlacklist(f.storage)
            rules.initialize().getOrThrow()
            assertTrue(rules.blockedThemes.first().blocks(tag))
            assertEquals("轻小说", rules.blockedNovels.first()["book"])
            assertTrue(rules.blockedComics.first().isEmpty())
            rules.setBlocked(tag, false).getOrThrow()
            assertTrue(rules.blockedThemes.first().isEmpty())
            assertTrue("book" in rules.blockedNovels.first())
            rules.setNovelBlocked("book", "", false).getOrThrow()
            assertTrue(rules.blockedNovels.first().isEmpty())
        } finally { f.close() }
    }

    @Test fun expiredTagHitSkipsRefreshUntilTagIsRemoved() = runTest {
        val f = Fixture(this)
        try {
            val tag = Theme("恐怖", "horror")
            f.tags = """[{"name":"恐怖","path_word":"horror"}]"""
            f.blacklist.setBlocked(tag, true).getOrThrow()
            f.repo.loadCard("book")
            assertEquals(1, f.calls)
            advanceTimeBy(8L * 86_400_000L)
            val restored = f.repository()
            restored.preload(listOf("book"))
            runCurrent()
            assertEquals("horror", restored.metadata.value["book"]?.themes?.single()?.pathWord)
            restored.loadCard("book")
            assertEquals(1, f.calls)
            f.blacklist.setBlocked(tag, false).getOrThrow()
            restored.loadCard("book")
            assertEquals(2, f.calls)
        } finally { f.close() }
    }

    @Test fun switchingOffSkipsWaitingBatchRequests() = runTest {
        val f = Fixture(this)
        try {
            f.wait = CompletableDeferred()
            f.repo.preload(listOf("first", "waiting"))
            runCurrent()
            assertEquals(1, f.calls)
            val snapshot = f.state.snapshot
            f.state.updateThemeLoading(snapshot.generation, snapshot.settings.copy(comicLoadingMode = ComicLoadingMode.OFF))
            f.wait!!.complete(Unit)
            runCurrent()
            assertEquals(1, f.calls)
        } finally { f.close() }
    }


    @Test fun prefetchAndDetailShareResponseAndPersistOnlyPublicFields() = runTest {
        val f = Fixture(this)
        f.wait = CompletableDeferred()
        try {
            f.repo.preload(listOf("book"))
            runCurrent()
            assertEquals(1, f.calls)
            val detail = async { f.repo.detail("book") }
            runCurrent()
            f.wait!!.complete(Unit)
            assertTrue(detail.await().isSuccess)
            assertEquals(1, f.calls)
            assertEquals("public summary", f.repo.metadata.value["book"]?.brief)
            assertFalse(f.storage.documents.values.single().contains("is_login"))
            val restored = f.repository()
            restored.preload(listOf("book"))
            runCurrent()
            assertEquals("public summary", restored.metadata.value["book"]?.brief)
            assertEquals(1, f.calls)
        } finally { f.close() }
    }

    @Test fun chapterPermissionReusesDetailAndPersistedCacheWithoutRequests() = runTest {
        val f = Fixture(this)
        try {
            assertTrue(f.repo.detail("book").isSuccess)
            repeat(3) { assertEquals(true, f.repo.chapterCommentsAllowed("book").getOrNull()) }
            assertEquals(1, f.calls)
            // 普通展示字段过期不应让每章的禁评检查重新请求整份详情。
            advanceTimeBy(ComicRefreshInterval.WEEKLY.expiresAt(0) + 1)
            val restored = f.repository()
            f.fail = true
            assertEquals(true, restored.chapterCommentsAllowed("book").getOrNull())
            assertEquals(1, f.calls)
            assertEquals(false, restored.metadata.value["book"]?.closeRoast)
        } finally { f.close() }
    }

    @Test fun detailRefreshAndExplicitPermissionRetryUpdatePersistedSwitch() = runTest {
        val f = Fixture(this)
        try {
            assertEquals(true, f.repo.chapterCommentsAllowed("book").getOrNull())
            f.closed = true
            assertEquals(true, f.repo.chapterCommentsAllowed("book").getOrNull())
            assertEquals(1, f.calls)
            advanceTimeBy(1)
            assertTrue(f.repo.detail("book").isSuccess)
            assertEquals(false, f.repo.chapterCommentsAllowed("book").getOrNull())
            assertEquals(2, f.calls)
            f.closed = false
            advanceTimeBy(1)
            assertEquals(true, f.repo.chapterCommentsAllowed("book", forceRefresh = true).getOrNull())
            assertEquals(3, f.calls)
            assertEquals(true, f.repository().chapterCommentsAllowed("book").getOrNull())
            assertEquals(3, f.calls)
        } finally { f.close() }
    }

    @Test fun oldCacheWithoutPermissionFetchesOnceAndConcurrentChecksShareResponse() = runTest {
        val f = Fixture(this)
        try {
            PortableComicCardCache(f.storage).save("public|book", ComicCardMetadata("book", emptyList(), null, null, null, 10_000))
            f.wait = CompletableDeferred()
            val first = async { f.repo.chapterCommentsAllowed("book") }
            runCurrent()
            val second = async { f.repo.chapterCommentsAllowed("book") }
            runCurrent()
            assertEquals(1, f.calls)
            f.wait!!.complete(Unit)
            assertEquals(true, first.await().getOrNull())
            assertEquals(true, second.await().getOrNull())
            assertEquals(true, f.repo.chapterCommentsAllowed("book").getOrNull())
            assertEquals(1, f.calls)
        } finally { f.close() }
    }

    @Test fun failuresStopQueuedRequestsAndManualRetryRecovers() = runTest {
        val f = Fixture(this)
        f.fail = true
        try {
            f.repo.preload((0..19).map { "book$it" })
            runCurrent()
            assertEquals(3, f.calls)
            assertTrue(f.repo.failures.value.containsKey("book19"))
            f.fail = false
            f.repo.retry("book19")
            runCurrent()
            assertNotNull(f.repo.metadata.value["book19"])
        } finally { f.close() }
    }

    @Test fun unavailableComicsKeepTheirOwnErrorsAndDoNotPauseOtherPreloads() = runTest {
        val f = Fixture(this)
        val removed = listOf("removed-a", "removed-b", "merged")
        try {
            f.unavailable = true
            f.repo.preload(removed)
            runCurrent()
            assertEquals(3, f.calls)
            assertEquals(removed.associateWith { unavailableMessage }, f.repo.failures.value)
            assertNull(f.client.risk.notice.value)

            f.unavailable = false
            f.repo.preload(removed + "book")
            runCurrent()
            assertEquals(4, f.calls)
            assertNotNull(f.repo.metadata.value["book"])
            assertEquals(removed.associateWith { unavailableMessage }, f.repo.failures.value)

            f.fail = true
            f.repo.preload(listOf("offline-a", "offline-b", "offline-c"))
            runCurrent()
            f.repo.preload(removed + "waiting")
            runCurrent()
            assertEquals(7, f.calls)
            assertEquals("预加载暂缓，请重试", f.repo.failures.value["waiting"])
            removed.forEach { assertEquals(unavailableMessage, f.repo.failures.value[it]) }
        } finally { f.close() }
    }

    @Test fun changedSourceDoesNotReusePublicCacheOrReturnQueuedOldDetail() = runTest {
        val f = Fixture(this)
        f.wait = CompletableDeferred()
        try {
            val old = async { runCatching { f.repo.detail("book") } }
            runCurrent()
            val queued = async { runCatching { f.repo.detail("book") } }
            runCurrent()
            f.state.update { it.copy(settings = it.settings.copy(apiHost = "another.example")) }
            f.wait!!.complete(Unit)
            assertFalse(old.await().getOrNull()?.isSuccess == true)
            assertFalse(queued.await().getOrNull()?.isSuccess == true)
            f.wait = null
            assertTrue(f.repo.detail("book").isSuccess)
            assertEquals(2, f.calls)
        } finally { f.close() }
    }

    @Test fun workersSurviveNetworkGenerationCancellation() = runTest {
        val f = Fixture(this)
        f.wait = CompletableDeferred()
        try {
            f.repo.preload(listOf("old"))
            runCurrent()
            f.state.update { it.copy(settings = it.settings.copy(apiHost = "another.example")) }
            runCurrent()
            f.wait = null
            f.repo.preload(listOf("new"))
            runCurrent()
            assertNotNull(f.repo.metadata.value["new"])
            assertNull(f.repo.metadata.value["old"])
        } finally { f.close() }
    }

    @Test fun riskStopsTransportAndExplicitResumeCanRetry() = runTest {
        val f = Fixture(this)
        f.risk = true
        try {
            f.repo.preload(listOf("a", "b", "c"))
            runCurrent()
            assertNotNull(f.client.risk.notice.value)
            assertEquals(1, f.calls)
            f.risk = false
            f.client.risk.resumeByUser()
            f.repo.retry("a")
            runCurrent()
            assertNotNull(f.repo.metadata.value["a"])
        } finally { f.close() }
    }
}
