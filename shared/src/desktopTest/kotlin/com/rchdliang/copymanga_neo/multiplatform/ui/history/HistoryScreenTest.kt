package com.rchdliang.copymanga_neo.multiplatform.ui.history

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.rchdliang.copymanga_neo.domain.model.BrowseHistoryItem
import com.rchdliang.copymanga_neo.domain.model.BrowseHistoryKind
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class HistoryScreenTest {
    @Test fun swipingAndTappingTabsPreserveTheListAndTargetTheVisibleHistory() = runSkikoComposeUiTest(size = Size(360f, 640f)) {
        val novel = BrowseHistoryItem(null, "示例小说", "novel-path", null, emptyList(),
            "vol-1", "第一卷", "vol-3", "第三卷")
        val comics = List(35) { novel.copy(id = it.toLong(), name = "漫画 $it", pathWord = "comic-$it") }
        val lists = mapOf(BrowseHistoryKind.COMIC to HistoryListState(comics, total = 83),
            BrowseHistoryKind.NOVEL to HistoryListState(listOf(novel), total = 7))
        var opened: String? = null
        setContent {
            var confirm by remember { mutableStateOf<BrowseHistoryKind?>(null) }
            MaterialTheme {
                HistoryContent(
                    HistoryUiState(isCheckingLogin = false, isLoggedIn = true, lists = lists, pendingClear = confirm),
                    onNavigateBack = {}, onComicClick = { error("Opened comic") }, onNovelClick = { opened = it },
                    onLoginClick = {}, onRefresh = {}, onLoadMore = {},
                    onRequestClear = { confirm = it }, onDismissClear = { confirm = null }, onConfirmClear = {}
                )
            }
        }
        onNode(hasText("漫画") and hasText("83")).assertIsSelected()
        onNode(hasText("小说") and hasText("7")).assertIsNotSelected()
        val grid = onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        grid.performScrollToIndex(20)
        val bounds = onNodeWithText("漫画 20").fetchSemanticsNode().boundsInRoot
        grid.performTouchInput { swipeLeft() }
        onNodeWithText("小说").assertIsSelected()
        onNodeWithText("上次读到：第一卷").assertIsDisplayed()
        onNodeWithText("最新分卷：第三卷").assertIsDisplayed()
        onNodeWithText("示例小说").performClick()
        assertEquals("novel-path", opened)
        onNodeWithText("漫画").performClick()
        onNodeWithText("漫画").assertIsSelected()
        assertEquals(bounds, onNodeWithText("漫画 20").fetchSemanticsNode().boundsInRoot)
        onNodeWithText("小说").performClick()
        onNodeWithContentDescription("清空小说浏览记录").performClick()
        onNodeWithText("将清空当前账号的全部云端小说浏览记录，此操作无法撤销。").assertExists()
    }
}
