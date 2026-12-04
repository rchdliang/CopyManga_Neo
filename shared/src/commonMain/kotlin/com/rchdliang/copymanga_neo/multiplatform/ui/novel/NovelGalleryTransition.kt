package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.DialogProperties
import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiPlatform
import kotlin.math.min

internal val LocalNovelGallerySource = compositionLocalOf<NovelGallerySource?> { null }
internal expect fun novelGalleryDialogProperties(platform: UiPlatform?): DialogProperties

internal class NovelGalleryThumbnail {
    var coordinates: LayoutCoordinates? = null
    var painter: Painter? = null
    var blurred = false
}

/** The sheet and gallery own separate windows. Resolve live screen coordinates after layout. */
internal class NovelGallerySource(val grid: LazyGridState? = null) {
    val thumbnails = mutableStateMapOf<String, NovelGalleryThumbnail>()
    var hiddenKey by mutableStateOf<String?>(null)

    suspend fun reveal(index: Int, key: String, changedPage: Boolean) {
        val layout = grid?.layoutInfo ?: return
        if (index !in 0 until layout.totalItemsCount) return
        val cell = layout.visibleItemsInfo.firstOrNull { it.key == key }
        val coordinates = thumbnails[key]?.coordinates
        val visible = coordinates?.isAttached == true && !coordinates.boundsInWindow().isEmpty
        if (cell == null || !visible || (changedPage && (cell.offset.y < layout.viewportStartOffset ||
                cell.offset.y + cell.size.height > layout.viewportEndOffset))) {
            grid.scrollToItem(index)
            withFrameNanos { }
        }
    }

    fun boundsIn(key: String, gallery: LayoutCoordinates): Rect? {
        val thumbnail = thumbnails[key]?.coordinates ?: return null
        if (!thumbnail.isAttached || !gallery.isAttached || thumbnail.boundsInWindow().isEmpty) return null
        val topLeft = thumbnail.localToScreen(Offset.Zero)
        val bottomRight = thumbnail.localToScreen(Offset(thumbnail.size.width.toFloat(), thumbnail.size.height.toFloat()))
        if (!topLeft.isSpecified || !bottomRight.isSpecified) return null
        val start = gallery.screenToLocal(topLeft)
        val end = gallery.screenToLocal(bottomRight)
        if (!start.isSpecified || !end.isSpecified) return null
        return Rect(start, end).takeUnless { it.isEmpty }
    }
}

internal fun Modifier.galleryImageTransform(
    thumbnail: () -> Rect?, progress: () -> Float, decodedSize: () -> IntSize,
    preview: NovelGalleryThumbnail?, zoom: () -> Float, pan: () -> Offset
): Modifier = graphicsLayer {
    val fraction = progress()
    val bounds = thumbnail()
    var factor = zoom()
    var translation = pan()
    if (fraction < 1f && bounds != null && size.width > 0 && size.height > 0) {
        val intrinsic = galleryIntrinsicSize(decodedSize(), preview) ?: bounds.size
        fun fit(rect: Size) = min(rect.width / intrinsic.width, rect.height / intrinsic.height)
        factor = lerp(fit(bounds.size) / fit(size), factor, fraction)
        translation = lerp(bounds.center - Offset(size.width / 2, size.height / 2), translation, fraction)
    }
    scaleX = factor
    scaleY = factor
    translationX = translation.x
    translationY = translation.y
    alpha = when {
        bounds == null -> fraction
        preview?.blurred == true -> (fraction * 6f).coerceAtMost(1f)
        else -> 1f
    }
}

internal fun galleryIntrinsicSize(decoded: IntSize, preview: NovelGalleryThumbnail?): Size? =
    if (decoded.width > 0 && decoded.height > 0) decoded.toSize()
    else preview?.painter?.intrinsicSize?.takeIf { it.isSpecified && it.width > 0 && it.height > 0 }

internal fun galleryImageBounds(viewport: Size, intrinsic: Size, zoom: Float, pan: Offset): Rect {
    val fit = ContentScale.Fit.computeScaleFactor(intrinsic, viewport)
    val width = intrinsic.width * fit.scaleX * zoom
    val height = intrinsic.height * fit.scaleY * zoom
    val topLeft = Offset((viewport.width - width) / 2, (viewport.height - height) / 2) + pan
    return Rect(topLeft, Size(width, height))
}
