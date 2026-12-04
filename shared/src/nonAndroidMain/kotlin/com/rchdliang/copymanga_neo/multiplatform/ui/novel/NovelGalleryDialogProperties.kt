package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.DialogProperties
import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiPlatform

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun novelGalleryDialogProperties(platform: UiPlatform?): DialogProperties = DialogProperties(
    usePlatformDefaultWidth = false, usePlatformInsets = false,
    scrimColor = Color.Transparent, animateTransition = false
)
