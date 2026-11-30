package com.rchdliang.copymanga_neo.multiplatform.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class LocalLibraryLayoutTest {
    @Test fun onlyHistoryUsesTwoColumnsWhenBothCardsFit() = runSkikoComposeUiTest(size = Size(960f, 820f)) {
        var width by mutableStateOf(920.dp)
        val records = listOf("海风来信", "灯塔以北").mapIndexed { i, name ->
            LocalReadingRecord("guest", "comic", "book-$i", "chapter", "第 1 话", title = name)
        }
        var opened: LocalReadingRecord? = null
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme {
                    Box(Modifier.width(width)) {
                        LocalLibraryContent(LocalLibraryState("guest", records, records), onOpen = { opened = it })
                    }
                }
            }
        }
        fun bounds(i: Int) = onNodeWithText(records[i].title).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(bounds(0).top, bounds(1).top)
        assertTrue(bounds(1).left >= bounds(0).right)
        onNodeWithText("灯塔以北").performClick()
        runOnIdle { assertEquals(records[1], opened) }
        onNodeWithText("我的书签", substring = true).performClick()
        assertTrue(bounds(1).top >= bounds(0).bottom)
        onNodeWithText("阅读历史", substring = true).performClick()
        runOnIdle { width = 412.dp }
        assertTrue(bounds(1).top >= bounds(0).bottom)
    }
}
