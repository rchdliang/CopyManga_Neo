package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.size.Dimension
import coil3.size.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import okio.Path
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal const val READER_TILE_MAX_PIXELS = 2048
internal const val READER_TILE_MAX_CACHED = 8

internal interface ReaderTileSource {
    val sourceWidth: Int
    val sourceHeight: Int

    suspend fun decodeTile(
        srcLeft: Int,
        srcTop: Int,
        srcRight: Int,
        srcBottom: Int,
        targetWidth: Int,
        targetHeight: Int,
    ): ImageBitmap?

    fun close()
}

internal expect fun openReaderTileSource(path: Path): ReaderTileSource?

/** 仅当整图被 Coil/平台上限降采样到低于目标阅读尺寸时才启用分块解码。 */
internal fun readerImageNeedsTiling(
    decodedWidth: Int,
    decodedHeight: Int,
    isSampled: Boolean,
    requestedSize: Size,
): Boolean {
    if (!isSampled || decodedWidth <= 0 || decodedHeight <= 0) return false
    val reqWidth = (requestedSize.width as? Dimension.Pixels)?.px
    val reqHeight = (requestedSize.height as? Dimension.Pixels)?.px
    val underWidth = reqWidth != null && decodedWidth + 2 < reqWidth
    val underHeight = reqHeight != null && decodedHeight + 2 < reqHeight
    return when {
        reqWidth != null && reqHeight == null -> underWidth
        reqWidth == null && reqHeight != null -> underHeight
        reqWidth != null && reqHeight != null -> underWidth && underHeight
        else -> false
    }
}

internal data class ReaderTileKey(
    val col: Int,
    val row: Int,
    val scalePermille: Int,
    val srcLeft: Int,
    val srcTop: Int,
    val srcRight: Int,
    val srcBottom: Int,
    val targetWidth: Int,
    val targetHeight: Int,
)

internal data class ReaderDrawnImageRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)

internal fun computeDrawnImageRect(
    layoutSize: IntSize,
    sourceWidth: Int,
    sourceHeight: Int,
    contentScale: ContentScale,
    alignment: Alignment,
    layoutDirection: LayoutDirection,
): ReaderDrawnImageRect {
    if (layoutSize.width <= 0 || layoutSize.height <= 0 || sourceWidth <= 0 || sourceHeight <= 0) {
        return ReaderDrawnImageRect(0f, 0f, 0f, 0f)
    }
    val srcSize = ComposeSize(sourceWidth.toFloat(), sourceHeight.toFloat())
    val dstSize = ComposeSize(layoutSize.width.toFloat(), layoutSize.height.toFloat())
    val factor = contentScale.computeScaleFactor(srcSize, dstSize)
    val drawnWidth = srcSize.width * factor.scaleX
    val drawnHeight = srcSize.height * factor.scaleY
    val offset = alignment.align(
        IntSize(drawnWidth.roundToInt(), drawnHeight.roundToInt()),
        layoutSize,
        layoutDirection,
    )
    return ReaderDrawnImageRect(offset.x.toFloat(), offset.y.toFloat(), drawnWidth, drawnHeight)
}

internal fun quantizeTileScale(displayedWidthPx: Float, sourceWidth: Int): Float {
    if (sourceWidth <= 0 || displayedWidthPx <= 0f || !displayedWidthPx.isFinite()) return 1f
    val raw = (displayedWidthPx / sourceWidth.toFloat()).coerceIn(0.05f, 1f)
    return (ceil(raw * 4f) / 4f).coerceIn(0.25f, 1f)
}

