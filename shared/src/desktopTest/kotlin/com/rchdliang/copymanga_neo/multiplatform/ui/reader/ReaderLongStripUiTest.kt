package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import coil3.ImageLoader
import coil3.PlatformContext
import com.rchdliang.copymanga_neo.domain.model.ReaderToolsSettings
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ReaderLongStripUiTest {
    private fun createLongStripPng(width: Int = 800, height: Int = 12000): File {
        val file = File.createTempFile("long-strip-", ".png")
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until height) {
            val band = (y >= 0 && y < 1200) || (y >= height - 1200)
            for (x in 0 until width) {
                val rgb = if (band) {
                    if ((x / 2) % 2 == 0) 0x000000 else 0xFFFFFF
                } else {
                    0x208040
                }
                image.setRGB(x, y, rgb)
            }
        }
        ImageIO.write(image, "png", file)
        return file
    }

    private fun hasSharpBlackAndWhiteStripes(capture: androidx.compose.ui.graphics.ImageBitmap, y: Int): Boolean {
        val map = capture.toPixelMap()
        var hasDark = false
        var hasBright = false
        for (x in 150 until 250) {
            val p = map[x, y]
            val luma = (p.red + p.green + p.blue) / 3f
            if (luma < 0.25f) hasDark = true
            if (luma > 0.75f) hasBright = true
        }
        return hasDark && hasBright
    }

    @Test
    fun continuousLongStripRendersSharpTilesAtTopAndBottom() = runSkikoComposeUiTest(size = Size(400f, 600f)) {
        val file = createLongStripPng()
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE).build()
        try {
            val pages = listOf(ReaderPageEntry("c:0", "c", "Fixture", file.path, 0, 1))
            lateinit var listState: LazyListState
            var ready by mutableStateOf(false)
            setContent {
                listState = rememberLazyListState()
                Box(Modifier.fillMaxSize().testTag("reader")) {
                    ReaderContent(
                        pages = pages,
                        spreads = readerSpreads(pages, false),
                        onDimensions = { _, _, _ -> },
                        onZoomAvailable = {},
                        isContinuous = true,
                        isRtl = false,
                        contentScale = ContentScale.FillWidth,
                        pagerState = rememberPagerState { 1 },
                        listState = listState,
                        continuousNestedScrollConnection = remember { object : NestedScrollConnection {} },
                        onForward = {},
                        onBackward = {},
                        onShowMenu = {},
                        onImageLongPress = {},
                        onBottomAreaTap = {},
                        imageLoader = loader,
                        tools = ReaderToolsSettings(avoidImageCutout = false),
                        onUserInteraction = {},
                        commentContent = {},
                        onImageReady = { ready = true },
                        imageQuality = windowsReaderImageQuality,
                    )
                }
            }
            waitUntil(timeoutMillis = 10_000) { ready }
            waitUntil(timeoutMillis = 10_000) {
                hasSharpBlackAndWhiteStripes(onRoot().captureToImage(), y = 200)
            }
            runOnIdle { listState.requestScrollToItem(0, 5400) }
            waitForIdle()
            waitUntil(timeoutMillis = 10_000) {
                hasSharpBlackAndWhiteStripes(onRoot().captureToImage(), y = 400)
            }
        } finally {
            loader.shutdown()
            file.delete()
        }
    }

    @Test
    fun pagedFitWidthLongStripRendersSharpTilesAndSupportsMouseDragAndWheelWithoutCutout() =
        runSkikoComposeUiTest(size = Size(400f, 600f)) {
            val file1 = createLongStripPng()
            val file2 = createLongStripPng()
            val loader = ImageLoader.Builder(PlatformContext.INSTANCE).build()
            try {
                val pages = listOf(
                    ReaderPageEntry("c:0", "c", "Fixture", file1.path, 0, 2),
                    ReaderPageEntry("c:1", "c", "Fixture", file2.path, 1, 2),
                )
                lateinit var pagerState: PagerState
                var readyCount by mutableStateOf(0)
                setContent {
                    pagerState = rememberPagerState { 2 }
                    Box(Modifier.fillMaxSize().testTag("reader")) {
                        ReaderSpreadContent(
                            pages = pages,
                            spreads = readerSpreads(pages, false),
                            pager = pagerState,
                            rtl = false,
                            contentScale = ContentScale.FillWidth,
                            imageLoader = loader,
                            tools = ReaderToolsSettings(avoidImageCutout = false),
                            onForward = {},
                            onBackward = {},
                            onShowMenu = {},
                            onLongPress = {},
                            onInteraction = {},
                            onReady = { readyCount++ },
                            onDimensions = { _, _, _ -> },
                            onZoomAvailable = {},
                            commentContent = {},
                            imageQuality = windowsReaderImageQuality,
                        )
                    }
                }
                waitUntil(timeoutMillis = 10_000) { readyCount >= 1 }
                waitUntil(timeoutMillis = 10_000) {
                    hasSharpBlackAndWhiteStripes(onRoot().captureToImage(), y = 200)
                }

                // 1) 鼠标左键向上拖拽应纵向滚动长图且不翻页
                onNodeWithTag("reader").performMouseInput {
                    moveTo(Offset(200f, 500f))
                    press()
                    repeat(10) { advanceEventTime(16); moveBy(Offset(0f, -55f)) }
                    release()
                }
                waitForIdle()
                assertEquals(0, pagerState.currentPage)

                // 滚动离开顶部条纹带后应不再看到黑白条纹（进入中间纯绿区）
                waitUntil(timeoutMillis = 10_000) {
                    !hasSharpBlackAndWhiteStripes(onRoot().captureToImage(), y = 200)
                }

                // 2) 向下滚动鼠标滚轮在未滑到底前应继续纵向滚动而不翻页
                onNodeWithTag("reader").performMouseInput {
                    repeat(3) { scroll(1f) }
                }
                waitForIdle()
                assertEquals(0, pagerState.currentPage)

                // 3) 鼠标横向拖拽可正常翻到下一页
                onNodeWithTag("reader").performMouseInput {
                    moveTo(Offset(350f, 300f))
                    press()
                    repeat(6) { moveBy(Offset(-50f, 0f)) }
                    release()
                }
                waitForIdle()
                assertEquals(1, pagerState.currentPage)
            } finally {
                loader.shutdown()
                file1.delete()
                file2.delete()
            }
        }

    @Test
    fun continuousReaderSupportsMouseDragScrollBothUnzoomedAndZoomed() =
        runSkikoComposeUiTest(size = Size(400f, 600f)) {
            val file = createLongStripPng(width = 400, height = 8000)
            val loader = ImageLoader.Builder(PlatformContext.INSTANCE).build()
            try {
                val pages = listOf(ReaderPageEntry("c:0", "c", "Fixture", file.path, 0, 1))
                lateinit var listState: LazyListState
                lateinit var zoomState: ReaderZoomState
                var ready by mutableStateOf(false)
                setContent {
                    listState = rememberLazyListState()
                    Box(Modifier.fillMaxSize().testTag("reader")) {
                        ReaderContent(
                            pages = pages,
                            spreads = readerSpreads(pages, false),
                            onDimensions = { _, _, _ -> },
                            onZoomAvailable = { zoomState = it },
                            isContinuous = true,
                            isRtl = false,
                            contentScale = ContentScale.FillWidth,
                            pagerState = rememberPagerState { 1 },
                            listState = listState,
                            continuousNestedScrollConnection = remember { object : NestedScrollConnection {} },
                            onForward = {},
                            onBackward = {},
                            onShowMenu = {},
                            onImageLongPress = {},
                            onBottomAreaTap = {},
                            imageLoader = loader,
                            tools = ReaderToolsSettings(avoidImageCutout = false),
                            onUserInteraction = {},
                            commentContent = {},
                            onImageReady = { ready = true },
                            imageQuality = windowsReaderImageQuality,
                        )
                    }
                }
                waitUntil(timeoutMillis = 10_000) { ready }

                onNodeWithTag("reader").performMouseInput {
                    moveTo(Offset(200f, 500f))
                    press()
                    repeat(5) { moveBy(Offset(0f, -60f)) }
                    release()
                }
                waitForIdle()
                val afterFirstDrag = listState.firstVisibleItemScrollOffset
                assertTrue(afterFirstDrag > 0, "连续模式鼠标向上拖拽应向下滚动")
                assertTrue(listState.canScrollForward, "测试长图应仍有足够剩余滚动空间")

                onNodeWithTag("reader").performMouseInput { doubleClick(Offset(200f, 300f)) }
                waitForIdle()
                assertTrue(zoomState.zoomed)

                onNodeWithTag("reader").performMouseInput {
                    moveTo(Offset(200f, 500f))
                    press()
                    repeat(5) { moveBy(Offset(0f, -60f)) }
                    release()
                }
                waitForIdle()
                val afterZoomedUpDrag = listState.firstVisibleItemScrollOffset
                assertTrue(afterZoomedUpDrag > afterFirstDrag, "放大后连续模式仍应支持鼠标向上拖拽向下滚动: $afterZoomedUpDrag <= $afterFirstDrag")

                onNodeWithTag("reader").performMouseInput {
                    moveTo(Offset(200f, 150f))
                    press()
                    repeat(5) { moveBy(Offset(0f, 60f)) }
                    release()
                }
                waitForIdle()
                assertTrue(listState.firstVisibleItemScrollOffset < afterZoomedUpDrag, "放大后连续模式仍应支持鼠标向下拖拽向上滚动")
            } finally {
                loader.shutdown()
                file.delete()
            }
        }
}
