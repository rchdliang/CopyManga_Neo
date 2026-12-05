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
        onNodeWithTag("reader-option-页面布局-双页").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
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
        trigger.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        trigger.performKeyInput { pressKey(Key.Enter) }
        val current = onNodeWithTag("reader-option-自动阅读间隔-8 秒")
        val next = onNodeWithTag("reader-option-自动阅读间隔-12 秒")
        current.assertIsSelected().assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        next.assertIsFocused().assertIsNotSelected().performKeyInput { pressKey(Key.Escape) }
        next.assertDoesNotExist()
        assertEquals(0, changes)
        trigger.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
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
    @Test fun customInfoEditsUpdatePreviewAndPersist() = runSkikoComposeUiTest(size = Size(480f, 1000f)) {
        val tools = mutableStateOf(Json.decodeFromString<ReaderToolsSettings>("""{"pageAnimation":false}"""))
        setContent {
            MaterialTheme {
                ReaderSettingsDialog(
                    ReadingDirection.RIGHT_TO_LEFT, PageScale.FIT_SCREEN, ScreenOrientationSetting.SYSTEM_DEFAULT,
                    {}, {}, {}, {}, infoSettings = {
                        ReaderInfoOptions(tools.value.readingInfo) { change -> tools.value = change(tools.value) }
                    },
                    onResetReadingInfo = { tools.value = tools.value.copy(readingInfo = com.rchdliang.copymanga_neo.domain.model.ReaderInfoSettings()) }
                )
            }
        }
        onNodeWithText("阅读信息").performScrollTo().performClick()
        onNodeWithText("点按选择", substring = true).assertDoesNotExist()
        val grayRow = onNodeWithTag("reader-info-row-文字颜色").getUnclippedBoundsInRoot()
        val sizeRow = onNodeWithTag("reader-info-row-字号").getUnclippedBoundsInRoot()
        assertEquals(2.dp, sizeRow.top - grayRow.bottom)
        val sizeLabel = onNodeWithText("字号", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val sizeTrack = onNodeWithTag("reader-slider-字号").getUnclippedBoundsInRoot()
        kotlin.test.assertTrue(sizeTrack.top >= sizeLabel.bottom)
        fun choose(menu: String, option: String) {
            onNodeWithTag("reader-menu-$menu").performScrollTo().performClick()
            onNodeWithTag("reader-option-$menu-$option").performClick()
        }
        val preview = onNodeWithTag("reader-info-preview").fetchSemanticsNode().boundsInRoot
        fun pageBounds() = onNodeWithText("7 / 24").fetchSemanticsNode().boundsInRoot
        val originalPageBounds = pageBounds()
        onNodeWithText("7 / 24").assertIsSelected()
        onNodeWithText("85%").performClick().assertIsSelected()
        onNodeWithText("7 / 24").assertIsNotSelected()
        assertEquals(originalPageBounds, pageBounds())
        onNodeWithText("7 / 24").performClick().assertIsSelected()
        choose("显示位置", "顶部居中")
        val topCenter = pageBounds()
        kotlin.test.assertTrue(kotlin.math.abs(topCenter.center.x - preview.center.x) <= 1f)
        choose("显示位置", "底部居中")
        val bottomCenter = pageBounds()
        kotlin.test.assertTrue(kotlin.math.abs(bottomCenter.center.x - preview.center.x) <= 1f)
        kotlin.test.assertTrue(bottomCenter.top > topCenter.bottom)
        onNodeWithText("7 / 24").performTouchInput { swipe(center, center + androidx.compose.ui.geometry.Offset(-60f, -70f)) }
        val free = tools.value.readingInfo[ReaderInfoItem.PAGES]
        assertEquals(ReaderInfoPosition.CUSTOM, free.position)
        kotlin.test.assertTrue(free.horizontalFraction in 0f..0.49f && free.verticalFraction in 0.1f..0.9f)
        assertEquals(tools.value, Json.decodeFromString<ReaderToolsSettings>(Json.encodeToString(tools.value)))
        onNodeWithText("7 / 24").performMouseInput {
            moveTo(center)
            press()
            moveBy(androidx.compose.ui.geometry.Offset(50f, -30f))
            release()
        }
        val moved = tools.value.readingInfo[ReaderInfoItem.PAGES]
        kotlin.test.assertTrue(moved.horizontalFraction > free.horizontalFraction && moved.verticalFraction < free.verticalFraction)
        choose("显示位置", "左上")
        fun setSlider(label: String, value: Float) =
            onNodeWithTag("reader-slider-$label").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        onNodeWithText("信息项").assertDoesNotExist()
        setSlider("字号", 24f)
        setSlider("描边宽度", 0f)
        setSlider("文字颜色", 0f)
        assertEquals(Color.Black, tools.value.readingInfo[ReaderInfoItem.PAGES].textColor)
        setSlider("文字颜色", 255f)
        assertEquals(Color.White, tools.value.readingInfo[ReaderInfoItem.PAGES].textColor)
        setSlider("文字颜色", 52f)
        onNodeWithText("灰度 52").assertIsDisplayed()
        assertEquals(Color.White, tools.value.readingInfo[ReaderInfoItem.CLOCK].textColor)
        val clock = onNodeWithText("09:41").fetchSemanticsNode().boundsInRoot
        val pages = onNodeWithText("7 / 24").fetchSemanticsNode().boundsInRoot
        assertEquals(clock.left, pages.left)
        kotlin.test.assertTrue(clock.bottom <= pages.top)
        val restored = Json.decodeFromString<ReaderToolsSettings>(Json.encodeToString(tools.value))
        val style = restored.readingInfo[ReaderInfoItem.PAGES]
        assertEquals(ReaderInfoPosition.TOP_LEFT, style.position)
        assertEquals(24, style.fontSizeSp)
        assertEquals(0, style.outlineDp)
        assertEquals(52, style.resolvedGray)
        assertEquals(Color(0xFF343434), style.textColor)
        assertEquals(Color.White, style.outlineColor)
        onNodeWithTag("reader-option-信息项-时间").performScrollTo().performClick()
        choose("显示位置", "隐藏")
        onNodeWithText("09:41").assertDoesNotExist()
        onAllNodes(isSelected() and hasAnyAncestor(hasTestTag("reader-info-preview"))).assertCountEquals(0)
        onNodeWithText("7 / 24").assertIsDisplayed()
        onNodeWithContentDescription("重置全部阅读信息").performClick()
        onNodeWithText("09:41").assertIsDisplayed()
        assertEquals(ReaderToolsSettings(pageAnimation = false), tools.value)
        onNodeWithText("返回").performClick()
        onNodeWithText("阅读设置").assertIsDisplayed()
    }

    @Test fun draggingFontSizePreviewsBeforeSavingOnceOnRelease() = runSkikoComposeUiTest(size = Size(412f, 850f)) {
        val tools = mutableStateOf(ReaderToolsSettings())
        var saves = 0
        setContent {
            MaterialTheme { Column {
                ReaderInfoOptions(tools.value.readingInfo) { change ->
                    saves++
                    tools.value = change(tools.value)
                }
            } }
        }
        val slider = onNodeWithTag("reader-slider-字号")
        slider.performTouchInput { down(androidx.compose.ui.geometry.Offset(width * .34f, centerY)) }
        mainClock.advanceTimeBy(32)
        slider.performTouchInput { moveTo(androidx.compose.ui.geometry.Offset(width * .82f, centerY), delayMillis = 64) }
        mainClock.advanceTimeBy(32)
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        onNodeWithText("7 / 24", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val previewSize = layouts.single().layoutInput.style.fontSize.value.toInt()
        kotlin.test.assertTrue(previewSize > 16)
        assertEquals(0, saves)
        slider.performTouchInput { up() }
        runOnIdle {
            assertEquals(1, saves)
            assertEquals(previewSize, tools.value.readingInfo[ReaderInfoItem.PAGES].fontSizeSp)
        }
    }

    @Test fun largeReaderInfoLabelsStayOnOneLineWhenAValueNeedsItsOwnLine() =
        runSkikoComposeUiTest(size = Size(320f, 850f)) {
            val settings = ReaderToolsSettings().readingInfo.update(ReaderInfoItem.PAGES) {
                it.withGray(128).copy(position = ReaderInfoPosition.BOTTOM_CENTER)
            }
            setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.7f)) {
                    MaterialTheme { Column(Modifier.width(248.dp)) { ReaderInfoOptions(settings) {} } }
                }
            }
            for ((label, value) in listOf("显示位置" to "底部居中", "文字颜色" to "灰度 128")) {
                val title = onNodeWithText(label, useUnmergedTree = true)
                val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                title.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                assertEquals(1, layouts.single().lineCount)
                val currentValue = onNodeWithText(value, useUnmergedTree = true).getUnclippedBoundsInRoot()
                kotlin.test.assertTrue(currentValue.top >= title.getUnclippedBoundsInRoot().bottom)
            }
        }

    @Test fun graySliderPreviewsTheSelectedItemAndSavesOnceOnRelease() = runSkikoComposeUiTest(size = Size(412f, 850f)) {
        val tools = mutableStateOf(ReaderToolsSettings())
        var writes = 0
        setContent { MaterialTheme { Column {
            ReaderInfoOptions(tools.value.readingInfo) { change ->
                writes++
                tools.value = change(tools.value)
            }
        } } }
        val slider = onNodeWithTag("reader-slider-文字颜色")
        slider.performTouchInput { down(center); moveTo(androidx.compose.ui.geometry.Offset(width * .32f, centerY)) }
        mainClock.advanceTimeBy(32)
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        onNodeWithText("7 / 24", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val preview = layouts.single().layoutInput.style.color
        kotlin.test.assertTrue(preview.red in 0.05f..0.95f)
        assertEquals(preview.red, preview.green)
        assertEquals(preview.green, preview.blue)
        assertEquals(0, writes)
        slider.performTouchInput { up() }
        runOnIdle {
            assertEquals(1, writes)
            assertEquals(preview, tools.value.readingInfo[ReaderInfoItem.PAGES].textColor)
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
    @Test fun iosPresetAndCustomReadingInfoCanReachTheTopOfTheScreen() {
        val insets = object : PlatformWindowInsets {
            override val displayCutout = PlatformInsets(top = 62)
            override val systemBars = displayCutout
            override val displayCutouts = listOf(Rect(0f, 0f, 440f, 62f))
        }
        val ios = object : UiPlatform by DesktopPlatformHost() { override val readerInfoAvoidsTopCutout = false }
        val settings = ReaderInfoSettings()
            .update(ReaderInfoItem.CHAPTER) { it.copy(position = ReaderInfoPosition.TOP_CENTER) }
            .update(ReaderInfoItem.PAGES) { it.copy(position = ReaderInfoPosition.CUSTOM, verticalFraction = 0f) }
        runInternalSkikoComposeUiTest(width = 440, height = 956, windowInsets = insets) {
            setContent {
                CompositionLocalProvider(LocalUiPlatform provides ios) {
                    MaterialTheme { ReaderInfoOverlay("Chapter", "1 / 24", "09:41", ReaderBatteryStatus(85), settings) }
                }
            }
            for (label in listOf("09:41", "85%", "Chapter", "1 / 24")) {
                assertEquals(6f, onNodeWithText(label).fetchSemanticsNode().boundsInRoot.top, 1f, label)
            }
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
                onNodeWithText("112–113 / 240").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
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
