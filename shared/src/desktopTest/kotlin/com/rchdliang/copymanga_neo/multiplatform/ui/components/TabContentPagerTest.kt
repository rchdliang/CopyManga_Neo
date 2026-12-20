package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import com.rchdliang.copymanga_neo.domain.model.NovelReaderPreferences
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoItem
import com.rchdliang.copymanga_neo.domain.model.ReaderToolsSettings
import com.rchdliang.copymanga_neo.multiplatform.ui.library.LocalLibraryContent
import com.rchdliang.copymanga_neo.multiplatform.ui.library.LocalLibraryState
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.NovelReaderSettings
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.ReaderInfoEditor
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.ReaderBatteryStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TabContentPagerTest {
    private fun bothThemes(test: ComposeUiTest.(ColorScheme) -> Unit) {
        for (colors in listOf(lightColorScheme(), darkColorScheme())) {
            runSkikoComposeUiTest(size = Size(412f, 860f)) { test(colors) }
        }
    }

    private fun ComposeUiTest.screen(colors: ColorScheme, content: @Composable () -> Unit) {
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme(colorScheme = colors, content = content)
            }
        }
    }

    private fun ComposeUiTest.checkCurrent(label: String, primary: Color) {
        onNode(hasText(label) and isSelected()).assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        onNode(hasText(label) and hasAnyAncestor(isSelectable()), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        assertEquals(primary, layouts.single().layoutInput.style.color)
    }

    @Test fun librarySwipesFromEmptyPagesAndSupportsMouseDrag() = bothThemes { colors ->
        screen(colors) { LocalLibraryContent(LocalLibraryState(owner = "guest")) }
        checkCurrent("历史", colors.primary)
        onRoot().performTouchInput { swipeLeft() }
        checkCurrent("书签", colors.primary)
        onNodeWithText("把喜欢的地方留在这里").assertIsDisplayed()
        onRoot().performMouseInput {
            moveTo(Offset(32f, 380f)); press()
            moveBy(Offset(150f, 0f)); moveBy(Offset(150f, 0f)); release()
        }
        checkCurrent("历史", colors.primary)
        onNodeWithText("从下一次阅读开始").assertIsDisplayed()
    }

    @Test fun novelSettingsSwipeBothWaysAndFontSliderKeepsItsPage() = bothThemes { colors ->
        var preferences by mutableStateOf(NovelReaderPreferences())
        screen(colors) { Column(Modifier.fillMaxSize()) { NovelReaderSettings(preferences) { preferences = it } } }
        onNodeWithTag("page-sample").performTouchInput { swipeLeft() }
        checkCurrent("阅读", colors.primary)
        onNodeWithTag("row-mode").assertIsDisplayed()
        onNodeWithTag("page-sample").performTouchInput { swipeRight() }
        checkCurrent("排版", colors.primary)
        onNodeWithTag("slider-字号").performTouchInput {
            swipe(Offset(width * .32f, centerY), Offset(width * .10f, centerY), durationMillis = 300)
        }
        checkCurrent("排版", colors.primary)
        assertTrue(preferences.fontSize < 18f)
    }

    @Test fun comicInfoSwipesBetweenItemsAndSliderOnlyChangesItsItem() = bothThemes { colors ->
        var tools by mutableStateOf(ReaderToolsSettings())
        screen(colors) { ReaderInfoEditor("章节", "7 / 24", "09:41", ReaderBatteryStatus(85), tools.readingInfo) {
            tools = tools.copy(readingInfo = it)
        } }
        onNodeWithText("7 / 24").performClick()
        checkCurrent("页码", colors.primary)
        val position = onNodeWithTag("reader-menu-显示位置")
        for (label in listOf("章节名", "电量", "时间")) {
            position.performTouchInput { swipeRight() }
            checkCurrent(label, colors.primary)
        }
        position.performTouchInput { swipeLeft() }
        checkCurrent("电量", colors.primary)
        onNodeWithTag("reader-slider-文字颜色").performTouchInput {
            swipe(Offset(width * .90f, centerY), Offset(width * .20f, centerY), durationMillis = 300)
        }
        checkCurrent("电量", colors.primary)
        onNodeWithText("7 / 24").performClick()
        checkCurrent("页码", colors.primary)
        onNodeWithText("完成").performClick()
        assertTrue(tools.readingInfo[ReaderInfoItem.BATTERY].resolvedGray < 128)
        assertEquals(255, tools.readingInfo[ReaderInfoItem.CHAPTER].resolvedGray)
    }
}
