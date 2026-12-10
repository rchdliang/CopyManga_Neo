package com.rchdliang.copymanga_neo.domain.model

import kotlinx.serialization.Serializable

enum class ReaderInfoPosition { TOP_LEFT, TOP_CENTER, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT, CUSTOM, HIDDEN }

enum class ReaderInfoItem(val defaultPosition: ReaderInfoPosition) {
    CLOCK(ReaderInfoPosition.TOP_LEFT),
    BATTERY(ReaderInfoPosition.TOP_RIGHT),
    CHAPTER(ReaderInfoPosition.BOTTOM_LEFT),
    PAGES(ReaderInfoPosition.BOTTOM_RIGHT)
}

@Serializable
data class ReaderInfoStyle(
    val position: ReaderInfoPosition,
    val fontSizeSp: Int = 16,
    val outlineDp: Int = 1,
    val darkText: Boolean = false,
    val horizontalFraction: Float = 0.5f,
    val verticalFraction: Float = 0.5f,
    val textRgb: Int? = null
) {
    // 正式版的 darkText 对应灰阶两端，沿用已有的 RGB 存储字段保存中间灰阶。
    val resolvedGray: Int get() {
        val rgb = textRgb?.takeIf { it in 0..0xFFFFFF } ?: return if (darkText) 0 else 255
        val red = rgb shr 16
        val green = (rgb shr 8) and 255
        val blue = rgb and 255
        return (299 * red + 587 * green + 114 * blue + 500) / 1000
    }

    fun withGray(level: Int): ReaderInfoStyle {
        val gray = level.coerceIn(0, 255)
        return copy(darkText = gray == 0, textRgb = if (gray in 1..254) gray * 0x010101 else null)
    }

    fun normalized() = copy(
        fontSizeSp = fontSizeSp.coerceIn(10, 28), outlineDp = outlineDp.coerceIn(0, 4),
        textRgb = textRgb?.takeIf { it in 0..0xFFFFFF },
        horizontalFraction = horizontalFraction.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f,
        verticalFraction = verticalFraction.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
    )
}

@Serializable
data class ReaderInfoSettings(
    val items: Map<ReaderInfoItem, ReaderInfoStyle> = emptyMap(),
    val horizontalMarginDp: Int = 12,
    val topMarginDp: Int = 6,
    val bottomMarginDp: Int = 6
) {
    operator fun get(item: ReaderInfoItem) = items[item] ?: ReaderInfoStyle(item.defaultPosition)

    fun update(item: ReaderInfoItem, change: (ReaderInfoStyle) -> ReaderInfoStyle) =
        copy(items = items + (item to change(get(item))))

    fun normalized() = copy(
        items = items.mapValues { it.value.normalized() },
        horizontalMarginDp = horizontalMarginDp.coerceIn(MARGIN_RANGE),
        topMarginDp = topMarginDp.coerceIn(MARGIN_RANGE),
        bottomMarginDp = bottomMarginDp.coerceIn(MARGIN_RANGE)
    )

    companion object {
        val MARGIN_RANGE = 0..48
    }
}