internal fun planVisibleReaderTiles(
    sourceWidth: Int,
    sourceHeight: Int,
    drawnRect: ReaderDrawnImageRect,
    visibleLocalRect: Rect,
    effectiveScale: Float,
): List<ReaderTileKey> {
    if (sourceWidth <= 0 || sourceHeight <= 0) return emptyList()
    if (drawnRect.width <= 0f || drawnRect.height <= 0f) return emptyList()
    if (visibleLocalRect.width <= 0f || visibleLocalRect.height <= 0f) return emptyList()

    val drawnRight = drawnRect.left + drawnRect.width
    val drawnBottom = drawnRect.top + drawnRect.height
    val interLeft = max(visibleLocalRect.left, drawnRect.left)
    val interTop = max(visibleLocalRect.top, drawnRect.top)
    val interRight = min(visibleLocalRect.right, drawnRight)
    val interBottom = min(visibleLocalRect.bottom, drawnBottom)
    if (interRight <= interLeft || interBottom <= interTop) return emptyList()

    val targetScale = quantizeTileScale(drawnRect.width * effectiveScale, sourceWidth)
    val scalePermille = (targetScale * 1000f).roundToInt()

    val srcTileW = (READER_TILE_MAX_PIXELS / targetScale).toInt().coerceIn(256, sourceWidth)
    val srcTileH = (READER_TILE_MAX_PIXELS / targetScale).toInt().coerceIn(256, sourceHeight)
    val padX = srcTileW / 2
    val padY = srcTileH / 2

    val visSrcLeft = ((interLeft - drawnRect.left) / drawnRect.width * sourceWidth).toInt()
    val visSrcTop = ((interTop - drawnRect.top) / drawnRect.height * sourceHeight).toInt()
    val visSrcRight = ceil((interRight - drawnRect.left) / drawnRect.width * sourceWidth).toInt()
    val visSrcBottom = ceil((interBottom - drawnRect.top) / drawnRect.height * sourceHeight).toInt()

    val paddedLeft = (visSrcLeft - padX).coerceIn(0, sourceWidth - 1)
    val paddedTop = (visSrcTop - padY).coerceIn(0, sourceHeight - 1)
    val paddedRight = (visSrcRight + padX).coerceIn(paddedLeft + 1, sourceWidth)
    val paddedBottom = (visSrcBottom + padY).coerceIn(paddedTop + 1, sourceHeight)

    val colStart = paddedLeft / srcTileW
    val colEnd = (paddedRight - 1) / srcTileW
    val rowStart = paddedTop / srcTileH
    val rowEnd = (paddedBottom - 1) / srcTileH

    val visCenterX = (visSrcLeft + visSrcRight) / 2f
    val visCenterY = (visSrcTop + visSrcBottom) / 2f

    val candidates = ArrayList<Pair<Float, ReaderTileKey>>()
    for (row in rowStart..rowEnd) {
        val top = row * srcTileH
        val bottom = min(sourceHeight, top + srcTileH)
        for (col in colStart..colEnd) {
            val left = col * srcTileW
            val right = min(sourceWidth, left + srcTileW)
            val targetW = ceil((right - left) * targetScale).toInt().coerceIn(1, READER_TILE_MAX_PIXELS)
            val targetH = ceil((bottom - top) * targetScale).toInt().coerceIn(1, READER_TILE_MAX_PIXELS)
            val cx = (left + right) / 2f
            val cy = (top + bottom) / 2f
            val dx = cx - visCenterX
            val dy = cy - visCenterY
            val distanceSq = dx * dx + dy * dy
            candidates += distanceSq to ReaderTileKey(
                col = col,
                row = row,
                scalePermille = scalePermille,
                srcLeft = left,
                srcTop = top,
                srcRight = right,
                srcBottom = bottom,
                targetWidth = targetW,
                targetHeight = targetH,
            )
        }
    }
    candidates.sortBy { it.first }
    return candidates.take(READER_TILE_MAX_CACHED).map { it.second }
}

internal data class ViewportSnapshot(
    val layoutSize: IntSize = IntSize.Zero,
    val visibleLocalRect: Rect = Rect.Zero,
    val effectiveScale: Float = 1f,
    val layoutDirection: LayoutDirection = LayoutDirection.Ltr,
)

