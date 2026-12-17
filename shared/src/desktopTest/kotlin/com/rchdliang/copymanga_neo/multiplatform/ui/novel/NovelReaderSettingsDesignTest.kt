package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.rchdliang.copymanga_neo.domain.model.NovelReaderPreferences
import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import com.rchdliang.copymanga_neo.domain.reading.NovelTextDocument
import com.rchdliang.copymanga_neo.multiplatform.platform.DesktopPlatformHost
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalUiPlatform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class NovelReaderSettingsDesignTest {
    @Test fun resizingPinnedSampleKeepsSlidersStillInTallWindow() = checkPinnedSample(980f)

    @Test fun resizingPinnedSampleKeepsScrolledSlidersStill() = checkPinnedSample(580f)

    private fun checkPinnedSample(height: Float) =
        runSkikoComposeUiTest(size = Size(412f, height)) {
            var settings by mutableStateOf(NovelReaderPreferences())
            setContent {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    MaterialTheme { Column(Modifier.fillMaxSize()) {
                        NovelReaderSettings(settings) { settings = it }
                    } }
                }
            }
            fun bounds(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            fun adjust(label: String, value: Float) {
                onNodeWithTag("slider-$label").performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(value)) }
            }
            val sample = bounds("page-sample")
            val slider = bounds("slider-字号")
            assertTrue(onNodeWithText("文字").fetchSemanticsNode().boundsInRoot.top > sample.bottom)
            adjust("字号", 36f)
            assertTrue(bounds("page-sample").height > sample.height)
            assertEquals(slider, bounds("slider-字号"))
            adjust("字号", 12f)
            assertTrue(bounds("page-sample").height < sample.height)
            assertEquals(slider, bounds("slider-字号"))
            adjust("字号", 36f)
            val list = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            list.performTouchInput { swipeUp() }
            val spacing = bounds("slider-段间距")
            assertTrue(!spacing.isEmpty)
            adjust("行距", 2.4f)
            adjust("段间距", 24f)
            assertEquals(spacing, bounds("slider-段间距"))
            list.performScrollToIndex(0)
            assertTrue(onNodeWithText("文字").fetchSemanticsNode().boundsInRoot.top > bounds("page-sample").bottom)
        }

    @Test fun draftCommitsOnlyOnCloseAndKeepsTheSourceCharacter() = runSkikoComposeUiTest(size = Size(480f, 940f)) {
        val host = DesktopPlatformHost()
        val source = NovelTextDocument(List(200) { "阅读位置-$it" })
        val volume = previewNovelVolume().copy(document = source, sections = emptyList())
        val record = LocalReadingRecord("owner", "novel", volume.book.path, volume.volume.id, volume.volume.name,
            line = 167, character = 2)
        val reports = mutableListOf<NovelReaderLocation>()
        val commits = mutableListOf<NovelReaderPreferences>()
        var settings by mutableStateOf(NovelReaderPreferences(mode = "PAGED"))
        setContent {
            CompositionLocalProvider(LocalUiPlatform provides host, LocalNovelReaderPlatform provides host) {
                MaterialTheme {
                    NovelReaderContent(
                        NovelReaderState(reader = volume), settings, initialPosition = record, initiallyShowControls = true,
                        actions = NovelReaderActions(
                            position = { reports += it }, preferences = { commits += it; settings = it }
                        )
                    )
                }
            }
        }
        fun setSize(value: Float) = onNodeWithTag("slider-字号")
            .performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(value)) }
        fun waitForAnchor() = waitUntil(timeoutMillis = 10_000) {
            reports.lastOrNull()?.let { it.line == 167 && it.character == 2 } == true
        }
        waitForAnchor()
        onNodeWithText("设置").performClick()
        setSize(27f)
        setSize(36f)
        onNodeWithTag("sample-next").assertIsDisplayed()
        onNodeWithText("阅读").performClick()
        onNodeWithTag("screen-on").performClick()
        onNodeWithText("排版").performClick()
        onNodeWithText("36 sp").assertExists()
        runOnIdle {
            assertTrue(commits.isEmpty())
            reports.clear()
        }
        onNodeWithContentDescription("关闭").performClick()
        waitForAnchor()
        runOnIdle { assertEquals(listOf(settings.copy(fontSize = 36f, keepScreenOn = false)), commits) }
        onRoot().performTouchInput { click(center) }
        onNodeWithText("设置").performClick()
        setSize(22f)
        setSize(36f)
        onNodeWithContentDescription("关闭").performClick()
        runOnIdle { assertEquals(1, commits.size) }
    }

    @Test fun togglingModesPreservesTheSelectedLayoutAndUsesOneSwitch() = runSkikoComposeUiTest(size = Size(412f, 860f)) {
        var settings by mutableStateOf(NovelReaderPreferences())
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme { Column(Modifier.fillMaxSize()) {
                    NovelReaderSettings(settings) { settings = it }
                } }
            }
        }
        onNodeWithTag("sample-chapter").assertDoesNotExist()
        onNodeWithTag("sample-text").assertTextContains("\n", substring = true)
        onNodeWithTag("sample-next").assertIsDisplayed()
        onNodeWithTag("slider-字号").performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(22f)) }
        onNodeWithText("22 sp").assertExists()
        onNodeWithText("阅读").performClick()
        val mode = onNodeWithTag("row-mode")
        val layout = onNodeWithTag("row-layout").assertIsNotEnabled()
        mode.performClick()
        onNodeWithTag("choice-mode-左右翻页").performClick()
        layout.assertIsEnabled().performClick()
        onNodeWithTag("choice-layout-双页").performClick()
        mode.performClick()
        onNodeWithTag("choice-mode-上下滚动").performClick()
        layout.assertIsNotEnabled()
        onNodeWithTag("screen-on").assertIsOn().performClick().assertIsOff()
        runOnIdle {
            assertEquals("DOUBLE", settings.columns)
            assertEquals("SCROLL", settings.mode)
            assertEquals(22f, settings.fontSize)
        }
    }
}
