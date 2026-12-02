package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ReaderCatalogDialogTest {
    private val chapters = (1..140).map { ReaderChapterLink("id-$it", "第 ${it} 话") }

    @Test fun locatesCurrentChapterWhenTheFullCatalogReplacesDownloads() =
        runSkikoComposeUiTest(size = Size(390f, 720f)) {
            val current = chapters[119]
            var catalog by mutableStateOf(ReaderCatalogUiState(loading = true))
            var chosen: String? = null
            setContent { MaterialTheme { ReaderCatalogDialog(catalog, current.uuid, { chosen = it }, {}, {}) } }

            runOnIdle {
                catalog = ReaderCatalogUiState(listOf(chapters.first(), current), loading = true, downloadedOnly = true)
            }
            onNodeWithText("已下载章节").assertDoesNotExist()
            onNodeWithText(current.name).assertIsDisplayed().assertIsSelected()

            runOnIdle { catalog = ReaderCatalogUiState(chapters) }
            onNodeWithText("已下载章节").assertDoesNotExist()
            onNodeWithText("正在阅读").assertDoesNotExist()
            onNodeWithText(chapters[118].name).assertIsNotSelected()
            onNodeWithText(current.name).assertIsDisplayed().assertIsSelected().performClick()
            runOnIdle { assertEquals(current.uuid, chosen) }
        }

    @Test fun missingOfflineChapterDoesNotPullTheUserAwayAfterBrowsing() =
        runSkikoComposeUiTest(size = Size(390f, 720f)) {
            val current = chapters[119]
            var catalog by mutableStateOf(ReaderCatalogUiState(chapters.take(45), loading = true, downloadedOnly = true))
            setContent { MaterialTheme { ReaderCatalogDialog(catalog, current.uuid, {}, {}, {}) } }
            onNodeWithText("正在阅读").assertDoesNotExist()
            val list = onNode(hasScrollToIndexAction())
            list.performScrollToIndex(25)
            onNodeWithText(chapters[25].name).assertIsDisplayed()

            runOnIdle { catalog = ReaderCatalogUiState(chapters) }
            onNodeWithText(chapters[25].name).assertIsDisplayed()
            onNodeWithText(current.name).assertDoesNotExist()
        }
}
