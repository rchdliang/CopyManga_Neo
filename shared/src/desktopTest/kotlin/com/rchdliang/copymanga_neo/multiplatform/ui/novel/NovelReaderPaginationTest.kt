package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.rchdliang.copymanga_neo.domain.reading.NovelReaderDocument
import com.rchdliang.copymanga_neo.domain.reading.NovelReaderPage
import com.rchdliang.copymanga_neo.domain.reading.NovelTextDocument
import com.rchdliang.copymanga_neo.domain.reading.novelPageFor
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class NovelReaderPaginationTest {
    @Test fun leadingBlankAnchorPublishesItsPageAndPreservesIndentation() = runSkikoComposeUiTest {
        val lines = listOf("", "第一行", "　", "", "　有缩进", "最后一行", "")
        val document = NovelReaderDocument(NovelTextDocument(lines), emptyList())
        val anchor = NovelReaderLocation(line = 2)
        val published = mutableListOf<Int>()
        var pages = emptyList<NovelReaderPage>()
        var single = emptyList<NovelReaderPage>()
        setContent {
            val measurer = rememberTextMeasurer()
            val style = TextStyle(fontSize = 16.sp, lineHeight = 24.sp)
            LaunchedEffect(Unit) {
                // 只剩不足一行的高度时，空行会在下一页重试。
                pages = paginateNovel(document, measurer, style, 400, 30, 0,
                    frameBound = true, priority = { it.covers(document, anchor) }) { published += it.size }
                single = paginateNovel(document, measurer, style, 400, 500, 0)
            }
        }
        waitUntil { single.isNotEmpty() }
        assertEquals(listOf(1, 2), published)
        assertEquals(listOf("第一行", "　有缩进", "最后一行"), pages.map { it.blocks.single().text })
        assertEquals(1, novelPageFor(pages, 2, 0, ""))
        assertEquals(1, novelPageFor(pages, 3, 0, ""))
        assertEquals(2, novelPageFor(pages, 6, 0, ""))
        assertEquals(lines.drop(1), single.single().blocks.map { it.text })
    }
}
