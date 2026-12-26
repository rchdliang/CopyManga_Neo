package com.rchdliang.copymanga_neo.multiplatform.ui.home

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.width
import com.rchdliang.copymanga_neo.domain.model.Author
import com.rchdliang.copymanga_neo.domain.model.ComicSummary
import com.rchdliang.copymanga_neo.domain.model.NovelBook
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3ExpressiveApi::class)
class HomeCompactLayoutUiTest {
    private val sampleComics = listOf(
        ComicSummary(
            name = "拔出圣剑的勇者变成了女孩子",
            pathWord = "sword-hero",
            cover = null,
            author = listOf(Author("福岡太郎", "fukuoka")),
            females = null,
            males = null,
            theme = null,
            popular = null,
            authorAlias = null
        ),
        ComicSummary(
            name = "脑洞少女上原同学初恋中",
            pathWord = "uehara-san",
            cover = null,
            author = listOf(Author("ほとむら", "hotomura")),
            females = null,
            males = null,
            theme = null,
            popular = null,
            authorAlias = null
        ),
        ComicSummary(
            name = "绝对城学长的妖怪学讲座",
            pathWord = "zettaijou",
            cover = null,
            author = listOf(Author("峰守ひろかず", "minemori")),
            females = null,
            males = null,
            theme = null,
            popular = null,
            authorAlias = null
        ),
        ComicSummary(
            name = "人形机器人玛丽 Plus",
            pathWord = "marie-plus",
            cover = null,
            author = listOf(Author("あきもと明希", "akimoto")),
            females = null,
            males = null,
            theme = null,
            popular = null,
            authorAlias = null
        ),
        ComicSummary(
            name = "无用圣女的异世界美食之旅",
            pathWord = "saint-gourmet",
            cover = null,
            author = listOf(Author("米織", "yoneori")),
            females = null,
            males = null,
            theme = null,
            popular = null,
            authorAlias = null
        )
    )

