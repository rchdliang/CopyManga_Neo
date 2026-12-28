package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.reading.NovelTextDocument
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.PlatformContext
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import coil3.toUri
import com.rchdliang.copymanga_neo.data.storage.FileCacheStorage
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalAppImageLoader
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalUiPlatform
import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiBackEvent
import com.rchdliang.copymanga_neo.multiplatform.platform.DesktopPlatformHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class NovelIllustrationUiTest {
    private val image = NovelSection("image-a", "插图 A", 2, -1, -1, "https://unused.test/a.png")
    private val volume = NovelReadingVolume(NovelBook("book", "小说", "", emptyList()),
        NovelVolume("volume", "第一卷", 1, null, null), listOf(image),
        NovelTextDocument.decode("text".encodeToByteArray(), "utf-8"), emptyMap(), false)

    @Test fun gridOpensTheChosenImageAndRepresentsAnEmptyVolume() = runSkikoComposeUiTest(size = Size(320f, 580f)) {
        var images by mutableStateOf(listOf(image, image.copy(key = "image-b", name = "")))
        var opened: String? = null
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme { Column(Modifier.fillMaxSize()) {
                    NovelReaderImageHeader(images.size, false, {}, false, {})
                    NovelReaderImageGrid(volume, images) { opened = it }
                } }
            }
        }
        onNodeWithText("插图 2").performClick()
        runOnIdle { assertEquals("image-b", opened); images = emptyList() }
        onNodeWithText("本卷暂无插图").assertIsDisplayed()
        onNodeWithText("0 张").assertIsDisplayed()
        onNodeWithContentDescription("打包导出本卷全部插图").assertIsNotEnabled()
    }

    @Test fun backGestureClosesGalleryThenIllustrationSheet() = runSkikoComposeUiTest(size = Size(640f, 700f)) {
        val host = DesktopPlatformHost()
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE).build()
        val file = File(requireNotNull(NovelIllustrationUiTest::class.java.getResource("/sr/thin-lines-source.png")).toURI())
        val reader = volume.copy(cachedImages = mapOf(requireNotNull(image.image) to file.absolutePath))
        try {
            setContent {
                CompositionLocalProvider(LocalUiPlatform provides host, LocalNovelReaderPlatform provides host,
                    LocalAppImageLoader provides loader) {
                    MaterialTheme {
                        NovelReaderContent(NovelReaderState(reader = reader),
                            initiallyShowControls = true)
                    }
                }
            }
            onNodeWithText("插图").performClick()
            onNodeWithText(image.name).assertIsDisplayed()
            mainClock.autoAdvance = false
            onNodeWithText(image.name).performSemanticsAction(SemanticsActions.OnClick)
            mainClock.advanceTimeBy(500)
            onNodeWithContentDescription("关闭大图").assertIsDisplayed()
            val back = host.backDispatcher
            val swipe = UiBackEvent(.5f, fromLeft = true)
            runOnIdle { back.startGesture(swipe); back.cancelGesture() }
            onNodeWithContentDescription("关闭大图").assertIsDisplayed()
            runOnIdle { back.startGesture(swipe); assertTrue(back.commitGesture()) }
            mainClock.advanceTimeBy(500)
            mainClock.autoAdvance = true
            onNodeWithContentDescription("关闭大图").assertDoesNotExist()
            onNodeWithText(image.name).assertIsDisplayed()
            runOnIdle { back.startGesture(swipe); back.cancelGesture() }
            onNodeWithText("本卷插图").assertIsDisplayed()
            runOnIdle { back.startGesture(swipe); assertTrue(back.commitGesture()) }
            onNodeWithText("本卷插图").assertDoesNotExist()
            onNodeWithText("text").assertIsDisplayed()
        } finally {
            mainClock.autoAdvance = true
            loader.shutdown()
        }
    }

    @Test fun galleryAnimatesFromTheGridAndReturnsToTheVisibleCurrentThumbnail() = runSkikoComposeUiTest(size = Size(360f, 560f)) {
        val host = DesktopPlatformHost()
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE).build()
        val file = File(requireNotNull(NovelIllustrationUiTest::class.java.getResource("/sr/thin-lines-source.png")).toURI())
        val images = (1..16).map { image.copy(key = "image-$it", name = "插图 $it") }
        val reader = volume.copy(sections = images, cachedImages = mapOf(requireNotNull(image.image) to file.absolutePath))
        val viewport = SemanticsMatcher("大图视口") {
            it.config.getOrNull(SemanticsActions.OnClick)?.label == "显示或隐藏工具栏"
        }
        fun imageWidth(index: Int) =
            onNode(hasContentDescription(images[index].name) and hasAnyAncestor(viewport), useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot.width
        try {
            setContent {
                CompositionLocalProvider(LocalUiPlatform provides host, LocalNovelReaderPlatform provides host,
                    LocalAppImageLoader provides loader) {
                    MaterialTheme { NovelReaderContent(NovelReaderState(reader = reader),
                        actions = NovelReaderActions(illustrationBlur = false), initiallyShowControls = true) }
                }
            }
            onNodeWithText("插图").performClick()
            onNodeWithText(images.first().name).assertIsDisplayed()
            mainClock.autoAdvance = false
            onNodeWithText(images.first().name).performSemanticsAction(SemanticsActions.OnClick)
            mainClock.advanceTimeBy(96)
            val entering = imageWidth(0)
            mainClock.advanceTimeBy(400)
            val expanded = imageWidth(0)
            assertTrue(entering in 1f..<expanded, "Opening width: $entering, full width: $expanded")
            repeat(8) {
                onNodeWithContentDescription("下一张插图").performClick()
                mainClock.advanceTimeBy(500)
            }
            onNodeWithText("9 / 16").assertIsDisplayed()
            onNodeWithContentDescription("关闭大图").performSemanticsAction(SemanticsActions.OnClick)
            mainClock.advanceTimeBy(176)
            val exiting = imageWidth(8)
            assertTrue(exiting in 1f..<expanded, "Closing width: $exiting, full width: $expanded")
            mainClock.advanceTimeBy(400)
            mainClock.autoAdvance = true
            onNodeWithContentDescription("关闭大图").assertDoesNotExist()
            onNodeWithText(images[8].name).assertIsDisplayed()
        } finally {
            mainClock.autoAdvance = true
            loader.shutdown()
        }
    }

    @Test fun sheetRetainsItsScrollOffsetUntilTheReaderChangesChapter() = runSkikoComposeUiTest(size = Size(360f, 560f)) {
        val host = DesktopPlatformHost()
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE).build()
        val file = File(requireNotNull(NovelIllustrationUiTest::class.java.getResource("/sr/thin-lines-source.png")).toURI())
        val images = (1..32).map { image.copy(key = "image-$it", name = "插图 $it") }
        val chapters = listOf(NovelSection("a", "第一章", 1, 0, 39, null), NovelSection("b", "第二章", 1, 40, 79, null))
        val reader = volume.copy(
            sections = chapters + images,
            document = NovelTextDocument.decode((0..79).joinToString("\n") { "正文第 $it 行" }.encodeToByteArray(), "UTF-8"),
            cachedImages = mapOf(requireNotNull(image.image) to file.absolutePath)
        )
        fun showReaderControls() {
            onNode(SemanticsMatcher("显示阅读菜单") { node ->
                node.config.getOrNull(SemanticsActions.CustomActions)?.any { it.label == "显示阅读菜单" } == true
            }, useUnmergedTree = true).performTouchInput { click(center) }
        }
        fun closeSheet() {
            runOnIdle { assertTrue(host.backDispatcher.dispatchBack()) }
            onNodeWithText("本卷插图").assertDoesNotExist()
        }
        try {
            setContent {
                CompositionLocalProvider(LocalUiPlatform provides host, LocalNovelReaderPlatform provides host,
                    LocalAppImageLoader provides loader) {
                    MaterialTheme { NovelReaderContent(NovelReaderState(reader = reader),
                        initiallyShowControls = true) }
                }
            }
            onNodeWithText("插图").performClick()
            val grid = onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText(images.first().name)))
            grid.performScrollToIndex(12)
            val scrolledGrid = onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText(images[12].name)))
            scrolledGrid.performSemanticsAction(SemanticsActions.ScrollBy) { assertTrue(it(0f, 46f)) }
            val caption = onNodeWithText(images[12].name, useUnmergedTree = true)
            val top = caption.getUnclippedBoundsInRoot().top
            closeSheet()
            showReaderControls()
            onNodeWithText("插图").performClick()
            caption.assertIsDisplayed()
            assertEquals(top, caption.getUnclippedBoundsInRoot().top)
            closeSheet()
            showReaderControls()
            onNodeWithContentDescription("下一章 / 下一卷").performClick()
            showReaderControls()
            onNodeWithText("第二章").assertIsDisplayed()
            onNodeWithText("插图").performClick()
            onNodeWithText(images.first().name).assertIsDisplayed()
        } finally { loader.shutdown() }
    }

    @Test fun blurChangesOnlyImagePixelsAndLeavesCaptionClear() = runSkikoComposeUiTest(size = Size(400f, 500f)) {
        var blurred by mutableStateOf(false)
        var exported = false
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalDensity provides Density(1f)) {
                MaterialTheme {
                    Surface {
                        Column(Modifier.fillMaxSize()) {
                            NovelReaderImageHeader(1, blurred, { blurred = it }, false, { exported = true })
                            NovelReaderImageGrid(volume, volume.sections, blurred) {}
                        }
                    }
                }
            }
        }
        val clear = onRoot().captureToImage().toPixelMap()
        onNodeWithText("本卷插图").assertIsDisplayed()
        onNodeWithText("1 张").assertIsDisplayed()
        val caption = onNodeWithText("插图 A", useUnmergedTree = true).getBoundsInRoot()
        onNodeWithContentDescription("模糊本书插图预览").performClick()
        onNodeWithContentDescription("关闭本书插图预览模糊").assertIsDisplayed()
        val blurredPixels = onRoot().captureToImage().toPixelMap()
        for ((name, pixels) in listOf("preview-blur" to blurredPixels, "preview-clear" to clear)) {
            val target = File("build/reports/novel-illustrations/$name.png")
            target.parentFile.mkdirs()
            val bitmap = BufferedImage(pixels.width, pixels.height, BufferedImage.TYPE_INT_ARGB)
            for (y in 0 until pixels.height) for (x in 0 until pixels.width)
                bitmap.setRGB(x, y, pixels[x, y].toArgb())
            ImageIO.write(bitmap, "png", target)
        }
        var differences = 0
        for (y in 100 until 220) for (x in 35 until 145) {
            if (clear[x, y] != blurredPixels[x, y]) differences++
        }
        assertTrue(differences > 100)
        var maximumDifference = 0f
        for (y in caption.top.value.toInt() until caption.bottom.value.toInt()) {
            for (x in caption.left.value.toInt() until caption.right.value.toInt()) {
                val before = clear[x, y]
                val after = blurredPixels[x, y]
                val difference = maxOf(kotlin.math.abs(before.red - after.red),
                    kotlin.math.abs(before.green - after.green), kotlin.math.abs(before.blue - after.blue))
                maximumDifference = maxOf(maximumDifference, difference)
            }
        }
        assertTrue(maximumDifference <= 2f / 255f + .00001f, "Caption difference: $maximumDifference")
        onNodeWithContentDescription("打包导出本卷全部插图").performClick()
        assertTrue(exported)
        onNodeWithContentDescription("关闭").assertDoesNotExist()
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class, ExperimentalCoroutinesApi::class)
    @Test fun nativePinchReloadsTheLocalIllustrationAndDisablesPaging() = runTest {
        val file = Files.createTempFile("novel-illustration-", ".png")
        ImageIO.write(BufferedImage(1200, 1200, BufferedImage.TYPE_INT_RGB), "png", file.toFile())
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val decoded = mutableListOf<Int>()
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE).coroutineContext(dispatcher)
            .components {
                add(Interceptor { chain ->
                    chain.proceed().also { if (it is SuccessResult) decoded += it.image.width }
                })
            }.build()
        val cached = volume.copy(cachedImages = mapOf(requireNotNull(image.image) to file.toString()))
        val scene = ImageComposeScene(640, 500, coroutineContext = coroutineContext) {
            CompositionLocalProvider(LocalAppImageLoader provides loader) {
                MaterialTheme { NovelReaderGallery(cached, listOf(image, image.copy(key = "b")), image.key) {} }
            }
        }
        var frame = 0L
        fun settle() { repeat(6) { runCurrent(); frame += 16_000_000; scene.render(frame).close(); runCurrent() } }
        fun scrollable(node: SemanticsNode): Boolean =
            node.config.contains(SemanticsActions.ScrollBy) || node.children.any(::scrollable)
        fun pagingEnabled() = scene.semanticsOwners.any { scrollable(it.rootSemanticsNode) }
        fun pinch(factor: Float, ctrl: Boolean) {
            for (type in listOf(PointerEventType.ScaleStart, PointerEventType.ScaleChange, PointerEventType.ScaleEnd)) {
                scene.sendPointerEvent(type, listOf(ComposeScenePointer(PointerId(1), Offset(320f, 250f),
                    false, PointerType.Mouse)), keyboardModifiers = PointerKeyboardModifiers(isCtrlPressed = ctrl),
                    timeMillis = frame / 1_000_000, scaleGestureFactor = if (type == PointerEventType.ScaleChange) factor else 1f)
                settle()
            }
        }
        try {
            settle()
            assertTrue(pagingEnabled())
            val initialWidth = decoded.last()
            assertTrue(initialWidth in 1 until 600)
            for (ctrl in listOf(false, true)) {
                pinch(2f, ctrl)
                assertFalse(pagingEnabled())
                advanceTimeBy(150)
                settle()
                assertTrue(decoded.max() >= initialWidth * 2 - 1)
                pinch(.5f, ctrl)
                assertTrue(pagingEnabled())
            }
        } finally {
            scene.close()
            loader.shutdown()
            Dispatchers.resetMain()
            Files.deleteIfExists(file)
        }
    }

    @Test fun doubleTapKeepsTheTouchedDetailInPlaceAndSingleTapTogglesTheDock() = runSkikoComposeUiTest(size = Size(640f, 480f)) {
        val file = Files.createTempFile("gallery-focus-", ".png")
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE).build()
        try {
            val sample = BufferedImage(640, 480, BufferedImage.TYPE_INT_RGB)
            val graphics = sample.createGraphics()
            graphics.color = java.awt.Color.BLUE
            graphics.fillRect(0, 0, 224, 480)
            graphics.color = java.awt.Color.YELLOW
            graphics.fillRect(224, 0, 416, 480)
            graphics.dispose()
            ImageIO.write(sample, "png", file.toFile())
            val cached = volume.copy(cachedImages = mapOf(requireNotNull(image.image) to file.toString()))
            setContent {
                CompositionLocalProvider(LocalAppImageLoader provides loader) {
                    MaterialTheme { NovelReaderGallery(cached, listOf(image), image.key) {} }
                }
            }
            val viewport = onNode(SemanticsMatcher("插图手势区域") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == "显示或隐藏工具栏"
            })
            waitUntil(timeoutMillis = 10_000) { viewport.captureToImage().toPixelMap()[320, 240].red > .9f }
            viewport.performTouchInput { doubleClick(Offset(128f, 240f)) }
            onNodeWithContentDescription("关闭大图").assertDoesNotExist()
            val pixels = viewport.captureToImage().toPixelMap()
            assertTrue(pixels[128, 240].blue > .9f && pixels[320, 240].blue > .9f)
            viewport.performTouchInput { click(center) }
            mainClock.advanceTimeBy(500)
            onNodeWithContentDescription("关闭大图").assertIsDisplayed()
            viewport.performTouchInput { click(center) }
            mainClock.advanceTimeBy(500)
            onNodeWithContentDescription("关闭大图").assertDoesNotExist()
            viewport.performTouchInput { doubleClick(center) }
            onNodeWithContentDescription("关闭大图").assertIsDisplayed()
            assertTrue(viewport.captureToImage().toPixelMap()[320, 240].red > .9f)
        } finally {
            loader.shutdown()
            Files.deleteIfExists(file)
        }
    }

    @Test fun onlyTapsOutsideTheScaledArtworkReturnFromTheGallery() = runSkikoComposeUiTest(size = Size(640f, 480f)) {
        val file = Files.createTempFile("gallery-letterbox-", ".png")
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE).build()
        try {
            val sample = BufferedImage(640, 120, BufferedImage.TYPE_INT_RGB)
            sample.createGraphics().apply {
                color = java.awt.Color.YELLOW
                fillRect(240, 0, 160, 120)
                dispose()
            }
            ImageIO.write(sample, "png", file.toFile())
            val cached = volume.copy(cachedImages = mapOf(requireNotNull(image.image) to file.toString()))
            var closed = false
            setContent {
                CompositionLocalProvider(LocalAppImageLoader provides loader) {
                    MaterialTheme { NovelReaderGallery(cached, listOf(image), image.key) { closed = true } }
                }
            }
            val viewport = onNode(SemanticsMatcher("插图手势区域") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == "显示或隐藏工具栏"
            })
            waitUntil(timeoutMillis = 10_000) { viewport.captureToImage().toPixelMap()[320, 240].red > .9f }
            viewport.performTouchInput { doubleClick(center) }
            // This point was letterboxed at 1x and is now a black pixel inside the 2.5x image.
            viewport.performTouchInput { click(Offset(40f, 150f)) }
            mainClock.advanceTimeBy(500)
            onNodeWithContentDescription("关闭大图").assertIsDisplayed()
            assertFalse(closed)
            viewport.performTouchInput { click(Offset(320f, 20f)) }
            mainClock.advanceTimeBy(750)
            runOnIdle { assertTrue(closed) }
        } finally {
            loader.shutdown()
            Files.deleteIfExists(file)
        }
    }

    @Test fun peekHoldsTheTextUntilReleaseAndBothControlsHideWhenIdle() = runSkikoComposeUiTest(size = Size(640f, 700f)) {
        val host = DesktopPlatformHost()
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE).build()
        val file = File(requireNotNull(NovelIllustrationUiTest::class.java.getResource("/sr/thin-lines-source.png")).toURI())
        val reader = volume.copy(cachedImages = mapOf(requireNotNull(image.image) to file.absolutePath))
        try {
            setContent {
                CompositionLocalProvider(LocalUiPlatform provides host, LocalNovelReaderPlatform provides host,
                    LocalAppImageLoader provides loader) {
                    MaterialTheme { NovelReaderContent(NovelReaderState(reader = reader),
                        initiallyShowControls = true) }
                }
            }
            onNodeWithText("插图").performClick()
            onNodeWithText(image.name).assertIsDisplayed()
            // Sample the open gallery before its idle timer starts hiding the controls.
            mainClock.autoAdvance = false
            onNodeWithText(image.name).performSemanticsAction(SemanticsActions.OnClick)
            mainClock.advanceTimeBy(500)
            onNodeWithText("按住看正文").assertDoesNotExist()
            onNodeWithContentDescription("按住看正文").performTouchInput { down(center) }
            mainClock.advanceTimeBy(4500)
            onNodeWithText("松开恢复大图").assertDoesNotExist()
            onNodeWithContentDescription("松开恢复大图").assertIsDisplayed()
            onNodeWithContentDescription("关闭大图").assertDoesNotExist()
            onNodeWithContentDescription("松开恢复大图").performTouchInput { up() }
            mainClock.advanceTimeBy(2350)
            val toolbarBack = onNodeWithContentDescription("关闭大图")
            val peekButton = onNodeWithContentDescription("按住看正文")
            val toolbarTop = toolbarBack.fetchSemanticsNode().boundsInRoot.top
            val buttonLeft = peekButton.fetchSemanticsNode().boundsInRoot.left
            mainClock.advanceTimeBy(240)
            assertTrue(toolbarBack.fetchSemanticsNode().boundsInRoot.top > toolbarTop)
            assertTrue(peekButton.fetchSemanticsNode().boundsInRoot.left > buttonLeft)
            mainClock.advanceTimeBy(240)
            onNodeWithContentDescription("关闭大图").assertDoesNotExist()
            onNodeWithContentDescription("按住看正文").assertDoesNotExist()
            val viewport = onNode(SemanticsMatcher("插图手势区域") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == "显示或隐藏工具栏"
            })
            viewport.performTouchInput { click(center) }
            mainClock.advanceTimeBy(500)
            onNodeWithContentDescription("关闭大图").assertIsDisplayed()
            onNodeWithContentDescription("按住看正文").assertIsDisplayed()
        } finally {
            loader.shutdown()
        }
    }

    @Test fun undecodableCachedIllustrationFallsBackToItsOriginalSource() = runSkikoComposeUiTest {
        val broken = Files.createTempFile("novel-unreadable-", ".png")
        Files.write(broken, byteArrayOf(1, 2, 3))
        val fixture = File(requireNotNull(NovelIllustrationUiTest::class.java.getResource("/sr/thin-lines-source.png")).toURI())
        val original = FileCacheStorage(fixture.parent).imageLocation(fixture.name)
        assertEquals("file", original.toUri().scheme)
        val section = image.copy(image = original)
        val cached = volume.copy(sections = listOf(section), cachedImages = mapOf(original to broken.toString()))
        val attempts = CopyOnWriteArrayList<String>()
        var decoded = false
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE).components {
            add(Interceptor { chain ->
                attempts += chain.request.data.toString()
                chain.proceed()
            })
        }.build()
        try {
            setContent {
                CompositionLocalProvider(LocalAppImageLoader provides loader) {
                    MaterialTheme { NovelReaderImage(cached, section, Modifier.fillMaxSize(), onDecodedSize = { decoded = true }) }
                }
            }
            waitUntil(timeoutMillis = 10_000) { decoded }
            assertEquals(2, attempts.size)
            assertEquals(original, attempts.last())
        } finally { loader.shutdown(); Files.deleteIfExists(broken) }
    }

    @Test fun returningFromGalleryReusesTheFilteredGridThumbnail() = runSkikoComposeUiTest(size = Size(640f, 500f)) {
        val file = File(requireNotNull(NovelIllustrationUiTest::class.java.getResource("/sr/thin-lines-source.png")).toURI())
        val cached = volume.copy(cachedImages = mapOf(requireNotNull(image.image) to file.absolutePath))
        val loads = CopyOnWriteArrayList<SuccessResult>()
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE).components {
            add(Interceptor { chain ->
                chain.proceed().also { result -> if (result is SuccessResult) loads += result }
            })
        }.build()
        try {
            setContent {
                var opened by remember { mutableStateOf<String?>(null) }
                val host = remember { DesktopPlatformHost() }
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalUiPlatform provides host,
                    LocalAppImageLoader provides loader,
                ) {
                    MaterialTheme {
                        val selected = opened
                        if (selected == null) {
                            Column(Modifier.fillMaxSize()) {
                                NovelReaderImageGrid(cached, cached.sections) { opened = it }
                            }
                        } else {
                            NovelReaderGallery(cached, cached.sections, selected) { opened = null }
                        }
                    }
                }
            }
            waitUntil(timeoutMillis = 10_000) { loads.isNotEmpty() }
            val preview = loads.last()
            onNodeWithText(image.name).performClick()
            waitUntil(timeoutMillis = 10_000) { loads.last().image.width > preview.image.width }
            val fullSize = loads.last()
            val count = loads.size
            // Click while the controls are visible, before advancing through the close animation.
            mainClock.autoAdvance = false
            mainClock.advanceTimeByFrame()
            onNodeWithContentDescription("关闭大图").performClick()
            mainClock.advanceTimeBy(400)
            mainClock.autoAdvance = true
            waitUntil(timeoutMillis = 10_000) { loads.size > count }
            val returned = loads.last()
            assertEquals(preview.image.width, returned.image.width, "Gallery width: ${fullSize.image.width}")
            assertEquals(DataSource.MEMORY_CACHE, returned.dataSource)
            assertSame(preview.image, returned.image)
        } finally {
            loader.shutdown()
        }
    }

    @Test fun gallerySavesSelectedImageAndHasNoResetAction() = runSkikoComposeUiTest(size = Size(640f, 500f)) {
        var saved: NovelSection? = null
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme {
                    NovelReaderGallery(volume, volume.sections, image.key, onSave = { saved = it }) {}
                }
            }
        }
        // Inspect the visible toolbar before the gallery's idle timer can hide its actions.
        onNodeWithContentDescription("另存为当前插图").assertIsDisplayed()
        mainClock.autoAdvance = false
        onNodeWithContentDescription("另存为当前插图").performClick()
        mainClock.advanceTimeByFrame()
        assertEquals(image, saved)
        onNodeWithContentDescription("另存为当前插图").assertIsDisplayed()
        onNodeWithContentDescription("重置缩放").assertDoesNotExist()
    }
}
