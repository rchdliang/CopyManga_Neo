package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class NovelReaderBookmarksUiTest {
    @Test fun adjacentVolumesShareAHeadingAndActionsUseTheExactPosition() = runSkikoComposeUiTest(size = Size(412f, 820f)) {
        val volume = previewNovelVolume()
        val text = LocalReadingRecord("preview", "novel", volume.book.path, volume.volume.id, volume.volume.name,
            line = 2, character = 3, fraction = .15)
        val illustration = text.copy(section = "image-2", line = 4, fraction = .3)
        val nextVolume = text.copy(chapter = "vol-2", name = "第二卷", line = 17, character = 5)
        val later = text.copy(line = 5)
        val records = mutableStateListOf(text, illustration, nextVolume, later)
        val opened = mutableListOf<LocalReadingRecord>()
        val removed = mutableListOf<LocalReadingRecord>()

        setContent {
            MaterialTheme {
                Column(Modifier.fillMaxSize()) {
                    NovelReaderBookmarks(records, volume, onOpen = { opened += it }, onDelete = { removed += it; records.remove(it) })
                }
            }
        }

        val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        onAllNodes(hasText(volume.volume.name) and heading).assertCountEquals(2)
        onNode(hasText("第二卷") and heading).assertIsDisplayed()
        onNodeWithText(volume.document.lines[text.line].take(80), substring = true).assertExists()
        onNodeWithText("点击回到这卷继续阅读").assertDoesNotExist()
        val titles = listOf("第 3 行", "插图02", "第 18 行", "第 6 行")
        val rows = titles.map { onNode(hasText(it) and hasClickAction()) }
        val tops = rows.map { it.getUnclippedBoundsInRoot().top }
        assertEquals(tops.sorted(), tops)
        rows.forEach { it.performClick() }
        runOnIdle { assertEquals(listOf(text, illustration, nextVolume, later), opened) }

        val deleteImage = onNode(hasContentDescription("删除这条书签") and hasAnyAncestor(hasText("插图02")))
        deleteImage.performClick()
        onNodeWithText("取消").performClick()
        runOnIdle { assertEquals(emptyList(), removed) }
        deleteImage.performClick()
        onNodeWithText("删除").performClick()
        onNodeWithText("插图02").assertDoesNotExist()
        runOnIdle {
            assertEquals(listOf(illustration), removed)
            assertEquals(listOf(text, nextVolume, later), records.toList())
            assertEquals(4, opened.size)
            records.clear()
        }
        onNodeWithText("还没有书签").assertIsDisplayed()
    }
}
