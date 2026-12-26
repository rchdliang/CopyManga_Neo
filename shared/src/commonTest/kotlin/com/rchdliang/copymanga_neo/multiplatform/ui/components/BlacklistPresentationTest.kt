package com.rchdliang.copymanga_neo.multiplatform.ui.components

import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.repository.ComicLoadingSettings
import kotlin.test.*

class BlacklistPresentationTest {
    @Test fun refreshedCardsKeepServerOrderAndReplaceFallbackByPath() {
        fun cards(ids: String, suffix: String) = ids.map {
            ComicSummary("$it$suffix", it.toString(), null, null, null, null, null, null, null)
        }
        val previous = cards("ABCDEF", "old")
        fun page(ids: String, blocked: String = "") = fillCardWindow(cards(ids, "new"), previous, 6, { it.pathWord }) {
            if (it.pathWord in blocked) ComicCoverVisibility.BLURRED else ComicCoverVisibility.VISIBLE
        }
        val first = page("GHKL")
        assertEquals("GHKLAB", first.items.joinToString("") { it.pathWord })
        assertEquals(setOf("A", "B"), first.fallbackKeys)
        assertEquals(4, first.current.size)
        assertEquals("GHKLBC", page("GHKL", "A").items.joinToString("") { it.pathWord })
        val next = page("GHKLB")
        assertEquals("GHKLBA", next.items.joinToString("") { it.pathWord })
        assertEquals("Bnew", next.items[4].name)
        assertEquals(setOf("A"), next.fallbackKeys)
        assertEquals("GHKLMNA", page("GHKLMNA").items.joinToString("") { it.pathWord })
    }

    @Test fun stopAfterTwoEmptyPagesAndResumeOnProgressOrManualAction() {
        val limit = AutoPageLimit()
        limit.requested(2)
        assertFalse(limit.paused(listOf(1, 2, 3), listOf(1)))
        limit.requested(3)
        val raw = listOf(1, 2, 3, 4)
        assertTrue(limit.paused(raw, listOf(1)))
        assertFalse(limit.paused(raw, listOf(1, 4)))
        limit.reset()
        assertFalse(limit.paused(raw, emptyList()))
    }

    @Test fun filteringFollowsCardModeAndKeepsRawResults() {
        val tag = Theme("标签", "tag")
        val books = listOf("a", "b", "c").map { ComicSummary(it, it, null, null, null, null, null, null, null) }
        val novels = books.map { NovelBook(it.name, it.name, "", emptyList()) }
        val resolved = mapOf("b" to novels[1].copy(themes = listOf(NovelTag("标签", "tag"))))
        fun state(mode: ComicLoadingMode, hide: Boolean = false) = ComicPresentationUiState(
            metadata = mapOf("b" to ComicCardMetadata("b", listOf(tag), null, null, null, 0)),
            ready = true, blocked = listOf(tag), blockedComics = setOf("a"), blockedNovels = setOf("c"),
            loading = ComicLoadingSettings(mode, ComicRefreshInterval.WEEKLY), hideBlocked = hide
        )
        val blur = state(ComicLoadingMode.FULL)
        assertSame(books, blur.visibleComics(books, true))
        assertEquals(ComicCoverVisibility.BLURRED, blur.visibility("a"))
        for (mode in ComicLoadingMode.entries) for (detail in listOf(false, true)) {
            val hide = state(mode, true)
            val tags = mode == ComicLoadingMode.FULL || mode == ComicLoadingMode.ON_DEMAND && detail
            assertEquals(if (tags) books.takeLast(1) else books.drop(1), hide.visibleComics(books, detail))
            assertEquals(if (tags) novels.take(1) else novels.dropLast(1), hide.visibleNovels(novels, detail, resolved))
        }
    }
}
