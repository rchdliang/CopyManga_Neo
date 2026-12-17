package com.rchdliang.copymanga_neo.multiplatform.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.rchdliang.copymanga_neo.domain.model.AppColorSpec
import com.materialkolor.material3.rememberDynamicColorScheme
import com.rchdliang.copymanga_neo.domain.model.AppColorStyle
import com.rchdliang.copymanga_neo.domain.model.AppThemePalette
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalUiPlatform

private val DarkColorScheme = darkColorScheme(
    primary = Purple80,
    secondary = PurpleGrey80,
    tertiary = Pink80
)

private val LightColorScheme = lightColorScheme(
    primary = Purple40,
    secondary = PurpleGrey40,
    tertiary = Pink40
)

internal fun themeSeedColor(rgb: Int): Color = Color(rgb or 0xFF000000.toInt())

@Composable
internal fun appColorScheme(
    dark: Boolean,
    palette: AppThemePalette,
    dynamicColor: Boolean = true
): ColorScheme {
    val system = if (dynamicColor && palette.followSystemColor) {
        LocalUiPlatform.current?.dynamicColorScheme(dark)
    } else null
    val defaults = if (dark) DarkColorScheme else LightColorScheme
    val style = when (palette.style) {
        AppColorStyle.TONAL_SPOT -> PaletteStyle.TonalSpot
        AppColorStyle.VIBRANT -> PaletteStyle.Vibrant
        AppColorStyle.EXPRESSIVE -> PaletteStyle.Expressive
        AppColorStyle.NEUTRAL -> PaletteStyle.Neutral
        AppColorStyle.MONOCHROME -> PaletteStyle.Monochrome
    }
    val spec = when (palette.spec) {
        AppColorSpec.DEFAULT -> ColorSpec.SpecVersion.Default
        AppColorSpec.SPEC_2021 -> ColorSpec.SpecVersion.SPEC_2021
        AppColorSpec.SPEC_2025 -> ColorSpec.SpecVersion.SPEC_2025
    }
    val colors = if (palette.spec == AppColorSpec.DEFAULT && style == PaletteStyle.TonalSpot &&
        (system != null || palette.seedRgb == null)
    ) {
        system ?: defaults
    } else {
        val seed = system?.primaryFixed ?: palette.seedRgb?.let(::themeSeedColor) ?: Purple40
        rememberDynamicColorScheme(seedColor = seed, isDark = dark, style = style, specVersion = spec)
    }
    return remember(colors, dark, palette.pureBlack) {
        if (dark && palette.pureBlack) colors.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceDim = Color.Black,
            surfaceContainerLowest = Color.Black
        ) else colors
    }
}

@Composable
fun CopyManga_NeoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    palette: AppThemePalette = AppThemePalette(),
    content: @Composable () -> Unit
) {
    val colorScheme = appColorScheme(darkTheme, palette, dynamicColor)

    LocalUiPlatform.current?.ExternalUiThemeEffect(colorScheme)

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        typography = Typography,
        motionScheme = MotionScheme.expressive(),
        content = content
    )
}