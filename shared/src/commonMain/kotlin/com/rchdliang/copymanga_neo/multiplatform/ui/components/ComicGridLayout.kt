package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.multiplatform.app.LocalRailTransition

val CompactComicWindowMaxWidth = 600.dp
val CompactComicCardMinWidth = 120.dp
val RegularComicCardMinWidth = 134.dp
val CompactComicOverlayMaxWidth = 130.dp

@Composable
internal fun isWideTopLevelPane(paneWidth: Dp): Boolean =
    LocalRailTransition.current != null || paneWidth >= 840.dp

fun comicCardMinWidth(compactWindow: Boolean): Dp =
    if (compactWindow) CompactComicCardMinWidth else RegularComicCardMinWidth

internal object ShelfGrid {
    fun horizontalPadding(wide: Boolean): Dp = if (wide) 24.dp else 16.dp
    fun topPadding(wide: Boolean): Dp = if (wide) 20.dp else 12.dp
    fun spacing(containerWidth: Dp): Dp = if (isCompactComicWindow(containerWidth)) 8.dp else 12.dp

    fun columns(containerWidth: Dp, wide: Boolean): Int {
        val side = horizontalPadding(wide)
        val gap = spacing(containerWidth)
        val contentWidth = (containerWidth - side * 2).coerceAtLeast(0.dp)
        return comicGridColumns(contentWidth, gap, isCompactComicWindow(containerWidth))
    }

    fun usesCompactOverlay(containerWidth: Dp, wide: Boolean): Boolean {
        val side = horizontalPadding(wide)
        val gap = spacing(containerWidth)
        val cols = columns(containerWidth, wide)
        val available = (containerWidth - side * 2).coerceAtLeast(0.dp)
        val cardWidth = (available - gap * (cols - 1)) / cols
        return isCompactComicCard(cardWidth, isCompactComicWindow(containerWidth))
    }

    fun horizontalColumns(containerWidth: Dp, wide: Boolean): Int {
        val side = horizontalPadding(wide)
        val contentWidth = (containerWidth - side * 2).coerceAtLeast(0.dp)
        return (contentWidth / 340.dp).toInt().coerceAtLeast(1)
    }
}

fun isCompactComicWindow(width: Dp): Boolean =
    width in 1.dp..<CompactComicWindowMaxWidth

/** 手机至少三列，宽屏使用更舒展的基准列宽并按可用宽度增加列数；剩余空间由网格均匀分配。 */
fun comicGridColumns(
    contentWidth: Dp,
    spacing: Dp = 8.dp,
    compactWindow: Boolean = isCompactComicWindow(contentWidth)
): Int {
    val minWidth = comicCardMinWidth(compactWindow)
    return ((contentWidth + spacing) / (minWidth + spacing)).toInt().coerceAtLeast(3)
}

fun isCompactComicCard(cardWidth: Dp, compactWindow: Boolean = false): Boolean =
    cardWidth < CompactComicOverlayMaxWidth
