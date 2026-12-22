package com.rchdliang.copymanga_neo.multiplatform.ui.favorites

import com.rchdliang.copymanga_neo.domain.model.*
import kotlin.test.*

class FavoritesReadingStateTest {
    @Test fun badgesCountOnlyUnstartedUpdatesOfShelfWorks() {
        val chapters = listOf(ShelfChapter("one", "第一章"), ShelfChapter("two", "第二章"))
        val comic = FavoriteComic("id", true, "Comic", "book", null, null, null, 0, null, null,
            "two", "第二章", BrowseInfo(null, "book", "one", "第一章"))
        val novel = NovelShelfEntry(1, NovelBook("book", "Novel", "", emptyList()), "two", "第二卷")
        val tracked = ShelfReadingRecord(ShelfReadingKey("owner", RequestMode.WEB, "comic", "book"))
            .read("one", "第一章", true, 1).observeCatalog(chapters.take(1)).observeCatalog(chapters)
        val state = FavoritesUiState(isLoggedIn = true, favorites = listOf(FavoriteItem(1, null, null, null, comic)),
            novels = listOf(novel), comicReadingStates = mapOf("book" to tracked),
            novelReadingStates = mapOf("book" to tracked.copy(key = tracked.key.copy(kind = "novel"))))
        assertEquals(2, state.updatedCount)
        val started = state.copy(comicReadingStates = mapOf("book" to tracked.read("two", "第二章", false, 2)))
        assertEquals(0, started.updatedComicCount)
        assertEquals(1, started.updatedCount)
        assertEquals(0, started.copy(novels = emptyList()).updatedCount)
        assertEquals(0, state.copy(isLoggedIn = false).updatedCount)
        assertEquals(0, state.copy(comicReadingStates = emptyMap(), novelReadingStates = emptyMap()).updatedCount)
    }
    @Test fun backlogAndAcknowledgedUpdatesUseTheSameEmphasisAsUnread() {
        val unread = favoritesReadingStatus(null, "", "", "300")
        val backlog = favoritesReadingStatus(null, "299", "第299话", "300")
        assertTrue(unread.emphasized)
        assertEquals("未读", unread.text)
        assertEquals(unread.emphasized, backlog.emphasized)
        assertEquals("续读：第299话", backlog.text)
        val chapters = (298..300).map { ShelfChapter("$it", "第${it}话") }
        val caughtUp = ShelfReadingRecord(ShelfReadingKey("owner", RequestMode.WEB, "comic", "book"))
            .read("298", "第298话", true, 1).observeCatalog(chapters.take(1))
        val acknowledged = caughtUp.observeCatalog(chapters).read("299", "第299话", false, 2)
        val presentation = favoritesReadingStatus(acknowledged, "299", "第299话", "300")
        assertEquals("续读：第299话", presentation.text)
        assertEquals(unread.emphasized, presentation.emphasized)
        assertEquals(ShelfReadingStatus.READING, acknowledged.status)
    }

    @Test fun completedLatestStaysMutedAndLatestWithoutCompletionIsNotInvented() {
        val completed = ShelfReadingRecord(ShelfReadingKey("owner", RequestMode.WEB, "comic", "book"))
            .read("300", "第300话", true, 1).observeCatalog(listOf(ShelfChapter("300", "第300话")))
        val presentation = favoritesReadingStatus(completed, "300", "第300话", "300")
        assertEquals("读完", presentation.text)
        assertFalse(presentation.emphasized)
        val imported = favoritesReadingStatus(null, "300", "第300话", "300")
        assertEquals("续读：第300话", imported.text)
        assertFalse(imported.emphasized)
        assertFalse(favoritesReadingStatus(null, "300", "第300话", "").emphasized)
    }

