package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val CompactComicWindowMaxWidth = 600.dp
val CompactComicCardMinWidth = 120.dp
val RegularComicCardMinWidth = 140.dp

fun comicCardMinWidth(compactWindow: Boolean): Dp =
    if (compactWindow) CompactComicCardMinWidth else RegularComicCardMinWidth

internal object ShelfGrid {
    val sidePadding = 8.dp
    val spacing = 8.dp

    fun minWidth(containerWidth: Dp): Dp = comicCardMinWidth(isCompactComicWindow(containerWidth))

    fun usesCompactOverlay(width: Dp): Boolean {
        val min = minWidth(width)
        val available = width - sidePadding * 2
        val columns = ((available + spacing) / (min + spacing)).toInt().coerceAtLeast(1)
        val cardWidth = (available - spacing * (columns - 1)) / columns
        return isCompactComicCard(cardWidth)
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
    cardWidth < RegularComicCardMinWidth
