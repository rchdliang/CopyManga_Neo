package com.rchdliang.copymanga_neo.multiplatform.ui.downloads

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.DownloadedComicInfo
import com.rchdliang.copymanga_neo.multiplatform.app.MainNavigationShell
import com.rchdliang.copymanga_neo.multiplatform.app.MainTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DownloadsSelectionLayoutTest {
    @Test fun downloadedBooksFitTwoOrThreeColumnsOnPhones() = runSkikoComposeUiTest(size = Size(402f, 874f)) {
        val books = List(4) { index ->
            DownloadedBookItem.Comic(DownloadedComicInfo("book-$index", "漫画 $index", null, "", "", null, null, null, 1, 1, 0))
        }
        var width by mutableStateOf(375.dp)
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme {
                    Box(Modifier.width(width)) {
                        DownloadsContent(
                            uiState = DownloadsUiState(isLoading = false, downloadedBooks = books),
                            onComicClick = {}, onExitSelectionMode = {}, onSelectAll = {},
                            onInvertSelection = {}, onPause = {}, onResume = {}, onCancel = {},
                            onToggleSelection = {}, onEnterSelectionMode = {}, onDeleteSelected = {}
                        )
                    }
                }
            }
        }
        fun assertColumns(count: Int) {
            val bounds = (0..count).map { onNodeWithText("漫画 $it").getBoundsInRoot() }
            assertTrue(bounds.take(count).all { it.top in (bounds.first().top - 2.dp)..(bounds.first().top + 2.dp) })
            assertTrue(bounds.last().top > bounds.first().top)
            assertEquals(bounds.first().left, bounds.last().left)
        }
        assertColumns(2)
        runOnIdle { width = 402.dp }
        assertColumns(3)
    }

    @Test fun loadingAndReadErrorsHaveDistinctPageStates() = runSkikoComposeUiTest(size = Size(402f, 874f)) {
        var state by mutableStateOf(DownloadsUiState())
        var retries = 0
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme {
                    DownloadsContent(
                        uiState = state, onComicClick = {}, onExitSelectionMode = {}, onSelectAll = {},
                        onInvertSelection = {}, onPause = {}, onResume = {}, onCancel = {},
                        onToggleSelection = {}, onEnterSelectionMode = {}, onDeleteSelected = {},
                        onReload = { retries++; state = DownloadsUiState() }
                    )
                }
            }
        }
        val loading = SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate)
        onNode(loading).assertIsDisplayed()
        onNodeWithText("还没有下载的作品").assertDoesNotExist()

        val book = DownloadedComicInfo("book", "已下载的漫画", null, "", "", null, null, null, 1, 1, 0)
        runOnIdle { state = state.copy(downloadedBooks = listOf(DownloadedBookItem.Comic(book))) }
        onNodeWithText(book.name).assertIsDisplayed()
        onNode(loading).assertIsDisplayed()

        runOnIdle { state = state.copy(loadError = "无法读取本地目录") }
        onNodeWithText("下载记录读取失败").assertIsDisplayed()
        onNodeWithText("无法读取本地目录").assertIsDisplayed()
        onNodeWithText(book.name).assertDoesNotExist()
        onNode(loading).assertDoesNotExist()
        onNodeWithText("重新读取").performClick()
        onNode(loading).assertIsDisplayed()
        runOnIdle { assertEquals(1, retries); state = state.copy(isLoading = false) }
        onNodeWithText("还没有下载的作品").assertIsDisplayed()
        onNode(loading).assertDoesNotExist()
    }

    @Test fun selectionControlsStayVisibleWithAScrolledGridAndBottomSafeArea() =
        runSkikoComposeUiTest(size = Size(402f, 874f)) {
            val books = List(40) { index ->
                DownloadedBookItem.Comic(DownloadedComicInfo(
                    pathWord = "comic-$index", name = "漫画 $index", cover = null,
                    authorNames = "", statusDisplay = "", lastUpdate = null, lastChapterName = null,
                    brief = null, totalChapters = 1, downloadedChapters = 1, downloadAt = 0
                ))
            }
            var shelf by mutableStateOf(DownloadsUiState(isLoading = false, downloadedBooks = books))
            var bottom by mutableStateOf(0.dp)
            setContent {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    MaterialTheme {
                        val insets = WindowInsets(bottom = bottom)
                        MainNavigationShell(MainTab.DOWNLOADS, {}, false, null, 0, insets) {
                            Box(Modifier.fillMaxSize().windowInsetsPadding(insets)) {
                                DownloadsContent(
                                    uiState = shelf, onComicClick = {}, onExitSelectionMode = {},
                                    onSelectAll = {}, onInvertSelection = {}, onPause = {}, onResume = {},
                                    onCancel = {}, onToggleSelection = {}, onDeleteSelected = {},
                                    onEnterSelectionMode = { shelf = shelf.copy(isSelectionMode = true, selectedKeys = setOf(it)) }
                                )
                            }
                        }
                    }
                }
            }
            val grid = onNode(hasScrollToIndexAction())
            grid.performScrollToIndex(21)
            onNodeWithText("漫画 21").performTouchInput { longClick() }
            val selectAll = onNodeWithContentDescription("全选")
            selectAll.assertIsDisplayed()
            grid.performScrollToIndex(35)
            assertEquals(selectAll.getUnclippedBoundsInRoot(), selectAll.getBoundsInRoot())
            val delete = onNodeWithText("删除 1 部")
            val initialBottom = delete.getBoundsInRoot().bottom
            runOnIdle { bottom = 34.dp }
            assertEquals(initialBottom - 34.dp, delete.getBoundsInRoot().bottom)
        }
}