    @Test fun filterMatchesVisibleFavoritesAndExposesStatus() {
        val chapters = listOf(ShelfChapter("one", "第一章"), ShelfChapter("two", "第二章"))
        fun item(uuid: Int, path: String, browse: BrowseInfo? = null) = FavoriteItem(
            uuid, null, null, null,
            FavoriteComic(
                "id-$uuid", true, path, path, null, null, null, 0, null, null,
                "two", "第二章", browse
            )
        )
        val unread = item(1, "unread")
        val reading = item(2, "reading", BrowseInfo(null, "reading", "one", "第一章"))
        val updated = item(3, "updated", BrowseInfo(null, "updated", "one", "第一章"))
        val caughtUp = item(4, "caught-up", BrowseInfo(null, "caught-up", "two", "第二章"))

        val updatedRecord = ShelfReadingRecord(ShelfReadingKey("owner", RequestMode.WEB, "comic", "updated"))
            .read("one", "第一章", true, 1).observeCatalog(chapters.take(1)).observeCatalog(chapters)
        val caughtUpRecord = ShelfReadingRecord(ShelfReadingKey("owner", RequestMode.WEB, "comic", "caught-up"))
            .read("two", "第二章", true, 1).observeCatalog(chapters)

        val novel = NovelShelfEntry(1, NovelBook("novel", "Novel", "", emptyList()), "two", "第二卷")
        val base = FavoritesUiState(
            isLoggedIn = true,
            favorites = listOf(unread, reading, updated, caughtUp),
            novels = listOf(novel),
            comicReadingStates = mapOf("updated" to updatedRecord, "caught-up" to caughtUpRecord)
        )
        assertEquals(listOf("unread", "reading", "updated", "caught-up"), base.copy(comicFilters = emptySet()).visibleFavorites.map { it.comic.pathWord })
        assertEquals(listOf("unread"), base.copy(comicFilters = setOf(FavoritesFilter.UNREAD)).visibleFavorites.map { it.comic.pathWord })
        assertEquals(listOf("reading"), base.copy(comicFilters = setOf(FavoritesFilter.READING)).visibleFavorites.map { it.comic.pathWord })
        assertEquals(listOf("updated"), base.copy(comicFilters = setOf(FavoritesFilter.UPDATED)).visibleFavorites.map { it.comic.pathWord })
        assertEquals(listOf("caught-up"), base.copy(comicFilters = setOf(FavoritesFilter.CAUGHT_UP)).visibleFavorites.map { it.comic.pathWord })
        assertEquals(listOf("unread", "reading"), base.copy(comicFilters = setOf(FavoritesFilter.UNREAD, FavoritesFilter.READING)).visibleFavorites.map { it.comic.pathWord })
        assertEquals(listOf("novel"), base.copy(comicFilters = setOf(FavoritesFilter.UNREAD)).visibleNovels.map { it.book.path })
        assertEquals(emptyList(), base.copy(novelFilters = setOf(FavoritesFilter.UPDATED)).visibleNovels)
        assertEquals(listOf("unread", "reading", "updated", "caught-up"), base.copy(novelFilters = setOf(FavoritesFilter.UPDATED)).visibleFavorites.map { it.comic.pathWord })

        var toggled = emptySet<FavoritesFilter>()
        toggled = toggleFavoritesFilter(toggled, FavoritesFilter.UPDATED)
        toggled = toggleFavoritesFilter(toggled, FavoritesFilter.UNREAD)
        toggled = toggleFavoritesFilter(toggled, FavoritesFilter.READING)
        toggled = toggleFavoritesFilter(toggled, FavoritesFilter.CAUGHT_UP)
        assertEquals(emptySet(), toggled)
        assertEquals(emptySet(), toggleFavoritesFilter(setOf(FavoritesFilter.UNREAD), FavoritesFilter.ALL))

        assertEquals("全部", summarizeFavoritesFilters(emptySet()))
        assertEquals("未读", summarizeFavoritesFilters(setOf(FavoritesFilter.UNREAD)))
        assertEquals("未读·在读", summarizeFavoritesFilters(setOf(FavoritesFilter.UNREAD, FavoritesFilter.READING)))
        assertEquals("未读完", summarizeFavoritesFilters(setOf(FavoritesFilter.UPDATED, FavoritesFilter.UNREAD, FavoritesFilter.READING)))
        assertEquals("读过", summarizeFavoritesFilters(setOf(FavoritesFilter.UPDATED, FavoritesFilter.READING, FavoritesFilter.CAUGHT_UP)))
        assertEquals("无更新", summarizeFavoritesFilters(setOf(FavoritesFilter.UNREAD, FavoritesFilter.READING, FavoritesFilter.CAUGHT_UP)))

        assertEquals(ShelfReadingStatus.UNREAD, favoritesReadingStatus(null, "", "", "two").status)
        assertEquals(ShelfReadingStatus.READING, favoritesReadingStatus(null, "one", "第一章", "two").status)
        assertEquals(ShelfReadingStatus.UPDATED, favoritesReadingStatus(updatedRecord, "one", "第一章", "two").status)
        assertEquals("更新：第二章", favoritesReadingStatus(updatedRecord, "one", "第一章", "two", "第二章").text)
        assertEquals("有更新", favoritesReadingStatus(updatedRecord.copy(latestName = ""), "one", "第一章", "two", "").text)
        assertEquals(ShelfReadingStatus.CAUGHT_UP, favoritesReadingStatus(caughtUpRecord, "two", "第二章", "two").status)
    }
}
