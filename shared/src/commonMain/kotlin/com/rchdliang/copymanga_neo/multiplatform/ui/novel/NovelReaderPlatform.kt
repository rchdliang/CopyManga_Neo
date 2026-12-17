package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp

data class NovelSystemFont(val id: String, val name: String)

/**
 * OS services used by the complete shared novel reader. Application hosts supply real adapters;
 * reading state, pagination, selection, annotations and search remain in common code.
 */
interface NovelReaderPlatform {
    /** 包括发送标准翻页键的手写笔和遥控器。 */
    val supportsNovelKeyboardNavigation: Boolean get() = false
    val supportsNovelVolumeKeys: Boolean get() = false

    /** Skiko 的全局文字样式缓存与界面共享，只有支持并发测量的宿主才在后台分页。 */
    val supportsBackgroundTextMeasurement: Boolean get() = false

    /** Restore the previous OS window/idle/IME policy when this effect leaves composition. */
    @Composable
    fun ReaderWindow(keepScreenOn: Boolean, controlsVisible: Boolean, lightBars: Boolean)

    /** Android overrides this with statusBarsIgnoringVisibility to keep floating controls stable. */
    @Composable
    fun statusBarControlInsets(): WindowInsets = WindowInsets.statusBars

    /** iOS separates the fullscreen top safe area from the text viewport. Other hosts keep their cutout padding. */
    @Composable fun fullscreenTextTopInset(showSystemBars: Boolean): Dp? = null

    fun plainTextFromHtml(html: String): String
    fun formatLineHeight(value: Float): String

    val supportsSystemFonts: Boolean get() = false
    suspend fun systemFonts(): List<NovelSystemFont> = emptyList()
    /** Unknown or unavailable identifiers must fall back without opening arbitrary files. */
    fun systemFontFamily(id: String, weight: Int): FontFamily? = null
}

val LocalNovelReaderPlatform = staticCompositionLocalOf<NovelReaderPlatform?> { null }

/** 菜单和系统栏出现时沿用阅读态的顶部边距；窗口尺寸变化后重新测量。 */
@Composable
internal fun rememberFullscreenTextTopInset(systemBarsHidden: () -> Boolean): Dp {
    val density = LocalDensity.current
    val top = with(density) { WindowInsets.displayCutout.getTop(this).toDp() }
    var fullscreenTop by remember(LocalWindowInfo.current.containerSize, density) { mutableStateOf<Dp?>(null) }
    if (systemBarsHidden()) {
        SideEffect { fullscreenTop = top }
        return top
    }
    return fullscreenTop ?: top
}

@Composable
internal fun novelReaderPlatform(): NovelReaderPlatform? {
    val platform = LocalNovelReaderPlatform.current
    check(platform != null || LocalInspectionMode.current) {
        "Provide NovelReaderPlatform at the application root before rendering shared novel screens."
    }
    return platform
}
