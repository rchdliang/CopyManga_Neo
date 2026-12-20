package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.v2.runInternalSkikoComposeUiTest
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import androidx.compose.runtime.mutableStateOf
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoItem
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoPosition
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoSettings
import com.rchdliang.copymanga_neo.multiplatform.platform.DesktopPlatformHost
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalUiPlatform
import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiPlatform
import com.rchdliang.copymanga_neo.domain.model.ReaderToolsSettings
import kotlinx.serialization.json.Json

@OptIn(ExperimentalTestApi::class)
class ReaderInlineDesignUiTest {
    @Test fun displayNarrow() = runSkikoComposeUiTest(size = Size(390f, 800f)) {
        setContent { ReaderInlineDesignContent(false) }
        onNodeWithTag("reader-menu-页面布局").performClick()
        onNodeWithTag("reader-option-页面布局-单页").performClick()
        onNode(hasTestTag("reader-menu-页面布局") and hasText("单页")).assertExists()
        onNodeWithText("显示设置").assertExists()
        capture("display-narrow")
        onNodeWithTag("reader-menu-屏幕方向").performClick()
        onNodeWithTag("reader-option-屏幕方向-横屏").performClick()
        onNodeWithText("横屏").assertExists()
    }
    @Test fun displayWideDark() = runSkikoComposeUiTest(size = Size(560f, 800f)) {
        setContent { ReaderInlineDesignContent(false, true) }
        for (label in listOf("页面布局", "阅读方向", "屏幕方向", "页面缩放")) {
            onNodeWithTag("reader-menu-$label").assertIsDisplayed()
        }
        capture("display-wide-dark")
    }
    @Test fun qualityNarrow() = runSkikoComposeUiTest(size = Size(390f, 800f)) {
        setContent { ReaderInlineDesignContent(true) }
        onNodeWithTag("reader-restore-RESTORE").performScrollTo().performClick().assertIsOn()
        onNodeWithText("画质增强").assertExists(); capture("quality-narrow")
    }
    @Test fun qualityWideDark() = runSkikoComposeUiTest(size = Size(560f, 800f)) {
        setContent { ReaderInlineDesignContent(true, true) }; capture("quality-wide-dark")
    }
    @Test fun cancellingANarrowDisplayMenuKeepsTheChoice() = runSkikoComposeUiTest(size = Size(260f,600f)) {
        val selected = mutableStateOf("单页")
        var changes = 0
        setContent { MaterialTheme { Box(Modifier.width(180.dp)) {
            ReaderDisplayChoice(Icons.Outlined.ViewWeek, "页面布局", selected.value, listOf("单页", "双页", "自动"), { it }) {
                selected.value = it; changes++
            }
        } } }
        val trigger = onNodeWithTag("reader-menu-页面布局")
        trigger.performClick()
        onNodeWithTag("reader-option-页面布局-双页").performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        onNodeWithTag("reader-option-页面布局-双页").performKeyInput { pressKey(Key.Escape) }
        onNodeWithTag("reader-option-页面布局-双页").assertDoesNotExist()
        assertEquals("单页", selected.value)
        assertEquals(0, changes)
    }

    @Test fun keyboardOpensOnTheCurrentReadingIntervalAndCommitsOnlyOnEnter() = runSkikoComposeUiTest(size = Size(412f, 620f)) {
        val selected = mutableStateOf(8)
        var changes = 0
        setContent { MaterialTheme {
            ReaderGroupedChoice(Icons.Outlined.ViewWeek, "自动阅读间隔", selected.value, listOf(3, 5, 8, 12, 20),
                { "$it 秒" }) { selected.value = it; changes++ }
        } }
        val trigger = onNodeWithTag("reader-menu-自动阅读间隔")
        trigger.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        trigger.performKeyInput { pressKey(Key.Enter) }
        val current = onNodeWithTag("reader-option-自动阅读间隔-8 秒")
        val next = onNodeWithTag("reader-option-自动阅读间隔-12 秒")
        current.assertIsSelected().assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        next.assertIsFocused().assertIsNotSelected().performKeyInput { pressKey(Key.Escape) }
        next.assertDoesNotExist()
        assertEquals(0, changes)
        trigger.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        trigger.performKeyInput { pressKey(Key.Enter) }
        current.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        next.assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        current.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        next.assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        next.assertDoesNotExist()
        assertEquals(12, selected.value)
        assertEquals(1, changes)
    }