    @Test
    fun insertedBooksMoveExistingCardsWithoutChangingRowHeight() =
        runSkikoComposeUiTest(size = Size(384f, 854f)) {
            val inserted = mutableStateOf(false)
            val books = sampleComics.take(3)
            val newBook = sampleComics.last()
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f), LocalInspectionMode provides true) {
                    CopyManga_NeoTheme(dynamicColor = false) {
                        val comics = if (inserted.value) listOf(newBook) + books else books
                        HomeContent(
                            uiState = HomeUiState(recComicList = comics, filterReady = true),
                            novels = HomeNovelUiState(
                                books = comics.map { NovelBook(it.pathWord, "小说" + it.name, "", emptyList()) },
                                loading = false
                            ),
                            onComicClick = {}, onNavigateToSearch = {}, onRefresh = {}
                        )
                    }
                }
            }
            fun card(title: String) = onNode(hasClickAction() and hasText(title)).getBoundsInRoot()
            val titles = listOf(books.first().name, "小说" + books.first().name)
            val before = titles.map { card(it) }
            mainClock.autoAdvance = false
            runOnIdle { inserted.value = true }
            mainClock.advanceTimeBy(96)
            val during = titles.map { card(it) }
            mainClock.advanceTimeBy(220)
            val after = titles.map { card(it) }
            for (i in titles.indices) {
                assertTrue(before[i].left < during[i].left && during[i].left < after[i].left,
                    "Expected a slide for ${titles[i]}: ${before[i]} -> ${during[i]} -> ${after[i]}")
                assertEquals(before[i].top, during[i].top)
                assertEquals(before[i].top, after[i].top)
                assertEquals(before[i].height, after[i].height)
            }
            assertEquals(before.first().left, card(newBook.name).left)
            assertEquals(before.last().left, card("小说" + newBook.name).left)
        }

    @Test
    fun verticalRoundTripKeepsRecommendedRowPosition() = runSkikoComposeUiTest(size = Size(384f, 520f)) {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f), LocalInspectionMode provides true) {
                CopyManga_NeoTheme(dynamicColor = false) {
                    HomeContent(
                        uiState = HomeUiState(
                            recComicList = sampleComics,
                            hotComics = listOf(sampleComics.first().copy(name = "热门作品")),
                            newComics = listOf(sampleComics.first().copy(name = "新作")),
                            finishComics = listOf(sampleComics.first().copy(name = "完结作品")),
                            filterReady = true,
                            readyShelves = HomeShelf.entries.toSet()
                        ),
                        onComicClick = {},
                        onNavigateToSearch = {},
                        onRefresh = {}
                    )
                }
            }
        }
        onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText(sampleComics.first().name)))
            .performScrollToIndex(sampleComics.lastIndex)
        val last = onNodeWithText(sampleComics.last().name)
        last.assertIsDisplayed()
        val before = last.getBoundsInRoot().left
        // 卡片最近的滚动容器是横向书单，显式操作外层的纵向滚动轴。
        val page = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        page.performSemanticsAction(SemanticsActions.ScrollBy) { assertTrue(it(0f, 2_000f)) }
        waitForIdle()
        onNodeWithText("完结作品").assertIsDisplayed()
        last.assertIsNotDisplayed()
        page.performSemanticsAction(SemanticsActions.ScrollBy) { assertTrue(it(0f, -2_000f)) }
        waitForIdle()
        onNodeWithText("漫画推荐").assertIsDisplayed()
        last.assertIsDisplayed()
        assertEquals(before, last.getBoundsInRoot().left)
    }

    @Test
    fun phoneHomeUsesCompactHorizontalPaddingAndShowsLongTitlesWithoutHeavyOverlay() =
        runSkikoComposeUiTest(size = Size(384f, 854f)) {
            var touchSlop = 0f
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true
                ) {
                    touchSlop = LocalViewConfiguration.current.touchSlop
                    CopyManga_NeoTheme(dynamicColor = false) {
                        Surface {
                            HomeContent(
                                uiState = HomeUiState(
                                    recComicList = sampleComics,
                                    filterReady = true,
                                    readyShelves = setOf(HomeShelf.RECOMMENDED)
                                ),
                                onComicClick = {},
                                onNavigateToSearch = {},
                                onRefresh = {}
                            )
                        }
                    }
                }
            }

            val firstTitle = sampleComics.first().name
            val firstCardNode = onNode(hasClickAction() and hasText(firstTitle))
            val firstCardBounds = firstCardNode
                .assertIsDisplayed()
                .getBoundsInRoot()
            assertEquals(16f, firstCardBounds.left.value, 0.5f)
            assertEquals(112f, firstCardBounds.width.value, 0.5f)

            val fourthTitle = sampleComics[3].name
            val fourthIdleNodes = onAllNodes(hasClickAction() and hasText(fourthTitle)).fetchSemanticsNodes()
            assertTrue(
                fourthIdleNodes.all { it.boundsInRoot.width <= 0f },
                "Expected 4th card to stay hidden at rest, got ${fourthIdleNodes.map { it.boundsInRoot }}"
            )

            val firstTitleNode = onNodeWithText(firstTitle, useUnmergedTree = true).assertIsDisplayed()
            val firstTitleBounds = firstTitleNode.getBoundsInRoot()
            val overlayHeight = firstCardBounds.bottom - (firstTitleBounds.top - 4.dp)
            val overlayRatio = overlayHeight / firstCardBounds.height
            assertTrue(overlayRatio <= 0.46f, "Expected overlayRatio <= 0.46f, got $overlayRatio")

            sampleComics.take(3).forEach { comic ->
                val layouts = mutableListOf<TextLayoutResult>()
                onNodeWithText(comic.name, useUnmergedTree = true)
                    .assertIsDisplayed()
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
                val layout = layouts.single()
                assertEquals(14.sp, layout.layoutInput.style.fontSize, comic.name)
                assertFalse(layout.hasVisualOverflow, "Title unexpectedly overflowed: ${comic.name}")
            }

            // 向左轻滑 4dp：首卡可滑入 8dp 留白区不被遮挡，同时第 4 张卡片开始露出。
            onNode(hasClickAction() and hasText(sampleComics[1].name)).performTouchInput {
                down(center)
                moveBy(Offset(-(touchSlop + 4f), 0f))
                advanceEventTime(500L)
                up()
            }
            waitForIdle()
            val scrolledBounds = firstCardNode.getBoundsInRoot()
            assertTrue(
                scrolledBounds.left >= 8.dp && scrolledBounds.left < 16.dp,
                "Expected scrolled left in [8.dp, 16.dp), got ${scrolledBounds.left}"
            )
            onNode(hasClickAction() and hasText(fourthTitle)).assertIsDisplayed()
        }

    @Test
    fun tabletHomeKeepsStandardHorizontalPaddingAndTypography() =
        runSkikoComposeUiTest(size = Size(1280f, 800f)) {
            var profileClicks = 0
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true
                ) {
                    CopyManga_NeoTheme(dynamicColor = false) {
                        Surface {
                            HomeContent(
                                uiState = HomeUiState(
                                    recComicList = sampleComics,
                                    filterReady = true,
                                    readyShelves = setOf(HomeShelf.RECOMMENDED)
                                ),
                                onComicClick = {},
                                onNavigateToSearch = {},
                                onRefresh = {},
                                onNavigateToProfile = { profileClicks++ }
                            )
                        }
                    }
                }
            }

            val firstTitle = sampleComics.first().name
            val firstCardBounds = onNode(hasClickAction() and hasText(firstTitle))
                .assertIsDisplayed()
                .getBoundsInRoot()
            assertEquals(36f, firstCardBounds.left.value, 0.5f)

            val homeTitleBounds = onNodeWithText("首页")
                .assertIsDisplayed()
                .getBoundsInRoot()
            assertEquals(24f, homeTitleBounds.left.value, 0.5f)

            val avatarBounds = onNodeWithContentDescription("用户头像", useUnmergedTree = true)
                .assertIsDisplayed()
                .getBoundsInRoot()
            val searchBarBounds = onNode(hasClickAction() and hasText("搜索 & 探索"))
                .assertIsDisplayed()
                .getBoundsInRoot()
            assertTrue(avatarBounds.right.value <= 1256.5f && avatarBounds.left > searchBarBounds.right)
            assertEquals(1204f, searchBarBounds.right.value, 0.5f)
            assertEquals(340f, searchBarBounds.width.value, 0.5f)
            onNodeWithContentDescription("用户头像").performClick()
            assertEquals(1, profileClicks)

            val layouts = mutableListOf<TextLayoutResult>()
            onNodeWithText(firstTitle, useUnmergedTree = true)
                .assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
            val layout = layouts.single()
            assertEquals(16.sp, layout.layoutInput.style.fontSize)
        }

    @Test
    fun homeRankSectionKeepsBreathingRoomBelowPeriodButtons() =
        runSkikoComposeUiTest(size = Size(1280f, 800f)) {
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true
                ) {
                    CopyManga_NeoTheme(dynamicColor = false) {
                        Surface {
                            HomeContent(
                                uiState = HomeUiState(
                                    rankComics = sampleComics,
                                    filterReady = true,
                                    readyShelves = setOf(HomeShelf.RANKS)
                                ),
                                onComicClick = {},
                                onNavigateToSearch = {},
                                onRefresh = {}
                            )
                        }
                    }
                }
            }

            val titleBounds = onNodeWithText("排行榜").assertIsDisplayed().getBoundsInRoot()
            val dayBounds = onNodeWithText("日榜").assertIsDisplayed().getBoundsInRoot()
            val cardBounds = onNode(hasClickAction() and hasText(sampleComics.first().name))
                .assertIsDisplayed()
                .getBoundsInRoot()
            assertTrue(
                dayBounds.top.value - titleBounds.bottom.value >= 5f,
                "Expected gap >= 5dp between section title and period group, got ${dayBounds.top - titleBounds.bottom}"
            )
            assertTrue(
                cardBounds.top.value - dayBounds.bottom.value >= 10f,
                "Expected gap >= 10dp between period group and cards, got ${cardBounds.top - dayBounds.bottom}"
            )
        }

    @Test
    fun phoneHomeCollapsesSearchBarOnScrollDownAndReappearsOnScrollUp() =
        runSkikoComposeUiTest(size = Size(384f, 520f)) {
            var searchClicks = 0
            var touchSlop = 0f
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true
                ) {
                    touchSlop = LocalViewConfiguration.current.touchSlop
                    CopyManga_NeoTheme(dynamicColor = false) {
                        Surface {
                            HomeContent(
                                uiState = HomeUiState(
                                    recComicList = sampleComics,
                                    hotComics = sampleComics,
                                    newComics = sampleComics,
                                    finishComics = sampleComics,
                                    filterReady = true,
                                    readyShelves = HomeShelf.entries.toSet()
                                ),
                                onComicClick = {},
                                onNavigateToSearch = { searchClicks++ },
                                onRefresh = {}
                            )
                        }
                    }
                }
            }

            val searchNode = onNode(hasClickAction() and hasText("搜索 & 探索"))
            val initialBounds = searchNode.assertIsDisplayed().getBoundsInRoot()
            assertEquals(8f, initialBounds.top.value, 0.5f)

            val page = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            // 向下浏览：先收起搜索栏，再继续滚动内容。
            page.performTouchInput {
                down(center)
                moveBy(Offset(0f, -(touchSlop + 220f)))
                advanceEventTime(300L)
                up()
            }
            mainClock.advanceTimeBy(300L)
            waitForIdle()
            searchNode.assertIsNotDisplayed()

            // 在页面中部轻微上滑：不需要回到顶部，搜索栏立即重新出现并可点击。
            page.performTouchInput {
                down(center)
                moveBy(Offset(0f, touchSlop + 90f))
                advanceEventTime(300L)
                up()
            }
            mainClock.advanceTimeBy(300L)
            waitForIdle()
            val reappearedBounds = searchNode.assertIsDisplayed().getBoundsInRoot()
            assertEquals(initialBounds.top.value, reappearedBounds.top.value, 1f)
            searchNode.performClick()
            assertEquals(1, searchClicks)
        }
}
