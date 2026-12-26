package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.HapticSettings
import com.rchdliang.copymanga_neo.multiplatform.ui.profile.SettingsDestination
import com.rchdliang.copymanga_neo.multiplatform.ui.profile.SettingsPage
import com.rchdliang.copymanga_neo.multiplatform.ui.profile.SettingsUiState
import com.rchdliang.copymanga_neo.multiplatform.ui.profile.hapticSettingsSummary
import kotlin.test.*
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource
import androidx.compose.foundation.pager.PagerState
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalTestApi::class)
class AppHapticsTest {
    private val events = mutableListOf<HapticFeedbackType>()
    private val device = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            events += hapticFeedbackType
        }
    }

    @Test fun unclassifiedFeedbackIsSilent() {
        val h = AppHaptics(device, HapticSettings())
        h.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        h.performHapticFeedback(HapticFeedbackType.SegmentTick)
        assertTrue(events.isEmpty())
    }

    @Test fun sliderLimitsTicksAndResetsBetweenDrags() {
        val clock = TestTimeSource()
        val ticks = SliderTicks(device, clock)
        ticks.move(1, 1)
        ticks.move(1, 2)
        clock += 39.milliseconds
        ticks.move(2, 1)
        assertEquals(1, events.size)
        clock += 1.milliseconds
        ticks.move(1, 2)
        assertEquals(2, events.size)
        ticks.finish()
        ticks.move(2, 3)
        assertEquals(List(3) { HapticFeedbackType.SegmentFrequentTick }, events)
    }

    @Test fun onlyExplicitPagerSelectionTicks() = runSkikoComposeUiTest(size = Size(320f, 400f)) {
        lateinit var pager: PagerState
        lateinit var select: (Int) -> Unit
        val h = AppHaptics(device, HapticSettings(tabs = true))
        setContent {
            pager = rememberPagerState(initialPage = 1) { 4 }
            select = rememberPagerSelection(pager, onChange = h::tab)
            HorizontalPager(pager, Modifier.fillMaxSize()) { Spacer(Modifier.fillMaxSize()) }
        }
        runOnIdle { runBlocking { pager.scrollToPage(2) } }
        runOnIdle {
            assertTrue(events.isEmpty())
            select(3)
            assertEquals(listOf(HapticFeedbackType.SegmentTick), events)
        }
        mainClock.advanceTimeBy(1000)
        runOnIdle { select(3) }
        mainClock.advanceTimeBy(1000)
        runOnIdle { assertEquals(listOf(HapticFeedbackType.SegmentTick), events) }
    }

    @Test fun pagerTabSwipeTicksBeforeSettlingWithoutDuplicate() = runSkikoComposeUiTest(size = Size(320f, 400f)) {
        val h = AppHaptics(device, HapticSettings(tabs = true))
        setContent {
            val pager = rememberPagerState(initialPage = 0) { 2 }
            rememberPagerSelection(pager, onChange = h::tab)
            HorizontalPager(pager, Modifier.fillMaxSize().testTag("tab-pager")) { Spacer(Modifier.fillMaxSize()) }
        }
        runOnIdle { assertTrue(events.isEmpty()) }
        val pager = onNodeWithTag("tab-pager")
        pager.performTouchInput { down(Offset(width * .9f, centerY)) }
        mainClock.advanceTimeBy(48)
        pager.performTouchInput { moveTo(Offset(width * .1f, centerY), delayMillis = 100) }
        mainClock.advanceTimeBy(48)
        runOnIdle { assertEquals(listOf(HapticFeedbackType.SegmentTick), events) }
        pager.performTouchInput { up() }
        mainClock.advanceTimeBy(1000)
        runOnIdle { assertEquals(listOf(HapticFeedbackType.SegmentTick), events) }
    }

    @Test fun rapidTabClicksUseTheLastRequestedPage() = runSkikoComposeUiTest(size = Size(320f, 400f)) {
        lateinit var pager: PagerState
        lateinit var select: (Int) -> Unit
        val h = AppHaptics(device, HapticSettings(tabs = true))
        setContent {
            pager = rememberPagerState { 3 }
            select = rememberPagerSelection(pager, onChange = h::tab)
            HorizontalPager(pager, Modifier.fillMaxSize()) { Spacer(Modifier.fillMaxSize()) }
        }
        mainClock.autoAdvance = false
        runOnIdle {
            select(1)
            select(1)
            assertEquals(1, events.size, "same target before the first frame")
            select(0)
            assertEquals(2, events.size, "reverse before the first frame")
        }
        mainClock.advanceTimeBy(1000)
        runOnIdle {
            assertEquals(0, pager.settledPage)
            select(2)
        }
        mainClock.advanceTimeBy(48)
        runOnIdle {
            assertTrue(pager.isScrollInProgress)
            select(2)
            assertEquals(3, events.size)
            select(0)
            assertEquals(4, events.size)
        }
        mainClock.advanceTimeBy(1000)
        runOnIdle {
            assertEquals(0, pager.settledPage)
            assertEquals(4, events.size)
        }
    }

    @Test fun tabDragBackAndForthOnlyTicksOncePerGesture() = runSkikoComposeUiTest(size = Size(320f, 400f)) {
        lateinit var pager: PagerState
        val h = AppHaptics(device, HapticSettings(tabs = true))
        setContent {
            pager = rememberPagerState { 2 }
            rememberPagerSelection(pager, animated = false, onChange = h::tab)
            HorizontalPager(pager, Modifier.fillMaxSize().testTag("tabs")) { Spacer(Modifier.fillMaxSize()) }
        }
        val tabs = onNodeWithTag("tabs")
        repeat(2) { gesture ->
            tabs.performTouchInput { down(Offset(width * .95f, centerY)) }
            mainClock.advanceTimeBy(48)
            for (x in listOf(.1f, .9f, .1f, .9f)) {
                tabs.performTouchInput { moveTo(Offset(width * x, centerY), delayMillis = 100) }
                mainClock.advanceTimeBy(48)
                runOnIdle {
                    assertEquals(if (x < .5f) 1 else 0, pager.currentPage)
                    assertEquals(gesture + 1, events.size)
                }
            }
            tabs.performTouchInput { up() }
            mainClock.advanceTimeBy(1000)
            runOnIdle { assertEquals(0, pager.settledPage) }
        }
    }

    @Test fun clickDuringDragIgnoresPredictedTarget() = runSkikoComposeUiTest(size = Size(320f, 400f)) {
        lateinit var pager: PagerState
        lateinit var select: (Int) -> Unit
        val h = AppHaptics(device, HapticSettings(tabs = true))
        setContent {
            pager = rememberPagerState { 2 }
            select = rememberPagerSelection(pager, animated = false, onChange = h::tab)
            HorizontalPager(pager, Modifier.fillMaxSize().testTag("tabs")) { Spacer(Modifier.fillMaxSize()) }
        }
        val tabs = onNodeWithTag("tabs")
        tabs.performTouchInput { down(Offset(width * .9f, centerY)) }
        mainClock.advanceTimeBy(48)
        tabs.performTouchInput { moveTo(Offset(width * .55f, centerY), delayMillis = 100) }
        mainClock.advanceTimeBy(48)
        runOnIdle {
            assertEquals(0, pager.currentPage)
            assertEquals(1, pager.targetPage)
            assertTrue(events.isEmpty())
            select(1)
            assertEquals(1, events.size)
        }
        tabs.performTouchInput { up() }
        mainClock.advanceTimeBy(1000)
        runOnIdle {
            assertEquals(1, events.size)
            assertEquals(1, pager.settledPage)
        }
    }

    @Test fun galleryTicksOnlyAfterCompletedSelection() = runSkikoComposeUiTest(size = Size(320f, 400f)) {
        lateinit var pager: PagerState
        lateinit var select: (Int) -> Unit
        val h = AppHaptics(device, HapticSettings(novelPage = true))
        setContent {
            pager = rememberPagerState { 3 }
            select = rememberPagerSelection(pager, immediate = false, onChange = h::novelPage)
            HorizontalPager(pager, Modifier.fillMaxSize()) { Spacer(Modifier.fillMaxSize()) }
        }
        mainClock.autoAdvance = false
        runOnIdle {
            select(1)
            assertTrue(events.isEmpty())
        }
        mainClock.advanceTimeBy(48)
        runOnIdle {
            assertTrue(pager.isScrollInProgress)
            assertTrue(events.isEmpty())
        }
        mainClock.advanceTimeBy(1000)
        runOnIdle {
            assertEquals(1, pager.settledPage)
            assertEquals(listOf(HapticFeedbackType.SegmentTick), events)
        }
    }

    @Test fun masterAndIndividualChoicesAreIndependent() {
        val settings = HapticSettings(longPress = false, loading = false, novelPage = false,
            boundary = false, tabs = true, routes = false, buttons = true)
        fun exercise(h: AppHaptics) {
            h.performHapticFeedback(HapticFeedbackType.LongPress)
            h.loading()
            h.novelPage()
            h.route()
            h.boundary()
            h.comicPage()
            h.tab()
            h.button()
        }
        exercise(AppHaptics(device, settings.copy(enabled = false)))
        assertTrue(events.isEmpty())
        exercise(AppHaptics(device, settings))
        assertEquals(listOf(HapticFeedbackType.SegmentTick, HapticFeedbackType.SegmentTick,
            HapticFeedbackType.VirtualKey), events)
    }

    @Test fun restoredRouteIsSilentAndRouteChangeTakesPriorityOverTab() = runSkikoComposeUiTest {
        val h = AppHaptics(device, HapticSettings(tabs = true, routes = true))
        val entry = mutableStateOf<String?>(null)
        val tab = mutableStateOf("home")
        setContent {
            CompositionLocalProvider(LocalAppHaptics provides h) {
                NavigationHaptics(entry.value, tab.value)
            }
        }
        runOnIdle { entry.value = "restored" }
        runOnIdle {
            assertTrue(events.isEmpty())
            tab.value = "shelf"
        }
        runOnIdle {
            assertEquals(listOf(HapticFeedbackType.SegmentTick), events)
            tab.value = "home"
            entry.value = "detail"
        }
        runOnIdle {
            assertEquals(listOf(HapticFeedbackType.SegmentTick, HapticFeedbackType.SegmentTick), events)
        }
    }

    @Test fun settingsKeepIndividualChoicesWhenMasterSwitchChanges() = runSkikoComposeUiTest(size = Size(410f, 850f)) {
        val state = mutableStateOf(SettingsUiState(isLoading = false))
        setContent {
            SettingsPage(state = state.value, destination = SettingsDestination.HAPTICS, onNavigateBack = {},
                onHapticsChange = { state.value = state.value.copy(settings = state.value.settings.copy(haptics = it)) })
        }
        onNodeWithText("漫画翻页").performClick()
        onNodeWithText("启用触感反馈").performClick()
        onNodeWithText("小说翻页").assertIsNotEnabled()
        onNodeWithText("启用触感反馈").performClick()
        onNodeWithText("漫画翻页").assertIsOff()
        onNodeWithText("小说翻页").assertIsOn()
        onNodeWithText("按钮与开关").performScrollTo().assertIsOff()
    }

    @Test fun bottomOnlyOncePerDrag() = runSkikoComposeUiTest(size = Size(320f, 400f)) {
        val h = AppHaptics(device, HapticSettings())
        setContent {
            CompositionLocalProvider(LocalAppHaptics provides h) {
                MouseDragLazyColumn(Modifier.fillMaxSize().testTag("list")) {
                    items(6) { Spacer(Modifier.height(80.dp)) }
                }
            }
        }
        runOnIdle { assertTrue(events.isEmpty()) }
        val list = onNodeWithTag("list")
        list.performTouchInput { down(Offset(centerX, height * .9f)) }
        mainClock.advanceTimeBy(48)
        for (fraction in listOf(.6f, .4f, .1f)) {
            list.performTouchInput { moveTo(Offset(centerX, height * fraction), delayMillis = 60) }
            mainClock.advanceTimeBy(48)
        }
        list.performTouchInput { up() }
        runOnIdle { assertEquals(listOf(HapticFeedbackType.GestureThresholdActivate), events) }
    }

    @Test fun readerSwipeTicksOnlyAfterChangingPage() = runSkikoComposeUiTest(size = Size(320f, 400f)) {
        val h = AppHaptics(device, HapticSettings())
        setContent {
            val pager = rememberPagerState(initialPage = 1) { 4 }
            CompositionLocalProvider(LocalAppHaptics provides h) {
                ReaderSwipeHaptics(pager, h::novelPage)
                HorizontalPager(pager, Modifier.fillMaxSize().testTag("pager")) { Spacer(Modifier.fillMaxSize()) }
            }
        }
        runOnIdle { assertTrue(events.isEmpty()) }
        val pager = onNodeWithTag("pager")
        pager.performTouchInput { down(Offset(width * .9f, centerY)) }
        mainClock.advanceTimeBy(48)
        pager.performTouchInput { moveTo(Offset(width * .15f, centerY), delayMillis = 100) }
        mainClock.advanceTimeBy(48)
        pager.performTouchInput { up() }
        mainClock.advanceTimeBy(1000)
        runOnIdle { assertEquals(listOf(HapticFeedbackType.SegmentTick), events) }
    }

    @Test fun hapticSummaryReflectsMasterAndSelectedSubOptions() {
        assertEquals("已关闭", hapticSettingsSummary(HapticSettings(enabled = false)))
        assertEquals(
            "已开启（未勾选具体场景）",
            hapticSettingsSummary(
                HapticSettings(
                    enabled = true, boundary = false, comicPage = false, novelPage = false,
                    tabs = false, routes = false, loading = false, slider = false,
                    longPress = false, buttons = false
                )
            )
        )
        assertEquals(
            "长按、按钮与开关",
            hapticSettingsSummary(
                HapticSettings(
                    enabled = true, boundary = false, comicPage = false, novelPage = false,
                    tabs = false, routes = false, loading = false, slider = false,
                    longPress = true, buttons = true
                )
            )
        )
        assertEquals("翻页、滚动触底、进度条等", hapticSettingsSummary(HapticSettings()))
    }
}