    @Test fun shortReaderChoicePopupCanScrollToItsLastOption() = runSkikoComposeUiTest(size = Size(320f, 240f)) {
        val options = listOf("左上", "顶部居中", "右上", "左下", "底部居中", "右下", "自由位置", "隐藏")
        val selected = mutableStateOf(options.first())
        setContent { MaterialTheme {
            ReaderGroupedChoice(Icons.Outlined.ViewWeek, "显示位置", selected.value, options, { it }) { selected.value = it }
        } }
        val trigger = onNodeWithTag("reader-menu-显示位置")
        trigger.performClick()
        onNodeWithTag("reader-option-显示位置-左上").assertIsSelected()
        val last = onNodeWithTag("reader-option-显示位置-隐藏")
        last.performScrollTo().assertIsDisplayed().performClick()
        last.assertDoesNotExist()
        assertEquals("隐藏", selected.value)
        trigger.performClick()
        last.performScrollTo().assertIsSelected()
    }
    @Test fun restingOverlayShowsChapterAndPagesWithoutRepairStatus() = runSkikoComposeUiTest(size=Size(390f,420f)) {
        setContent { ReaderRestingOverlayContent() }
        onNodeWithText("示例章节").assertExists()
        onNodeWithText("7 / 24").assertExists()
        onNodeWithText("09:41").assertIsDisplayed()
        onNodeWithText("85%").assertIsDisplayed()
        val time = onNodeWithText("09:41").fetchSemanticsNode().boundsInRoot
        val battery = onNodeWithText("85%").fetchSemanticsNode().boundsInRoot
        val pages = onNodeWithText("7 / 24").fetchSemanticsNode().boundsInRoot
        kotlin.test.assertTrue(time.right < battery.left)
        kotlin.test.assertTrue(kotlin.math.abs(time.center.y - battery.center.y) < 1f)
        onNodeWithContentDescription("电池电量").assertIsDisplayed()
        val chapter = onNodeWithText("示例章节").fetchSemanticsNode().boundsInRoot
        kotlin.test.assertTrue(kotlin.math.abs(chapter.center.y - pages.center.y) < 1f)
        kotlin.test.assertTrue(chapter.right < pages.left && time.bottom < pages.top)
        kotlin.test.assertTrue(kotlin.math.abs(pages.right - battery.right) < 1f)
        onNodeWithText("画质修复已应用").assertDoesNotExist()
        capture("resting-overlay")
    }
    @androidx.compose.runtime.Composable
    private fun FullScreenInfo(settings: ReaderInfoSettings = ReaderInfoSettings(), onDone: (ReaderInfoSettings) -> Unit = {}) {
        CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) {
            MaterialTheme { ReaderInfoEditor("当前章节", "7 / 24", "09:41", ReaderBatteryStatus(85), settings, onDone) }
        }
    }

    @Test fun fullScreenInfoEditsAndResetUseTheSameDraft() = runSkikoComposeUiTest(size = Size(480f, 1000f)) {
        val settings = mutableStateOf(ReaderInfoSettings())
        val editing = mutableStateOf(true)
        setContent {
            if (editing.value) FullScreenInfo(settings.value) {
                settings.value = it
                editing.value = false
            }
        }
        fun choose(option: String) {
            onNodeWithTag("reader-menu-显示位置").performScrollTo().performClick()
            onNodeWithTag("reader-option-显示位置-$option").performClick()
        }
        fun setSlider(label: String, value: Float) =
            onNodeWithTag("reader-slider-$label").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(value)) }
        val page = onNodeWithText("7 / 24")
        val initial = page.fetchSemanticsNode().boundsInRoot
        onNodeWithText("85%").performClick().assertIsSelected()
        page.performClick().assertIsSelected()
        assertEquals(initial, page.fetchSemanticsNode().boundsInRoot)
        val grayRow = onNodeWithTag("reader-info-row-文字颜色").getUnclippedBoundsInRoot()
        val sizeRow = onNodeWithTag("reader-info-row-字号").getUnclippedBoundsInRoot()
        assertEquals(2.dp, sizeRow.top - grayRow.bottom)
        choose("顶部居中")
        val top = page.fetchSemanticsNode().boundsInRoot
        assertEquals(240f, top.center.x, 1f)
        choose("底部居中")
        val bottom = page.fetchSemanticsNode().boundsInRoot
        assertEquals(240f, bottom.center.x, 1f)
        kotlin.test.assertTrue(bottom.top > top.bottom)
        choose("左上")
        setSlider("字号", 24f)
        setSlider("描边宽度", 0f)
        setSlider("文字颜色", 52f)
        onNodeWithText("灰度 52").assertIsDisplayed()
        val clock = onNodeWithText("09:41").fetchSemanticsNode().boundsInRoot
        assertEquals(clock.left, page.fetchSemanticsNode().boundsInRoot.left)
        kotlin.test.assertTrue(clock.bottom <= page.fetchSemanticsNode().boundsInRoot.top)
        onNodeWithText("09:41").performClick()
        choose("隐藏")
        onNodeWithText("09:41").assertDoesNotExist()
        assertEquals(ReaderInfoSettings(), settings.value)
        onNodeWithText("完成").performClick()
        val restored = Json.decodeFromString<ReaderInfoSettings>(Json.encodeToString(settings.value))
        val style = restored[ReaderInfoItem.PAGES]
        assertEquals(ReaderInfoPosition.TOP_LEFT, style.position)
        assertEquals(24, style.fontSizeSp)
        assertEquals(0, style.outlineDp)
        assertEquals(Color(0xFF343434), style.textColor)
        assertEquals(Color.White, style.outlineColor)
        assertEquals(ReaderInfoPosition.HIDDEN, restored[ReaderInfoItem.CLOCK].position)
        runOnIdle { editing.value = true }
        onNodeWithContentDescription("重置全部阅读信息").performClick()
        onNodeWithText("09:41").assertIsDisplayed()
        onNodeWithText("完成").performClick()
        assertEquals(ReaderInfoSettings(), settings.value)
    }

    @Test fun heldSlidersMoveOnlyTheirEdgesAndSaveTogetherOnDone() =
        runSkikoComposeUiTest(size = Size(412f, 850f)) {
            var saved: ReaderInfoSettings? = null
            setContent { FullScreenInfo { saved = it } }
            fun bounds(text: String) = onNodeWithText(text).fetchSemanticsNode().boundsInRoot
            fun hold(label: String, x: Float) {
                onNodeWithTag("reader-slider-$label").performScrollTo().performTouchInput {
                    down(center)
                    moveTo(androidx.compose.ui.geometry.Offset(width * x, centerY), delayMillis = 64)
                }
                mainClock.advanceTimeBy(32)
            }
            fun release(label: String) = onNodeWithTag("reader-slider-$label").performTouchInput { up() }
            val clock = bounds("09:41")
            val pages = bounds("7 / 24")
            hold("上边距", .75f)
            val movedTop = bounds("09:41").top
            kotlin.test.assertTrue(movedTop > clock.top + 10)
            assertEquals(pages, bounds("7 / 24"))
            release("上边距")
            hold("下边距", .6f)
            val movedBottom = bounds("7 / 24").bottom
            kotlin.test.assertTrue(movedBottom < pages.bottom - 10)
            assertEquals(movedTop, bounds("09:41").top)
            release("下边距")
            hold("左右边距", .8f)
            kotlin.test.assertTrue(bounds("09:41").left > clock.left && bounds("7 / 24").right < pages.right)
            release("左右边距")
            assertEquals(null, saved)
            onNodeWithText("完成").performClick()
            assertEquals(movedTop - clock.top, (saved!!.topMarginDp - 6).toFloat(), 1f)
            assertEquals(pages.bottom - movedBottom, (saved.bottomMarginDp - 6).toFloat(), 1f)
        }

    @Test fun fontSizeAndGrayPreviewBeforeLiftingTheFinger() = runSkikoComposeUiTest(size = Size(412f, 850f)) {
        var saved: ReaderInfoSettings? = null
        setContent { FullScreenInfo { saved = it } }
        onNodeWithText("7 / 24").performClick()
        fun pageStyle(): androidx.compose.ui.text.TextStyle {
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            onNodeWithText("7 / 24", useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
            return layouts.single().layoutInput.style
        }
        val size = onNodeWithTag("reader-slider-字号")
        size.performTouchInput { down(center); moveTo(androidx.compose.ui.geometry.Offset(width * .82f, centerY)) }
        mainClock.advanceTimeBy(32)
        val font = pageStyle().fontSize
        kotlin.test.assertTrue(font.value > 16)
        size.performTouchInput { up() }
        val gray = onNodeWithTag("reader-slider-文字颜色")
        gray.performTouchInput { down(center); moveTo(androidx.compose.ui.geometry.Offset(width * .32f, centerY)) }
        mainClock.advanceTimeBy(32)
        val color = pageStyle().color
        kotlin.test.assertTrue(color.red in 0.05f..0.95f)
        assertEquals(color.red, color.green)
        assertEquals(color.green, color.blue)
        gray.performTouchInput { up() }
        assertEquals(null, saved)
        onNodeWithText("完成").performClick()
        assertEquals(color, saved!![ReaderInfoItem.PAGES].textColor)
        assertEquals(font.value.toInt(), saved[ReaderInfoItem.PAGES].fontSizeSp)
    }

    @Test fun largeReaderInfoLabelsStayOnOneLineWhenAValueNeedsItsOwnLine() =
        runSkikoComposeUiTest(size = Size(248f, 850f)) {
            val settings = ReaderInfoSettings().update(ReaderInfoItem.PAGES) {
                it.withGray(128).copy(position = ReaderInfoPosition.BOTTOM_CENTER)
            }
            setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.7f)) { FullScreenInfo(settings) }
            }
            onNodeWithText("7 / 24").performClick()
            for ((label, value) in listOf("显示位置" to "底部居中", "文字颜色" to "灰度 128")) {
                val title = onNodeWithText(label, useUnmergedTree = true)
                val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                title.performScrollTo().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
                assertEquals(1, layouts.single().lineCount)
                val currentValue = onNodeWithText(value, useUnmergedTree = true).getUnclippedBoundsInRoot()
                kotlin.test.assertTrue(currentValue.top >= title.getUnclippedBoundsInRoot().bottom)
            }
        }

    @Test fun missingBatteryDoesNotDisplayAPercentage() = runSkikoComposeUiTest(size=Size(390f,100f)) {
        setContent { MaterialTheme { ReaderInfoOverlay("示例章节", "1 / 24", "00:05", ReaderBatteryStatus()) } }
        onNodeWithText("00:05").assertIsDisplayed()
        onNodeWithContentDescription("电池状态未知").assertIsDisplayed()
        onAllNodes(hasText("%", substring = true)).assertCountEquals(0)
    }
    @OptIn(InternalTestApi::class, InternalComposeUiApi::class)
    @Test fun bottomInfoIgnoresNavigationInsetAndOnlyPortraitToolbarReservesIt() {
        fun toolbarGap(width: Int, height: Int, bottom: Int): Float {
            val insets = object : PlatformWindowInsets {
                override val navigationBars = PlatformInsets(bottom = bottom)
                override val systemBars = navigationBars
            }
            var gap = 0f
            runInternalSkikoComposeUiTest(width = width, height = height, windowInsets = insets) {
                val toolbar = mutableStateOf(false)
                val settings = ReaderInfoSettings().update(ReaderInfoItem.PAGES) {
                    it.copy(position = ReaderInfoPosition.CUSTOM, horizontalFraction = 1f, verticalFraction = 1f)
                }
                setContent {
                    MaterialTheme {
                        Box(Modifier.fillMaxSize()) {
                            if (toolbar.value) ReaderBottomBar(24, 0f, {}, {}, {}, {}, {}, {}, {}, true, null, false, {},
                                modifier = Modifier.align(Alignment.BottomCenter))
                            else ReaderInfoOverlay("Chapter", "1 / 24", null, null, settings)
                        }
                    }
                }
                for (label in listOf("Chapter", "1 / 24")) {
                    assertEquals(6f, height - onNodeWithText(label).fetchSemanticsNode().boundsInRoot.bottom, 1f)
                }
                runOnIdle { toolbar.value = true }
                gap = height - onNodeWithContentDescription("上一章").fetchSemanticsNode().boundsInRoot.bottom
            }
            return gap
        }
        assertEquals(toolbarGap(1180, 820, 0), toolbarGap(1180, 820, 20), 1f)
        assertEquals(toolbarGap(820, 1180, 0) + 20, toolbarGap(820, 1180, 20), 1f)
    }

    @OptIn(InternalTestApi::class, InternalComposeUiApi::class)
    @Test fun iosPresetAndCustomReadingInfoStayWithinTheSafeAreaAndMargins() {
        val insets = object : PlatformWindowInsets {
            override val displayCutout = PlatformInsets(top = 62)
            override val systemBars = PlatformInsets(left = 8, top = 62, right = 8, bottom = 34)
            override val displayCutouts = listOf(Rect(0f, 0f, 440f, 62f))
        }
        val ios = object : UiPlatform by DesktopPlatformHost() { override val readerInfoUsesSafeArea = true }
        val settings = ReaderInfoSettings(horizontalMarginDp = 16, topMarginDp = 10, bottomMarginDp = 14)
            .update(ReaderInfoItem.PAGES) { it.copy(position = ReaderInfoPosition.CUSTOM, horizontalFraction = 1f, verticalFraction = 1f) }
        runInternalSkikoComposeUiTest(width = 440, height = 956, windowInsets = insets) {
            setContent {
                CompositionLocalProvider(LocalUiPlatform provides ios) {
                    MaterialTheme { ReaderInfoOverlay("Chapter", "1 / 24", "09:41", ReaderBatteryStatus(85), settings) }
                }
            }
            fun bounds(label: String) = onNodeWithText(label).fetchSemanticsNode().boundsInRoot
            assertEquals(72f, bounds("09:41").top, 1f)
            assertEquals(72f, bounds("85%").top, 1f)
            assertEquals(24f, bounds("Chapter").left, 1f)
            assertEquals(908f, bounds("Chapter").bottom, 1f)
            assertEquals(416f, bounds("1 / 24").right, 1f)
            assertEquals(908f, bounds("1 / 24").bottom, 1f)
        }
    }

    @OptIn(InternalTestApi::class, InternalComposeUiApi::class)
    @Test fun statusLabelsUseHorizontalSpaceBeforeDroppingBelowTheCutout() {
        fun check(width: Int, height: Int, hole: Rect, clockLeft: Float = 12f, batteryRight: Float = width - 12f,
                  timeTop: Float = 6f, batteryTop: Float = 6f) {
            val insets = object : PlatformWindowInsets {
                override val displayCutouts = listOf(hole)
                override val displayCutout = PlatformInsets(top = hole.bottom.toInt())
            }
            runInternalSkikoComposeUiTest(width = width, height = height, windowInsets = insets) {
                val chapter = "很长的章节名".repeat(20)
                setContent {
                    MaterialTheme {
                        Box(Modifier.fillMaxSize()) {
                            ReaderInfoOverlay(chapter, "112–113 / 240", "09:41", ReaderBatteryStatus(85))
                        }
                    }
                }
                val clock = onNodeWithText("09:41").fetchSemanticsNode().boundsInRoot
                val battery = onNodeWithText("85%").fetchSemanticsNode().boundsInRoot
                assertEquals(timeTop, clock.top, 1f)
                assertEquals(batteryTop, battery.top, 1f)
                assertEquals(clockLeft, clock.left, 1f)
                assertEquals(batteryRight, battery.right, 1f)
                val icon = onNodeWithContentDescription("电池电量").fetchSemanticsNode().boundsInRoot
                val batteryGroup = Rect(icon.left, battery.top, battery.right, battery.bottom)
                kotlin.test.assertFalse(clock.overlaps(batteryGroup))
                kotlin.test.assertFalse(clock.overlaps(hole) || batteryGroup.overlaps(hole))
                val pages = onNodeWithText("112–113 / 240").fetchSemanticsNode().boundsInRoot
                val title = onNodeWithText(chapter).fetchSemanticsNode().boundsInRoot
                kotlin.test.assertTrue(title.right < pages.left && pages.bottom > height / 2)
                onNodeWithText("112–113 / 240").assertTextEquals("112–113 / 240")
                val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                onNodeWithText("112–113 / 240").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layout)) }
                kotlin.test.assertFalse(layout.single().isLineEllipsized(0))
            }
        }
        check(390, 700, Rect(179f, 0f, 211f, 36f))
        check(390, 700, Rect(76f, 0f, 106f, 36f))
        check(390, 700, Rect(8f, 0f, 42f, 36f), clockLeft = 48f)
        check(390, 700, Rect(348f, 0f, 382f, 36f), batteryRight = 342f)
        // 孔右侧只够放一组，保留本来就放得下的电量。
        check(390, 700, Rect(8f, 0f, 296f, 36f), timeTop = 42f)
        check(390, 700, Rect(70f, 0f, 382f, 36f), batteryTop = 42f)
        check(390, 700, Rect(8f, 0f, 382f, 36f), timeTop = 42f, batteryTop = 42f)
        check(700, 390, Rect(0f, 172f, 36f, 218f))
    }
    @Test fun batteryIconVariantsRemainVisibleAcrossReaderBackgrounds() = runSkikoComposeUiTest(size=Size(780f,180f)) {
        val batteries = listOf(0, 15, 29, 43, 58, 72, 86, 100).map { ReaderBatteryStatus(it) } +
            listOf(ReaderBatteryStatus(52, charging = true), ReaderBatteryStatus())
        setContent {
            MaterialTheme {
                Column {
                    for (background in listOf(Color.Black, Color.Gray, Color.White)) {
                        Row(Modifier.fillMaxWidth().background(background).padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            batteries.forEach { ReaderBatteryIndicator(it) }
                        }
                    }
                }
            }
        }
        onAllNodesWithContentDescription("电池正在充电").assertCountEquals(3)
        onAllNodesWithContentDescription("电池状态未知").assertCountEquals(3)
        capture("battery-icon-variants")
    }
    private fun ComposeUiTest.capture(name: String) {
        val pixels = onRoot().captureToImage().toPixelMap()
        val image = BufferedImage(pixels.width, pixels.height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) image.setRGB(x,y,pixels[x,y].toArgb())
        val file = File("build/reports/reader-inline-design/$name.png"); file.parentFile.mkdirs(); ImageIO.write(image,"png",file)
    }
}
