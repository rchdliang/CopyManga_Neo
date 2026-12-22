package com.rchdliang.copymanga_neo.multiplatform.ui.search

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import com.rchdliang.copymanga_neo.domain.model.Author
import com.rchdliang.copymanga_neo.domain.model.ComicSummary
import com.rchdliang.copymanga_neo.domain.model.ComicTopic
import com.rchdliang.copymanga_neo.multiplatform.ui.explore.ComicExploreContent
import com.rchdliang.copymanga_neo.multiplatform.ui.explore.ComicExploreUiState
import com.rchdliang.copymanga_neo.multiplatform.ui.explore.ExploreSection
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SecondaryDiscoveryLayoutUiTest {
    private fun sampleComics(count: Int) = (0 until count).map { index ->
        ComicSummary(
            name = "漫画$index",
            pathWord = "book-$index",
            cover = null,
            author = listOf(Author("作者$index", null)),
            females = null,
            males = null,
            theme = null,
            popular = 1000 + index,
            authorAlias = null
        )
    }

    private fun visibleIconLeft(bounds: androidx.compose.ui.unit.DpRect): Float =
        (bounds.left.value + bounds.right.value) / 2f - 12f

    private fun visibleIconRight(bounds: androidx.compose.ui.unit.DpRect): Float =
        (bounds.left.value + bounds.right.value) / 2f + 12f

    @Test
    fun searchTopBarMergesAndGridAlignsToFullWidthOnTablet() = runSkikoComposeUiTest(size = Size(1206f, 800f)) {
        val state = SearchUiState(
            compactLayout = true,
            total = 24,
            searchResults = sampleComics(12)
        )
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                CopyManga_NeoTheme {
                    SearchScreen(
                        uiState = state,
                        onQueryChange = {},
                        onSearch = {},
                        onClear = {},
                        onQueryTypeChange = {},
                        onComicClick = {}
                    )
                }
            }
        }
        onNodeWithText("搜索").assertDoesNotExist()
        val back = onNodeWithContentDescription("返回").getBoundsInRoot()
        val input = onNode(hasSetTextAction()).getBoundsInRoot()
        val share = onNodeWithContentDescription("分享").getBoundsInRoot()
        // 按按钮中心推算 24dp 可见图标边缘，避免依赖 IconButton 布局框尺寸（40dp/48dp）。
        assertEquals(24f, visibleIconLeft(back), 1f)
        assertEquals(1182f, visibleIconRight(share), 1f)
        assertTrue(input.left.value >= back.right.value - 1f && input.right.value <= share.left.value + 1f)
        assertTrue(input.top < back.bottom && input.bottom > back.top)
        assertTrue(input.right.value - input.left.value > 900f, "搜索输入框应随平板全宽展开，不受 720dp 限制")

        val first = onNodeWithText("漫画0").getBoundsInRoot()
        val eighth = onNodeWithText("漫画7").getBoundsInRoot()
        val ninth = onNodeWithText("漫画8").getBoundsInRoot()
        assertEquals(24f, first.left.value, 1f)
        assertEquals(1182f, eighth.right.value, 1f)
        assertEquals(first.top.value, eighth.top.value, 1f)
        assertTrue(ninth.top > first.bottom)
    }

    @Test
    fun searchTopBarFitsPhoneWithoutWrappingAndUsesThreeColumns() = runSkikoComposeUiTest(size = Size(360f, 800f)) {
        val state = SearchUiState(
            compactLayout = true,
            total = 12,
            searchResults = sampleComics(6)
        )
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                CopyManga_NeoTheme {
                    SearchScreen(
                        uiState = state,
                        onQueryChange = {},
                        onSearch = {},
                        onClear = {},
                        onQueryTypeChange = {},
                        onComicClick = {}
                    )
                }
            }
        }
        val back = onNodeWithContentDescription("返回").getBoundsInRoot()
        val input = onNode(hasSetTextAction()).getBoundsInRoot()
        val share = onNodeWithContentDescription("分享").getBoundsInRoot()
        assertEquals(16f, visibleIconLeft(back), 1f)
        assertEquals(344f, visibleIconRight(share), 1f)
        assertTrue(input.top < back.bottom && input.bottom > back.top)
        val placeholderLayouts = mutableListOf<TextLayoutResult>()
        onNodeWithText("搜索漫画", useUnmergedTree = true).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(placeholderLayouts)) }
        assertEquals(1, placeholderLayouts.single().lineCount)
        assertFalse(placeholderLayouts.single().isLineEllipsized(0))

        val first = onNodeWithText("漫画0").getBoundsInRoot()
        val third = onNodeWithText("漫画2").getBoundsInRoot()
        val fourth = onNodeWithText("漫画3").getBoundsInRoot()
        assertEquals(16f, first.left.value, 1f)
        assertEquals(344f, third.right.value, 1f)
        assertEquals(first.top.value, third.top.value, 1f)
        assertTrue(fourth.top > first.bottom)
    }

    @Test
    fun topicDetailAlignsHeaderAndUsesUnifiedColumnsOnTabletAndPhone() = runSkikoComposeUiTest(size = Size(1206f, 800f)) {
        val state = ComicExploreUiState(
            section = ExploreSection.TOPICS,
            topic = ComicTopic("topic-1", "专题标题", null, "专题简介"),
            comics = sampleComics(12)
        )
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                CopyManga_NeoTheme {
                    ComicExploreContent(
                        state = state,
                        onComicClick = {},
                        onNavigateBack = {},
                        onOpenTopic = {},
                        onRefresh = {},
                        onPullToRefresh = {},
                        onLoadMore = {},
                        onRankAudience = {},
                        onRankPeriod = {},
                        onTop = {},
                        onTheme = {},
                        onOrdering = {}
                    )
                }
            }
        }
        val back = onNodeWithContentDescription("返回").getBoundsInRoot()
        val share = onNodeWithContentDescription("分享").getBoundsInRoot()
        val sectionTitle = onNodeWithText("专题漫画").getBoundsInRoot()
        assertEquals(24f, visibleIconLeft(back), 1f)
        assertEquals(24f, sectionTitle.left.value, 1f)
        assertEquals(1182f, visibleIconRight(share), 1f)

        val firstCard = onNode(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasText("漫画0")).getBoundsInRoot()
        val thirdCard = onNode(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasText("漫画2")).getBoundsInRoot()
        val fourthCard = onNode(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasText("漫画3")).getBoundsInRoot()
        assertEquals(24f, firstCard.left.value, 1f)
        assertEquals(1182f, thirdCard.right.value, 1f)
        assertEquals(firstCard.top.value, thirdCard.top.value, 1f)
        assertTrue(fourthCard.top > firstCard.bottom)
    }

    @Test
    fun topicDetailUsesSingleColumnHorizontalCardsOnPhone() = runSkikoComposeUiTest(size = Size(360f, 800f)) {
        val state = ComicExploreUiState(
            section = ExploreSection.TOPICS,
            topic = ComicTopic("topic-1", "专题标题", null, "专题简介"),
            comics = sampleComics(6)
        )
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                CopyManga_NeoTheme {
                    ComicExploreContent(
                        state = state,
                        onComicClick = {},
                        onNavigateBack = {},
                        onOpenTopic = {},
                        onRefresh = {},
                        onPullToRefresh = {},
                        onLoadMore = {},
                        onRankAudience = {},
                        onRankPeriod = {},
                        onTop = {},
                        onTheme = {},
                        onOrdering = {}
                    )
                }
            }
        }
        val sectionTitle = onNodeWithText("专题漫画").getBoundsInRoot()
        val back = onNodeWithContentDescription("返回").getBoundsInRoot()
        assertEquals(16f, visibleIconLeft(back), 1f)
        assertEquals(16f, sectionTitle.left.value, 1f)

        val firstCard = onNode(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasText("漫画0")).getBoundsInRoot()
        val secondCard = onNode(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasText("漫画1")).getBoundsInRoot()
        assertEquals(16f, firstCard.left.value, 1f)
        assertEquals(344f, firstCard.right.value, 1f)
        assertTrue(secondCard.top > firstCard.bottom)
    }

    @Test
    fun ranksMergesAudienceAndPeriodIntoSingleRowOnTabletAndShowsRightSideTitle() = runSkikoComposeUiTest(size = Size(1206f, 800f)) {
        var selectedAudience: String? = null
        val state = ComicExploreUiState(
            section = ExploreSection.RANKS,
            comics = sampleComics(6)
        )
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                CopyManga_NeoTheme {
                    ComicExploreContent(
                        state = state,
                        onComicClick = {},
                        onNavigateBack = {},
                        onOpenTopic = {},
                        onRefresh = {},
                        onPullToRefresh = {},
                        onLoadMore = {},
                        onRankAudience = { selectedAudience = it },
                        onRankPeriod = {},
                        onTop = {},
                        onTheme = {},
                        onOrdering = {}
                    )
                }
            }
        }
        onNodeWithText("受众").assertDoesNotExist()
        onNodeWithText("时间").assertDoesNotExist()
        val back = onNodeWithContentDescription("返回").getBoundsInRoot()
        val share = onNodeWithContentDescription("分享").getBoundsInRoot()
        val title = onNodeWithText("排行榜").getBoundsInRoot()
        val male = onNodeWithText("男榜").getBoundsInRoot()
        val day = onNodeWithText("日榜").getBoundsInRoot()
        val week = onNodeWithText("周榜").getBoundsInRoot()
        val month = onNodeWithText("月榜").getBoundsInRoot()
        val total = onNodeWithText("总榜").getBoundsInRoot()
        assertEquals(24f, visibleIconLeft(back), 1f)
        assertEquals(1182f, visibleIconRight(share), 1f)
        val centerY = (title.top.value + title.bottom.value) / 2f
        assertEquals(centerY, (male.top.value + male.bottom.value) / 2f, 4f)
        assertEquals(centerY, (day.top.value + day.bottom.value) / 2f, 4f)
        assertEquals(centerY, (week.top.value + week.bottom.value) / 2f, 4f)
        assertEquals(centerY, (month.top.value + month.bottom.value) / 2f, 4f)
        assertEquals(centerY, (total.top.value + total.bottom.value) / 2f, 4f)
        assertEquals(centerY, (share.top.value + share.bottom.value) / 2f, 4f)
        assertTrue(male.left.value >= title.right.value - 2f)
        assertTrue(day.left > male.right)
        assertTrue(total.right.value <= share.left.value + 2f)

        onNodeWithText("男榜").performClick()
        assertEquals("female", selectedAudience)

        val firstCard = onNode(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasText("漫画0")).getBoundsInRoot()
        val titleBounds = onNodeWithText("漫画0", useUnmergedTree = true).getBoundsInRoot()
        assertTrue(titleBounds.left.value > firstCard.left.value + 100f, "标题应位于封面右侧，title=$titleBounds, card=$firstCard")
    }

    @Test
    fun ranksPlacesCompactPeriodGroupBelowTopBarOnPhoneAndSupportsSwipe() = runSkikoComposeUiTest(size = Size(360f, 800f)) {
        var selectedPeriod = "day"
        val state = ComicExploreUiState(
            section = ExploreSection.RANKS,
            comics = sampleComics(6)
        )
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                CopyManga_NeoTheme {
                    ComicExploreContent(
                        state = state,
                        onComicClick = {},
                        onNavigateBack = {},
                        onOpenTopic = {},
                        onRefresh = {},
                        onPullToRefresh = {},
                        onLoadMore = {},
                        onRankAudience = {},
                        onRankPeriod = { selectedPeriod = it },
                        onTop = {},
                        onTheme = {},
                        onOrdering = {}
                    )
                }
            }
        }
        val back = onNodeWithContentDescription("返回").getBoundsInRoot()
        val share = onNodeWithContentDescription("分享").getBoundsInRoot()
        val title = onNodeWithText("排行榜").getBoundsInRoot()
        val male = onNodeWithText("男榜").getBoundsInRoot()
        val day = onNodeWithText("日榜").getBoundsInRoot()
        val total = onNodeWithText("总榜").getBoundsInRoot()
        val firstCard = onNode(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasText("漫画0")).getBoundsInRoot()

        assertEquals(16f, visibleIconLeft(back), 1f)
        assertEquals(344f, visibleIconRight(share), 1f)
        val topRowY = (title.top.value + title.bottom.value) / 2f
        assertEquals(topRowY, (male.top.value + male.bottom.value) / 2f, 4f)
        assertEquals(16f, day.left.value, 2f)
        assertTrue(total.right.value <= 344f, "四榜连接按钮组在窄屏不应超出右基准线: $total")
        assertTrue(day.top >= title.bottom, "窄屏连接按钮组应位于标题行下方: day=$day, title=$title")
        assertTrue(firstCard.top > day.bottom, "首张卡片应位于连接按钮组下方: card=$firstCard, day=$day")

        onNodeWithText("漫画0").performTouchInput { swipeLeft() }
        waitForIdle()
        assertEquals("week", selectedPeriod)
    }
}
