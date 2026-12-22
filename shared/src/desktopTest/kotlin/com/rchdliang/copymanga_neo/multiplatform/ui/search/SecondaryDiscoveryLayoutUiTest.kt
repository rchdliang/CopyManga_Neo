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
import androidx.compose.ui.test.performSemanticsAction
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

        val first = onNodeWithText("漫画0").getBoundsInRoot()
        val eighth = onNodeWithText("漫画7").getBoundsInRoot()
        val ninth = onNodeWithText("漫画8").getBoundsInRoot()
        assertEquals(first.top.value, eighth.top.value, 1f)
        assertTrue(ninth.top > first.bottom)
    }

    @Test
    fun topicDetailUsesThreeColumnsOnPhone() = runSkikoComposeUiTest(size = Size(360f, 800f)) {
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

        val first = onNodeWithText("漫画0").getBoundsInRoot()
        val third = onNodeWithText("漫画2").getBoundsInRoot()
        val fourth = onNodeWithText("漫画3").getBoundsInRoot()
        assertEquals(first.top.value, third.top.value, 1f)
        assertTrue(fourth.top > first.bottom)
    }
}
