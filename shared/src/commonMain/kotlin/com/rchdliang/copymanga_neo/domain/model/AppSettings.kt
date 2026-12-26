package com.rchdliang.copymanga_neo.domain.model

@kotlinx.serialization.Serializable
enum class AppThemeMode { SYSTEM, LIGHT, DARK }

@kotlinx.serialization.Serializable
enum class AppColorStyle { TONAL_SPOT, VIBRANT, EXPRESSIVE, NEUTRAL, MONOCHROME }

@kotlinx.serialization.Serializable
enum class AppColorSpec { DEFAULT, SPEC_2021, SPEC_2025 }

@kotlinx.serialization.Serializable
data class AppThemePalette(
    val followSystemColor: Boolean = true,
    val seedRgb: Int? = null,
    val style: AppColorStyle = AppColorStyle.TONAL_SPOT,
    val pureBlack: Boolean = false,
    val spec: AppColorSpec = AppColorSpec.DEFAULT
)

@kotlinx.serialization.Serializable
data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val wifiOnlyDownloads: Boolean = false,
    val includePasswordInCredentialExport: Boolean = false,
    val comicImageConcurrency: Int = 3,
    val comicDownloadLimitKiB: Int = 0,
    val blurNovelIllustrationPreviews: Boolean = false,
    /** 繁体简化总开关。 */
    val simplifyChinese: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val predictiveBackEnabled: Boolean = true,
    val simplifyNovelText: Boolean = true,
    val commentsEnabled: Boolean = true,
    val themePalette: AppThemePalette = AppThemePalette(),
    val ignoredUpdateBuild: Int? = null,
    val haptics: HapticSettings = HapticSettings()
)

@kotlinx.serialization.Serializable
data class HapticSettings(
    val enabled: Boolean = true,
    val boundary: Boolean = true,
    val comicPage: Boolean = true,
    val novelPage: Boolean = true,
    val tabs: Boolean = false,
    val routes: Boolean = false,
    val loading: Boolean = false,
    val slider: Boolean = true,
    val longPress: Boolean = true,
    val buttons: Boolean = false
)
