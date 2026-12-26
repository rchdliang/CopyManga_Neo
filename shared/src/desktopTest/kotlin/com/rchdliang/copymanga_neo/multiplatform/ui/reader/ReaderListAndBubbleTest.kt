package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.rchdliang.copymanga_neo.multiplatform.app.appHaptics
import com.rchdliang.copymanga_neo.domain.model.HapticSettings
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import com.rchdliang.copymanga_neo.domain.model.ReaderBookmark

@OptIn(ExperimentalTestApi::class)
class ReaderListAndBubbleTest {
    @Test fun bookmarkRowsKeepOriginalTargetsAcrossRepeatedChapterTitlesAndGroups() =
        runSkikoComposeUiTest(size = Size(430f, 880f)) {
            val first = ReaderBookmark("book", "a", "同名章", "main", 6, 5, .125)
            val marks = listOf(first, first.copy(page = 7, createdAt = 5), first.copy(page = 17, createdAt = 4),
                first.copy(chapterUuid = "b", createdAt = 3, fraction = .75), first.copy(page = 2, createdAt = 2),
                first.copy(group = "extra", createdAt = 1))
            val pages = listOf(6, 7).map { ReaderPageEntry("a:$it", "a", "同名章", "image", it, 24) }
            val spread = ReaderSpread(listOf(0, 1))
            val visible = requireNotNull(spread.displayedPosition(pages, spread.key(pages), spread.key(pages), 1))
            val chosen = mutableListOf<ReaderBookmark>()
            setContent { MaterialTheme { ReaderBookmarksDialog(marks, { chosen += it }, {}, { visible.containsBookmark(it, "main") }) } }
            onAllNodesWithText("同名章").assertCountEquals(4)
            onAllNodesWithText("第 7 页")[0].assertIsSelected()
            onAllNodesWithText("第 7 页")[1].assertIsNotSelected()
            onAllNodesWithText("第 7 页")[2].assertIsNotSelected()
            onNodeWithText("第 8 页").assertIsSelected()
            onNodeWithText("第 18 页").assertIsNotSelected()
            fun pick(page: String, occurrence: Int = 0) = onAllNodesWithText(page)[occurrence].performClick()
            pick("第 7 页"); pick("第 8 页"); pick("第 18 页"); pick("第 7 页", 1); pick("第 3 页"); pick("第 7 页", 2)
            runOnIdle { assertEquals(marks, chosen) }
        }

    @Test fun pageSliderRespectsLiveHapticsSetting() = runSkikoComposeUiTest(size = Size(412f, 160f)) {
        var enabled by mutableStateOf(true)
        var value by mutableFloatStateOf(0f)
        val events = mutableListOf<HapticFeedbackType>()
        val device = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                events += hapticFeedbackType
            }
        }
        setContent {
            CompositionLocalProvider(LocalHapticFeedback provides device) {
                CompositionLocalProvider(LocalHapticFeedback provides appHaptics(HapticSettings(slider = enabled))) {
                    ReaderPageSlider(value, 24, "", onChange = { value = it }, onFinished = {})
                }
            }
        }
        val slider = onNodeWithTag("reader-page-slider")
        fun drag(from: Float, to: Float) {
            slider.performTouchInput { down(Offset(width * from, centerY)) }
            mainClock.advanceTimeBy(48)
            slider.performTouchInput { moveTo(Offset(width * to, centerY), delayMillis = 50) }
            mainClock.advanceTimeBy(48)
            slider.performTouchInput { up() }
            mainClock.advanceTimeBy(48)
        }
        drag(.1f, .8f)
        runOnIdle {
            assertTrue(value > 12, "Forward drag ended at $value")
            assertTrue(HapticFeedbackType.SegmentFrequentTick in events)
            events.clear()
            enabled = false
        }
        drag(.8f, .1f)
        runOnIdle {
            assertTrue(value < 12, "Reverse drag ended at $value")
            assertTrue(events.isEmpty())
        }
    }

    @Test fun pageBubbleTracksTheDragAndReleasesExactlyOnce() = runSkikoComposeUiTest(size = Size(412f, 600f)) {
        var value by mutableFloatStateOf(0f)
        var commits = 0
        setContent { MaterialTheme { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            ReaderPageSlider(value, 24, if (value >= 12) "17–18" else "2–3", Modifier.fillMaxWidth(),
                onChange = { value = it }, onFinished = { commits++ })
        } } }
        val slider = onNodeWithTag("reader-page-slider")
        val thumb = onNodeWithTag("reader-page-thumb", useUnmergedTree = true)
        val bubble = onNodeWithTag("reader-page-bubble")
        bubble.assertDoesNotExist()
        slider.performTouchInput { down(Offset(width * .1f, centerY)) }
        mainClock.advanceTimeBy(48)
        bubble.assertDoesNotExist()
        slider.performTouchInput { moveTo(Offset(width * .25f, centerY), delayMillis = 50) }
        mainClock.advanceTimeBy(48)
        bubble.assertIsDisplayed().assertTextEquals("第 2–3 页")
        val first = bubble.fetchSemanticsNode().boundsInWindow.center.x
        assertEquals(thumb.fetchSemanticsNode().boundsInWindow.center.x, first, 1f)
        slider.performTouchInput { moveTo(Offset(width * .8f, centerY), delayMillis = 50) }
        mainClock.advanceTimeBy(48)
        bubble.assertIsDisplayed().assertTextEquals("第 17–18 页")
        val right = bubble.fetchSemanticsNode().boundsInWindow.center.x
        assertEquals(thumb.fetchSemanticsNode().boundsInWindow.center.x, right, 1f)
        assertTrue(right > first)
        runOnIdle { assertEquals(0, commits) }
        slider.performTouchInput { up() }
        mainClock.advanceTimeBy(48)
        bubble.assertDoesNotExist()
        runOnIdle { assertEquals(1, commits) }
    }
}
