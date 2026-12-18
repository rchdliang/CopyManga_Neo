package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val CompactComicWindowMaxWidth = 600.dp

internal object ShelfGrid {
    val minWidth = 120.dp
    val sidePadding = 8.dp
    val spacing = 8.dp

    fun usesCompactOverlay(width: Dp): Boolean {
        val available = width - sidePadding * 2
        val columns = ((available + spacing) / (minWidth + spacing)).toInt().coerceAtLeast(1)
        val cardWidth = (available - spacing * (columns - 1)) / columns
        return isCompactComicCard(cardWidth, isCompactComicWindow(width))
    }
}

fun isCompactComicWindow(width: Dp): Boolean =
    width in 1.dp..<CompactComicWindowMaxWidth

/** 手机至少三列，宽屏按可用宽度增加列数；剩余空间由网格均匀分配。 */
fun comicGridColumns(contentWidth: Dp, spacing: Dp = 8.dp): Int =
    ((contentWidth + spacing) / (120.dp + spacing)).toInt().coerceAtLeast(3)

fun isCompactComicCard(cardWidth: Dp, compactWindow: Boolean = false): Boolean =
    cardWidth < 120.dp || (compactWindow && cardWidth < 148.dp)