@Stable
internal class ReaderTiledImageController(
    private val contentScale: ContentScale,
    private val alignment: Alignment,
    private val layoutDirection: LayoutDirection,
) {
    var sourceWidth by mutableIntStateOf(0)
        internal set
    var sourceHeight by mutableIntStateOf(0)
        internal set
    var currentTargetScalePermille by mutableIntStateOf(0)
        internal set
    val tiles = mutableStateMapOf<ReaderTileKey, ImageBitmap>()

    internal var lastCoordinates: LayoutCoordinates? = null
    internal var viewport by mutableStateOf(ViewportSnapshot())
        private set

    fun updateCoordinates(coordinates: LayoutCoordinates, fallbackScale: Float) {
        if (!coordinates.isAttached) return
        lastCoordinates = coordinates
        val layoutSize = coordinates.size
        if (layoutSize.width <= 0 || layoutSize.height <= 0) return

        val root = coordinates.findRootCoordinates()
        val rootSize = root.size
        val (visibleRect, scale) = if (rootSize.width > 0 && rootSize.height > 0) {
            val topLeft = coordinates.localPositionOf(root, Offset.Zero)
            val bottomRight = coordinates.localPositionOf(
                root,
                Offset(rootSize.width.toFloat(), rootSize.height.toFloat()),
            )
            val left = min(topLeft.x, bottomRight.x).coerceIn(0f, layoutSize.width.toFloat())
            val top = min(topLeft.y, bottomRight.y).coerceIn(0f, layoutSize.height.toFloat())
            val right = max(topLeft.x, bottomRight.x).coerceIn(0f, layoutSize.width.toFloat())
            val bottom = max(topLeft.y, bottomRight.y).coerceIn(0f, layoutSize.height.toFloat())
            val spanX = abs(bottomRight.x - topLeft.x)
            val inferredScale = if (spanX > 1f) {
                (rootSize.width.toFloat() / spanX).coerceIn(1f, 8f)
            } else {
                fallbackScale
            }
            Rect(left, top, right, bottom) to max(fallbackScale, inferredScale)
        } else {
            Rect(0f, 0f, layoutSize.width.toFloat(), layoutSize.height.toFloat()) to fallbackScale
        }
        val next = ViewportSnapshot(
            layoutSize = layoutSize,
            visibleLocalRect = visibleRect,
            effectiveScale = scale,
            layoutDirection = layoutDirection,
        )
        if (viewport != next) viewport = next
    }

    internal fun desiredTiles(snapshot: ViewportSnapshot): List<ReaderTileKey> {
        if (sourceWidth <= 0 || sourceHeight <= 0) return emptyList()
        val drawn = computeDrawnImageRect(
            snapshot.layoutSize,
            sourceWidth,
            sourceHeight,
            contentScale,
            alignment,
            snapshot.layoutDirection,
        )
        return planVisibleReaderTiles(
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            drawnRect = drawn,
            visibleLocalRect = snapshot.visibleLocalRect,
            effectiveScale = snapshot.effectiveScale,
        )
    }
}

