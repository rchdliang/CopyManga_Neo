package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.annotation.ExperimentalCoilApi
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.intercept.Interceptor
import coil3.network.NetworkClient
import coil3.network.NetworkFetcher
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.NetworkResponseBody
import coil3.request.SuccessResult
import coil3.request.CachePolicy
import com.rchdliang.copymanga_neo.data.storage.FileCacheStorage
import kotlinx.coroutines.CompletableDeferred
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import okio.Buffer
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class BookCoverDialogTest {
    @Test fun holdingCoverOpensMenuForOriginalAndSingleCenterTapExitsAfterRefresh() =
        runSkikoComposeUiTest(size = Size(540f, 740f)) {
            val fixture = requireNotNull(javaClass.getResource("/sr/thin-lines-source.png"))
            val original = java.nio.file.Paths.get(fixture.toURI()).toUri().toString()
            val thumbnail = "$original.328x422.jpg"
            val policies = CopyOnWriteArrayList<CachePolicy>()
            val loader = ImageLoader.Builder(PlatformContext.INSTANCE).components {
                add(Interceptor { chain ->
                    chain.proceed().also { if (it is SuccessResult) policies += chain.request.diskCachePolicy }
                })
            }.build()
            try {
                setContent {
                    var open by remember { mutableStateOf(true) }
                    val menu: BookCoverMenu = { _, source, refresh, _ ->
                        TextButton(onClick = refresh) { Text("刷新 $source") }
                    }
                    CompositionLocalProvider(LocalAppImageLoader provides loader, LocalBookCoverMenu provides menu) {
                        val prefetched = rememberDetailCoverOriginal(thumbnail)
                        if (open) BookCoverDialog("作品", thumbnail, null, null, null, prefetched, onDismiss = { open = false })
                    }
                }
                waitUntil(timeoutMillis = 10_000) { policies.isNotEmpty() }
                val artwork = onNodeWithContentDescription("作品", useUnmergedTree = true)
                artwork.performTouchInput { longClick(center) }
                onNodeWithText("刷新 $original").assertIsDisplayed().performClick()
                waitUntil(timeoutMillis = 10_000) { policies.size >= 2 }
                assertEquals(listOf(CachePolicy.ENABLED, CachePolicy.WRITE_ONLY), policies.toList())
                artwork.performTouchInput { click(center) }
                artwork.assertDoesNotExist()
            } finally {
                loader.shutdown()
            }
        }

    @OptIn(ExperimentalCoilApi::class)
    @Test fun reopeningAnActiveDetailReusesTheOriginalFromDiskWithoutOpeningTheDialog() =
        runSkikoComposeUiTest(size = Size(540f, 740f)) {
            val directory = Files.createTempDirectory("cover-cache-")
            val disk = DiskCache.Builder().directory(directory.toString().toPath()).build()
            val bytes = requireNotNull(javaClass.getResourceAsStream("/sr/thin-lines-source.png")).use { it.readBytes() }
            val downloads = CopyOnWriteArrayList<String>()
            val sources = CopyOnWriteArrayList<DataSource>()
            val network = object : NetworkClient {
                override suspend fun <T> executeRequest(request: NetworkRequest, block: suspend (NetworkResponse) -> T): T {
                    downloads += request.url
                    return NetworkResponseBody(Buffer().write(bytes)).use { block(NetworkResponse(body = it)) }
                }
            }
            val loader = ImageLoader.Builder(PlatformContext.INSTANCE).diskCache(disk).components {
                add(NetworkFetcher.Factory(networkClient = { network }))
                add(Interceptor { chain ->
                    chain.proceed().also { if (it is SuccessResult) sources += it.dataSource }
                })
            }.build()
            val original = "https://covers.test/book/sample.png"
            var active by mutableStateOf(true)
            try {
                setContent {
                    CompositionLocalProvider(LocalAppImageLoader provides loader, LocalRouteActive provides active) {
                        rememberDetailCoverOriginal("$original.328x422.jpg")
                    }
                }
                waitUntil(timeoutMillis = 10_000) { sources.isNotEmpty() }
                runOnIdle { active = false }
                waitForIdle()
                loader.memoryCache?.clear()
                runOnIdle { active = true }
                waitUntil(timeoutMillis = 10_000) { sources.size == 2 }
                assertEquals(listOf(original), downloads.toList())
                assertEquals(listOf(DataSource.NETWORK, DataSource.DISK), sources.toList())
            } finally {
                loader.shutdown()
                disk.shutdown()
                directory.toFile().deleteRecursively()
            }
        }

    @Test fun lateLandscapeOriginalBlendsWithPortraitCropAndClosesSmoothly() =
        runSkikoComposeUiTest(size = Size(540f, 740f)) {
            val file = Files.createTempFile("landscape-cover", ".png")
            val original = BufferedImage(80, 40, BufferedImage.TYPE_INT_RGB)
            for (y in 0 until original.height) for (x in 0 until original.width) {
                original.setRGB(x, y, if (x in 20 until 60) 0x0000ff else 0x00ff00)
            }
            ImageIO.write(original, "png", file.toFile())
            val thumbnail = ImageBitmap(180, 240)
            Canvas(thumbnail).drawRect(Rect(0f, 0f, 180f, 240f), Paint().apply { color = Color.Red })
            val releaseOriginal = CompletableDeferred<Unit>()
            val loader = ImageLoader.Builder(PlatformContext.INSTANCE).components {
                add(Interceptor { chain -> releaseOriginal.await(); chain.proceed() })
            }.build()
            val art = onNodeWithContentDescription("封面", useUnmergedTree = true)
            fun centerColor(): Color {
                val pixels = art.captureToImage().toPixelMap()
                return pixels[pixels.width / 2, pixels.height / 2]
            }
            fun mixed(color: Color) = color.red in 0.04f..0.96f && color.blue in 0.04f..0.96f
            try {
                setContent {
                    var open by remember { mutableStateOf(true) }
                    CompositionLocalProvider(LocalAppImageLoader provides loader) {
                        if (open) BookCoverDialog("封面", file.toUri().toString(), null, null,
                            remember { BitmapPainter(thumbnail) }, onDismiss = { open = false })
                    }
                }
                art.assertIsDisplayed()
                val portraitHeight = art.fetchSemanticsNode().boundsInRoot.height
                assertTrue(centerColor().red > .98f)
                mainClock.autoAdvance = false
                releaseOriginal.complete(Unit)
                waitUntil(timeoutMillis = 10_000) {
                    mainClock.advanceTimeByFrame()
                    mixed(centerColor())
                }
                val intermediateHeight = art.fetchSemanticsNode().boundsInRoot.height
                mainClock.advanceTimeBy(400)
                val pixels = art.captureToImage().toPixelMap()
                assertTrue(pixels[pixels.width / 2, pixels.height / 2].blue > .98f)
                assertTrue(pixels[pixels.width / 10, pixels.height / 2].green > .98f)
                assertTrue(intermediateHeight > art.fetchSemanticsNode().boundsInRoot.height && intermediateHeight < portraitHeight)
                onNode(SemanticsMatcher("关闭封面") {
                    it.config.getOrNull(SemanticsActions.OnClick)?.label == "返回详情页"
                }).performSemanticsAction(SemanticsActions.OnClick)
                mainClock.advanceTimeBy(96)
                assertTrue(mixed(centerColor()))
                mainClock.advanceTimeBy(400)
                art.assertDoesNotExist()
            } finally {
                mainClock.autoAdvance = true
                releaseOriginal.complete(Unit)
                loader.shutdown()
                Files.deleteIfExists(file)
            }
        }

    @Test fun activeDetailPrefetchesOnceAndOpeningWhileLoadingKeepsTheThumbnailOnFailure() =
        runSkikoComposeUiTest(size = Size(540f, 740f)) {
            val directory = Files.createTempDirectory("detail-cover-")
            val thumbFile = directory.resolve("sample.png.328x422.jpg")
            val files = FileCacheStorage(directory.toString())
            val thumbnail = files.imageLocation(thumbFile.fileName.toString())
            val original = files.imageLocation("sample.png")
            var active by mutableStateOf(false)
            val releaseOriginal = CompletableDeferred<Unit>()
            val attempts = CopyOnWriteArrayList<String>()
            val requests = CopyOnWriteArrayList<Pair<String, Boolean>>()
            val loader = ImageLoader.Builder(PlatformContext.INSTANCE).components {
                add(Interceptor { chain ->
                    val url = chain.request.data.toString()
                    attempts += url
                    if (url == original) releaseOriginal.await()
                    chain.proceed().also { requests += url to (it is SuccessResult) }
                })
            }.build()
            val open = SemanticsMatcher("全屏查看封面") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == "全屏查看封面"
            }
            val close = SemanticsMatcher("返回详情页") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == "返回详情页"
            }
            val artwork = hasContentDescription("作品") and hasAnyAncestor(close)
            try {
                requireNotNull(javaClass.getResourceAsStream("/sr/thin-lines-source.png")).use { Files.copy(it, thumbFile) }
                setContent {
                    CompositionLocalProvider(LocalAppImageLoader provides loader, LocalRouteActive provides active) {
                        MaterialTheme {
                            val fullCover = rememberDetailCoverOriginal(thumbnail)
                            BookDetailHeader("作品", thumbnail, emptyList(), "连载中", "", prefetchedCover = fullCover)
                        }
                    }
                }
                waitUntil(timeoutMillis = 10_000) { requests.isNotEmpty() }
                assertEquals(listOf(thumbnail to true), requests.toList())
                assertEquals(listOf(thumbnail), attempts.toList())
                runOnIdle { active = true }
                waitUntil(timeoutMillis = 10_000) { original in attempts }
                mainClock.autoAdvance = false
                onNode(open).performSemanticsAction(SemanticsActions.OnClick)
                mainClock.advanceTimeBy(100)
                val entering = onNode(artwork, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                mainClock.advanceTimeBy(400)
                val expanded = onNode(artwork, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                assertTrue(entering.width < expanded.width && entering.center.y < expanded.center.y)
                mainClock.autoAdvance = true
                releaseOriginal.complete(Unit)
                waitUntil(timeoutMillis = 10_000) { original to false in requests }
                onNode(artwork, useUnmergedTree = true).assertIsDisplayed()
                assertEquals(1, attempts.count { it == original })
                onNode(close).performSemanticsAction(SemanticsActions.OnClick)
                onNode(close).assertDoesNotExist()
                onNode(open).assertIsDisplayed()
            } finally {
                mainClock.autoAdvance = true
                releaseOriginal.complete(Unit)
                loader.shutdown()
                Files.deleteIfExists(thumbFile)
                Files.deleteIfExists(directory)
            }
        }
}
