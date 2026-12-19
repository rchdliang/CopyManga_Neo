package com.rchdliang.copymanga_neo.multiplatform.app

import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.data.remote.portable.*
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.repository.ComicDiscoveryRepository
import com.rchdliang.copymanga_neo.domain.repository.MangaRepository
import com.rchdliang.copymanga_neo.multiplatform.ui.home.HomeShelf
import com.rchdliang.copymanga_neo.multiplatform.ui.home.HomeViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import java.nio.file.Files
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class HomeRefreshTest {
    @Test fun failureKeepsPagesAndCustomRankAndRetryReplacesThem() = runTest {
        val root = Files.createTempDirectory("home-refresh-")
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val graph = PortableAppGraph.create(services(root), backgroundScope)
        val r = graph.repositories
        fun comic(id: String) = ComicSummary(id, id, null, null, null, null, null, null, null)
        fun topic(id: String) = ComicTopic(id, id, null, null)
        var offline = false
        var rank = "week"
        var recFailed = false
        val manga = object : MangaRepository by r.manga {
            override suspend fun getHomeComics(): Result<HomeComicsData> = if (offline)
                Result.failure(HttpFailure(503)) else Result.success(HomeComicsData(
                    recComics = if (recFailed) emptyList() else listOf(comic("rec")),
                    recFailure = if (recFailed) "HTTP 502" else null, hotComics = listOf(comic("hot")),
                    rankComics = listOf(comic("day")), topics = listOf(topic("first")), recNextOffset = 1))
        }
        val discovery = object : ComicDiscoveryRepository by r.discovery {
            override suspend fun getRecommendations(offset: Int, limit: Int) =
                Result.success(ComicPage(listOf(comic("second")), 2))
            override suspend fun getTopics(offset: Int) = Result.success(ComicTopicPage(listOf(topic("more")), 7))
            override suspend fun getRankings(period: String, audience: String, offset: Int, limit: Int): Result<ComicPage> =
                if (rank.isBlank()) Result.failure(HttpFailure(502))
                else Result.success(ComicPage(listOf(comic(rank)), 1))
        }
        val model = HomeViewModel(manga, discovery, r.risk, r.appSettings)
        try {
            model.uiState.first { it.recComicList.isNotEmpty() }
            model.selectRankPeriod("week")
            model.loadMore(HomeShelf.RECOMMENDED)
            model.loadMoreTopics()
            val before = model.uiState.first { it.topics.size == 2 && it.rankComics.firstOrNull()?.name == "week" && it.recComicList.size == 2 }
            offline = true
            model.loadComics()
            val failed = model.uiState.first { it.error != null }
            assertContains(failed.error.orEmpty(), "HTTP 503")
            assertEquals(before.recComicList, failed.recComicList)
            assertEquals(before.hotComics, failed.hotComics)
            assertEquals(before.rankComics, failed.rankComics)
            assertEquals(before.topics, failed.topics)
            assertEquals(before.topicPaging, failed.topicPaging)
            assertEquals(before.paging, failed.paging)
            offline = false
            rank = ""
            recFailed = true
            model.loadComics()
            val partial = model.uiState.first { it.paging[HomeShelf.RANKS]?.error != null }
            assertEquals(before.rankComics, partial.rankComics)
            assertEquals(before.recComicList, partial.recComicList)
            assertEquals("HTTP 502", partial.paging[HomeShelf.RECOMMENDED]?.error)
            model.loadMore(HomeShelf.RECOMMENDED)
            val recRetry = model.uiState.first { it.paging[HomeShelf.RECOMMENDED]?.error == null && it.recComicList.size == 1 }
            assertEquals("second", recRetry.recComicList.single().name)
            rank = "replacement"
            model.loadMore(HomeShelf.RANKS)
            val recovered = model.uiState.first { it.rankComics.firstOrNull()?.name == rank }
            assertEquals(1, recovered.rankComics.size)
            assertNull(recovered.error)
        } finally {
            model.viewModelScope.cancel()
            graph.close()
            Dispatchers.resetMain()
            root.toFile().deleteRecursively()
        }
    }

    @Test fun cachedHomeIsScopedAndRankMustMatch() = runTest {
        val root = Files.createTempDirectory("home-cache-")
        val network = PortableNetworkState()
        val cache = com.rchdliang.copymanga_neo.data.local.portable.HomePageCache(services(root).cache, network)
        try {
            val source = cache.source()
            val data = HomeComicsData(rankComics = listOf(ComicSummary("a", "a", null, null, null, null, null, null, null)),
                topics = listOf(ComicTopic("topic", "topic", null, null)))
            cache.save(source, "female", "week", data)
            assertEquals(data, cache.read(source, "female", "week"))
            val otherRank = assertNotNull(cache.read(source, "male", "day"))
            assertTrue(otherRank.rankComics.isEmpty())
            assertEquals(data.topics, otherRank.topics)
            assertNull(cache.read("different", "female", "week"))
            cache.clear()
            assertNull(cache.read(source, "female", "week"))
        } finally { root.toFile().deleteRecursively() }
    }
}