@Composable
internal fun rememberReaderTiledImage(
    enabled: Boolean,
    data: Any,
    diskCacheKey: String?,
    retryKey: Int,
    imageLoader: ImageLoader,
    overviewWidth: Int,
    overviewHeight: Int,
    zoomState: ReaderZoomState,
    contentScale: ContentScale,
    alignment: Alignment,
): ReaderTiledImageController? {
    if (!enabled) return null
    val layoutDirection = LocalLayoutDirection.current
    val controller = remember(data, diskCacheKey, retryKey, contentScale, alignment, layoutDirection) {
        ReaderTiledImageController(contentScale, alignment, layoutDirection)
    }

    LaunchedEffect(controller, zoomState) {
        snapshotFlow { zoomState.scale to zoomState.offset }.collect {
            controller.lastCoordinates?.let { coords ->
                controller.updateCoordinates(coords, zoomState.scale)
            }
        }
    }

    LaunchedEffect(controller, data, diskCacheKey, retryKey, overviewWidth, overviewHeight) {
        var snapshot: DiskCache.Snapshot? = null
        var tileSource: ReaderTileSource? = null
        try {
            val resolved = withContext(Dispatchers.IO) {
                val path: Path? = when (data) {
                    is Path -> data
                    else -> {
                        val key = diskCacheKey ?: (data as? String)
                        if (key != null) {
                            snapshot = imageLoader.diskCache?.openSnapshot(key)
                            snapshot?.data
                        } else {
                            null
                        }
                    }
                }
                path?.let(::openReaderTileSource)
            }
            tileSource = resolved
            if (tileSource == null) return@LaunchedEffect

            val srcW = tileSource.sourceWidth
            val srcH = tileSource.sourceHeight
            if (srcW <= 0 || srcH <= 0 || overviewWidth <= 0 || overviewHeight <= 0) {
                return@LaunchedEffect
            }
            val srcRatio = srcW.toDouble() / srcH.toDouble()
            val overviewRatio = overviewWidth.toDouble() / overviewHeight.toDouble()
            if (abs(srcRatio - overviewRatio) / srcRatio > 0.05) {
                return@LaunchedEffect
            }

            controller.sourceWidth = srcW
            controller.sourceHeight = srcH

            snapshotFlow { controller.desiredTiles(controller.viewport) }
                .distinctUntilChanged()
                .collectLatest { desired ->
                    if (desired.isEmpty()) return@collectLatest
                    val targetPermille = desired.first().scalePermille
                    controller.currentTargetScalePermille = targetPermille

                    val desiredSet = desired.toHashSet()
                    // 先只在同倍率下裁剪超出上限的远端瓦片；切换倍率时保留旧倍率直到新倍率解码就绪。
                    val sameScaleExtras = controller.tiles.keys.filter {
                        it.scalePermille == targetPermille && it !in desiredSet
                    }
                    if (controller.tiles.size > READER_TILE_MAX_CACHED) {
                        for (extra in sameScaleExtras) {
                            controller.tiles.remove(extra)
                            if (controller.tiles.size <= READER_TILE_MAX_CACHED) break
                        }
                    }

                    for (key in desired) {
                        currentCoroutineContext().ensureActive()
                        if (key in controller.tiles) continue
                        val bitmap = try {
                            withContext(Dispatchers.IO) {
                                tileSource.decodeTile(
                                    key.srcLeft,
                                    key.srcTop,
                                    key.srcRight,
                                    key.srcBottom,
                                    key.targetWidth,
                                    key.targetHeight,
                                )
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Throwable) {
                            null
                        }
                        currentCoroutineContext().ensureActive()
                        if (bitmap != null) {
                            controller.tiles[key] = bitmap
                        }
                    }

                    // 目标倍率瓦片就绪后，清理旧倍率或其他多余瓦片，避免内存持续增长。
                    val keysToRemove = controller.tiles.keys.filter { it !in desiredSet }
                    for (stale in keysToRemove) {
                        controller.tiles.remove(stale)
                    }
                }
        } finally {
            controller.tiles.clear()
            withContext(NonCancellable + Dispatchers.IO) {
                try { tileSource?.close() } catch (_: Throwable) { /* Continue cleanup. */ }
                runCatching { snapshot?.close() }
            }
        }
    }

    return controller
}

internal fun Modifier.readerTiledImageOverlay(
    controller: ReaderTiledImageController?,
    zoomState: ReaderZoomState,
    contentScale: ContentScale,
    alignment: Alignment,
): Modifier {
    if (controller == null) return this
    return this
        .onGloballyPositioned { coordinates ->
            controller.updateCoordinates(coordinates, zoomState.scale)
        }
        .drawWithContent {
            drawContent()
            val srcW = controller.sourceWidth
            val srcH = controller.sourceHeight
            if (srcW <= 0 || srcH <= 0 || controller.tiles.isEmpty()) return@drawWithContent
            val drawn = computeDrawnImageRect(
                IntSize(size.width.roundToInt(), size.height.roundToInt()),
                srcW,
                srcH,
                contentScale,
                alignment,
                layoutDirection,
            )
            if (drawn.width <= 0f || drawn.height <= 0f) return@drawWithContent

            val targetPermille = controller.currentTargetScalePermille
            val orderedTiles = controller.tiles.entries.sortedBy { (key, _) ->
                if (key.scalePermille == targetPermille) 1 else 0
            }
            clipRect(0f, 0f, size.width, size.height) {
                for ((key, bitmap) in orderedTiles) {
                    val left = (drawn.left + key.srcLeft.toFloat() / srcW * drawn.width).roundToInt()
                    val top = (drawn.top + key.srcTop.toFloat() / srcH * drawn.height).roundToInt()
                    val right = (drawn.left + key.srcRight.toFloat() / srcW * drawn.width).roundToInt()
                    val bottom = (drawn.top + key.srcBottom.toFloat() / srcH * drawn.height).roundToInt()
                    val dstW = (right - left).coerceAtLeast(1)
                    val dstH = (bottom - top).coerceAtLeast(1)
                    drawImage(
                        image = bitmap,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(bitmap.width, bitmap.height),
                        dstOffset = IntOffset(left, top),
                        dstSize = IntSize(dstW, dstH),
                        filterQuality = FilterQuality.High,
                    )
                }
            }
        }
}
