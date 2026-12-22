package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.repository.ComicLoadingSettings
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class NovelPreviewUiTest {
    private val seed = NovelBook("same-path", "轻小说标题", "", listOf(NovelTag("作者", "author")))
    private val detail = seed.copy(brief = "轻小说的完整简介", themes = listOf(NovelTag("小说题材", "tag")), popular = 1200, updated = "2026-10-19")

    @Test fun novelTagFilteringFollowsLoadingModeAndManualBlocksAlwaysApply() {
        val tag = Theme("小说题材", "other-id")
        val key = novelTransitionPath(seed.path)
        fun state(mode: ComicLoadingMode, manual: Boolean = false) = ComicPresentationUiState(
            ready = true, blocked = listOf(tag),
            blockedNovels = if (manual) setOf(seed.path) else emptySet(),
            loading = ComicLoadingSettings(mode, ComicRefreshInterval.WEEKLY)
        )
        val full = state(ComicLoadingMode.FULL)
        assertEquals(ComicCoverVisibility.PENDING, full.visibility(key, novel = seed))
        assertEquals(ComicCoverVisibility.BLURRED, full.visibility(key, novel = detail))
        val demand = state(ComicLoadingMode.ON_DEMAND)
        assertEquals(ComicCoverVisibility.VISIBLE, demand.visibility(key, novel = detail))
        assertEquals(ComicCoverVisibility.BLURRED, demand.visibility(key, true, detail))
        assertEquals(ComicCoverVisibility.VISIBLE, state(ComicLoadingMode.OFF).visibility(key, true, detail))
        ComicLoadingMode.entries.forEach { mode ->
            assertEquals(ComicCoverVisibility.BLURRED, state(mode, true).visibility(key))
        }
    }

    @Test fun onDemandNovelOnlyRequestsVisibleHorizontalCardAndBlursAfterResolution() = runSkikoComposeUiTest {
        val requests = mutableListOf<String>()
        val state = mutableStateOf(ComicPresentationUiState(
            ready = true, blocked = listOf(Theme("小说题材", "other-id")),
            loading = ComicLoadingSettings(ComicLoadingMode.ON_DEMAND, ComicRefreshInterval.WEEKLY)
        ))
        var preview by mutableStateOf(NovelPreviewUiState())
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                BookPresentationHost(state, { _, _ -> fail("comic request") }, {}, preview, {}, {},
                    onNovelPreload = { books, _ -> requests.addAll(books.map { it.path }) }) {
                    Column(Modifier.width(360.dp)) {
                        NovelPreloadEffect(listOf(seed))
                        NovelTransitionCard(seed, "home", {}, Modifier.width(120.dp))
                        NovelTransitionCard(seed, "search", {}, compact = false)
                    }
                }
            }
        }
        mainClock.advanceTimeBy(300)
        runOnIdle {
            assertEquals(listOf(seed.path), requests)
            preview = NovelPreviewUiState(books = mapOf(seed.path to detail))
        }
        onAllNodesWithContentDescription("已模糊黑名单封面").assertCountEquals(1)
    }

    @Test fun longPressSharesOverlayAndNeverRequestsComicMetadata() = runSkikoComposeUiTest(size = Size(800f, 500f)) {
        var preview by mutableStateOf(NovelPreviewUiState())
        var opened = false
        val comicRequests = mutableListOf<String>()
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    BookPresentationHost(remember { mutableStateOf(ComicPresentationUiState(ready = true)) },
                        { paths, _ -> comicRequests += paths }, {}, preview,
                        { book -> preview = preview.copy(book = book?.let { detail }) }, {}) {
                        Box(Modifier.padding(24.dp)) {
                            NovelTransitionCard(seed, "home", { opened = true }, Modifier.width(144.dp))
                        }
                    }
                }
            }
        }
        onNodeWithText("轻小说标题").performTouchInput { longClick() }
        onNodeWithText("轻小说的完整简介").assertIsDisplayed()
        onNodeWithText("小说题材").assertIsDisplayed()
        assertTrue(comicRequests.isEmpty())
        onRoot().performTouchInput { click(Offset(760f, 470f)) }
        onNodeWithText("轻小说的完整简介").assertDoesNotExist()
        assertFalse(opened)
        onNodeWithText("轻小说标题").performTouchInput { longClick() }
        onNodeWithText("轻小说的完整简介").performClick()
        assertTrue(opened)
        onNodeWithText("轻小说的完整简介").assertDoesNotExist()
        assertTrue(comicRequests.isEmpty())
    }

    @Test fun scrollingOrMovingSourceRemovesPreviewBeforeCollapseFinishes() = runSkikoComposeUiTest(size = Size(800f, 500f)) {
        val scroll = NestedScrollDispatcher()
        var sourceOffset by mutableIntStateOf(0)
        var clicks = 0
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    BookPresentationHost(remember { mutableStateOf(ComicPresentationUiState(ready = true)) }, { _, _ -> }, {},
                        NovelPreviewUiState(), {}, {}) {
                        Box(Modifier.padding(24.dp)
                            .offset { IntOffset(0, sourceOffset) }
                            .nestedScroll(remember { object : NestedScrollConnection {} }, scroll)) {
                            NovelTransitionCard(detail, "browse", { clicks++ }, Modifier.width(144.dp))
                        }
                    }
                }
            }
        }
        fun openPreview() {
            mainClock.autoAdvance = true
            onNodeWithText(detail.name).performTouchInput { longClick() }
            onNodeWithText(detail.brief).assertIsDisplayed()
            mainClock.autoAdvance = false
        }
        openPreview()
        runOnIdle {
            assertEquals(Offset.Zero, scroll.dispatchPreScroll(Offset(0f, -20f), NestedScrollSource.UserInput))
        }
        mainClock.advanceTimeByFrame()
        onNodeWithText(detail.brief).assertDoesNotExist()

        openPreview()
        runOnIdle { sourceOffset = 32 }
        repeat(2) { mainClock.advanceTimeByFrame() }
        onNodeWithText(detail.brief).assertDoesNotExist()
        mainClock.autoAdvance = true
        onNodeWithText(detail.name).performClick()
        assertEquals(1, clicks)
    }

    @Test fun failedNovelPreviewRetriesWithoutOpeningTheBook() = runSkikoComposeUiTest(size = Size(800f, 500f)) {
        var preview by mutableStateOf(NovelPreviewUiState())
        var retries = 0
        var opened = false
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    BookPresentationHost(remember { mutableStateOf(ComicPresentationUiState(ready = true)) }, { _, _ -> error("Comic request") }, {},
                        preview, { book -> preview = preview.copy(book = book, error = if (book == null) null else "offline") },
                        { retries++; preview = preview.copy(book = detail, error = null) }) {
                        Box(Modifier.padding(24.dp)) {
                            NovelTransitionCard(seed, "browse", { opened = true }, Modifier.width(144.dp))
                        }
                    }
                }
            }
        }
        onNodeWithText("轻小说标题").performTouchInput { longClick() }
        onNodeWithText("重试").performClick()
        assertEquals(1, retries)
        assertFalse(opened)
        onNodeWithText("轻小说的完整简介").assertIsDisplayed()
    }

    @Test fun bookshelfLongPressKeepsSelectionInsteadOfOpeningPreview() = runSkikoComposeUiTest {
        var selections = 0
        var previews = 0
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    BookPresentationHost(remember { mutableStateOf(ComicPresentationUiState(ready = true)) }, { _, _ -> error("Comic request") }, {},
                        NovelPreviewUiState(), { if (it != null) previews++ }, {}) {
                        NovelTransitionCard(seed, "bookshelf", {}, Modifier.width(144.dp),
                            onLongClick = { selections++ })
                    }
                }
            }
        }
        onNodeWithText("轻小说标题").performTouchInput { longClick() }
        assertEquals(1, selections)
        assertEquals(0, previews)
    }
}
