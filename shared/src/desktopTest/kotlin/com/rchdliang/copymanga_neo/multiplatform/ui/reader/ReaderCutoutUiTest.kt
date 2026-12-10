package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runInternalSkikoComposeUiTest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.ImageLoader
import coil3.PlatformContext
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoItem
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoPosition
import com.rchdliang.copymanga_neo.domain.model.ReaderToolsSettings
import com.rchdliang.copymanga_neo.multiplatform.app.RouteLifecycleOwner
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*

@OptIn(InternalComposeUiApi::class, InternalTestApi::class, ExperimentalTestApi::class)
class ReaderCutoutUiTest {
    private val insets = object : PlatformWindowInsets {
        override val displayCutout = PlatformInsets(top = 54)
        override val systemBars = PlatformInsets(top = 54, bottom = 34)
    }

    @Test fun fullScreenDragMovesByTheTouchDistanceAndReturnsToReading() =
        runInternalSkikoComposeUiTest(width = 440, height = 956, windowInsets = insets) {
            val owner = RouteLifecycleOwner().apply { update(Lifecycle.State.RESUMED, true) }
            var tools by mutableStateOf(ReaderToolsSettings(inlineComments = false))
            var saves = 0
            try {
                setContent {
                    CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalInspectionMode provides true) {
                        CopyManga_NeoTheme {
                            ReaderSuccessContent(images = listOf("fixture", "fixture2"), chapterName = "Fixture",
                                readingDirection = "RIGHT_TO_LEFT", pageScale = "FIT_SCREEN", screenOrientation = "SYSTEM_DEFAULT",
                                onPrevChapter = {}, onNextChapter = {}, hasPrevChapter = false, hasNextChapter = false,
                                onRefresh = {}, onReadingDirectionChange = {}, onPageScaleChange = {}, onScreenOrientationChange = {},
                                pendingInitialPage = remember { mutableStateOf(0) }, tools = tools,
                                onToolsChange = { tools = it(tools); saves++ }, modifier = Modifier.testTag("reader"))
                        }
                    }
                }
                onNodeWithTag("reader").performMouseInput { rightClick(center) }
                onNodeWithText("显示设置").performClick()
                onNodeWithText("漫画避让屏幕挖孔").performScrollTo().performClick()
                assertFalse(tools.avoidImageCutout)
                onNodeWithText("返回").performClick()
                onNodeWithText("阅读信息").performScrollTo().performClick()
                onNodeWithText("收起面板").performClick()
                onNodeWithText("阅读设置").assertDoesNotExist()
                val page = onNodeWithText("1 / 2")
                val before = page.fetchSemanticsNode().boundsInRoot
                page.performTouchInput { down(center); moveBy(Offset(-3f, -5f)); up() }
                val after = page.fetchSemanticsNode().boundsInRoot
                assertEquals(before.left - 3, after.left, 1f)
                assertEquals(before.top - 5, after.top, 1f)
                assertEquals(1, saves)
                onNodeWithText("显示面板").performClick()
                onNodeWithText("完成").performClick()
                onNodeWithTag("reader-info-editor").assertDoesNotExist()
                assertEquals(ReaderInfoPosition.CUSTOM, tools.readingInfo[ReaderInfoItem.PAGES].position)
                assertEquals(2, saves)
                assertEquals(after, page.fetchSemanticsNode().boundsInRoot)
            } finally { owner.destroy() }
        }

    @Test fun continuousImageStartsBelowCutoutAndCanScrollBehindIt() = checkLongImage(continuous = true)
    @Test fun pagedFitWidthImageStartsBelowCutoutAndCanScrollBehindIt() = checkLongImage(continuous = false)
    @Test fun landscapeFitWidthPageClearsTheSideCutout() = checkLongImage(continuous = false, landscape = true)
    @Test fun landscapeContinuousImagesClearTheSideCutout() = checkLongImage(continuous = true, landscape = true)

    private fun checkLongImage(continuous: Boolean, landscape: Boolean = false) {
        val height = if (landscape) 240 else 400
        val windowInsets = if (!landscape) insets else object : PlatformWindowInsets {
            override val displayCutout = PlatformInsets(left = 54)
        }
        runInternalSkikoComposeUiTest(width = if (landscape) 400 else 240, height = height, windowInsets = windowInsets) {
            val file = File.createTempFile("cutout-page", ".png")
            val loader = ImageLoader.Builder(PlatformContext.INSTANCE).build()
            try {
                val bitmap = BufferedImage(240, 1000, BufferedImage.TYPE_INT_RGB)
                bitmap.createGraphics().apply {
                    color = java.awt.Color.GREEN; fillRect(0, 0, 240, 1000)
                    color = java.awt.Color.RED; fillRect(0, 0, 240, 50)
                    color = java.awt.Color.BLUE; fillRect(0, 950, 240, 50)
                    dispose()
                }
                ImageIO.write(bitmap, "png", file)
                val pages = listOf(ReaderPageEntry("c:0", "c", "Fixture", file.path, 0, 1))
                var avoid by mutableStateOf(false)
                var ready by mutableStateOf(false)
                setContent {
                    ReaderContent(pages, readerSpreads(pages, false), { _, _, _ -> }, {}, continuous, false,
                        ContentScale.FillWidth, rememberPagerState { 1 }, rememberLazyListState(),
                        remember { object : NestedScrollConnection {} }, {}, {}, {}, {}, {}, loader,
                        ReaderToolsSettings(avoidImageCutout = avoid), {}, {}, onImageReady = { ready = true })
                }
                waitUntil(timeoutMillis = 10_000) { ready }
                fun pixel(y: Int, x: Int = 120) = onRoot().captureToImage().toPixelMap()[x, y]
                assertEquals(Color.Red, pixel(5))
                runOnIdle { avoid = true }
                if (landscape) {
                    assertEquals(Color.Black, pixel(5, 5))
                    assertEquals(Color.Red, pixel(5, 56))
                } else {
                    assertEquals(Color.Black, pixel(5))
                    assertEquals(Color.Red, pixel(56))
                }
                onRoot().performTouchInput { swipe(Offset(centerX, height * .85f), Offset(centerX, height * .15f), 500) }
                assertEquals(Color.Green, pixel(5))
                repeat(8) { onRoot().performTouchInput { swipeUp() } }
                assertEquals(Color.Blue, pixel(height - 5))
            } finally {
                loader.shutdown()
                file.delete()
            }
        }
    }
}
