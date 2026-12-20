package com.rchdliang.copymanga_neo.multiplatform.ui.search

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BookDetailAuthor
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BookDetailHeader
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class OriginalWorkUiTest {
    @Test fun discoveryCountStaysReadableNextToSortingInANarrowWindow() =
        runSkikoComposeUiTest(size = Size(288f, 220f)) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1.35f)) {
                    MaterialTheme { SearchResultsHeader(false, 218, false, {}, ordering = "-datetime_updated") }
                }
            }
            for (label in listOf("发现", "218 部", "更新时间", "热度")) {
                val layouts = mutableListOf<TextLayoutResult>()
                onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
                val layout = layouts.single()
                assertEquals(1, layout.lineCount, label)
                assertFalse(layout.isLineEllipsized(0), label)
                assertEquals(label.length, layout.getLineEnd(0, visibleEnd = true), label)
                assertTrue(layout.getBoundingBox(label.lastIndex).right <= layout.size.width + 1f, label)
            }
            val total = onNodeWithText("218 部", useUnmergedTree = true).getBoundsInRoot()
            val sort = onNodeWithText("更新时间", useUnmergedTree = true).getBoundsInRoot()
            assertTrue(sort.top >= total.bottom, "窄屏排序控件应换行")
        }

    @Test fun tagCountsUseTheTrailingEdgeOnBothTheFirstAndWrappedLine() =
        runSkikoComposeUiTest(size = Size(300f, 760f)) {
            val longName = "适合喜爱自然观察和田园生活的读者"
            setContent {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    MaterialTheme {
                        AllTagsScreen(listOf(ComicFilterOption("奇幻", "short", 31),
                            ComicFilterOption(longName, "long", 12345)), "short", {}, {})
                    }
                }
            }
            fun bounds(label: String) = onNodeWithText(label, useUnmergedTree = true).getBoundsInRoot()
            val shortName = bounds("奇幻")
            val shortCount = bounds("31 部")
            val longTitle = bounds(longName)
            val longCount = bounds("12345 部")
            assertTrue(shortCount.left > shortName.right)
            assertTrue(shortCount.top < shortName.bottom && shortCount.bottom > shortName.top)
            assertTrue(longCount.top >= longTitle.bottom)
            assertEquals(shortCount.right.value, longCount.right.value, 1f)
        }

    @Test fun originalWorkLinkUsesIdentifierWhileLegacyNameRemainsPlainText() = runSkikoComposeUiTest {
        var selected: ComicOriginalWork? = null
        setContent {
            MaterialTheme {
                BookDetailHeader("作品", null, listOf(BookDetailAuthor("作者")), "连载中", "2026-10-19",
                    originalWorks = listOf(ComicOriginalWork("Love Live!", "LoveLive"), ComicOriginalWork("旧名称")),
                    onOriginalWork = { selected = it })
            }
        }
        val text = onNodeWithText("原作：Love Live!、旧名称")
        val layouts = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        text.performTouchInput { click(layouts.single().getBoundingBox(5).center) }
        assertEquals(ComicOriginalWork("Love Live!", "LoveLive"), selected)
    }

    @Test fun originalListHasOwnHeaderAndRestoresScrollAfterOpeningComic() = runSkikoComposeUiTest(size = Size(640f, 640f)) {
        var detail by mutableStateOf(false)
        var backed = false
        val state = SearchUiState(compactLayout = true, total = 40,
            searchResults = (0..39).map { ComicSummary("漫画 $it", "book$it", null, null, null, null, null, null, null) })
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    val holder = rememberSaveableStateHolder()
                    if (detail) TextButton(onClick = { detail = false }) {
                        Text("返回列表", color = MaterialTheme.colorScheme.primary)
                    } else holder.SaveableStateProvider("original") {
                        OriginalWorkContent("Love Live!", "LoveLive", state,
                            { detail = true }, { backed = true }, {}, {}, {}, {})
                    }
                }
            }
        }
        onNodeWithText("Love Live!").assertIsDisplayed()
        onNodeWithText("40 部").assertIsDisplayed()
        onNodeWithText("搜索结果").assertDoesNotExist()
        onNodeWithText("搜索").assertDoesNotExist()
        onAllNodes(hasSetTextAction()).assertCountEquals(0)
        onNodeWithContentDescription("分享").assertDoesNotExist()
        onNodeWithContentDescription("返回").performClick()
        assertTrue(backed)
        onNode(hasScrollAction()).performScrollToNode(hasText("漫画 30"))
        val before = onNodeWithText("漫画 30").getUnclippedBoundsInRoot().top
        onNodeWithText("漫画 30").performClick()
        onNodeWithText("返回列表").performClick()
        onNodeWithText("漫画 30").assertIsDisplayed()
        assertEquals(before, onNodeWithText("漫画 30").getUnclippedBoundsInRoot().top)
    }
}
