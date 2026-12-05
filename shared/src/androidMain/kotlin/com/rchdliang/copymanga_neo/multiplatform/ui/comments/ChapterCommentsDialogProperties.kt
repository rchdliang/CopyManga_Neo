package com.rchdliang.copymanga_neo.multiplatform.ui.comments

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.DialogProperties
import com.rchdliang.copymanga_neo.multiplatform.ui.components.edgeToEdgeDialogProperties

@Composable
internal actual fun chapterCommentsDialogProperties(dismissOnBackPress: Boolean): DialogProperties =
    edgeToEdgeDialogProperties(dismissOnBackPress = dismissOnBackPress)
