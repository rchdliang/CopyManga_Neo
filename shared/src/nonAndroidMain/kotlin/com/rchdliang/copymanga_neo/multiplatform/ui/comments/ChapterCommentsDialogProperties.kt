package com.rchdliang.copymanga_neo.multiplatform.ui.comments

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.DialogProperties

// 章节评论自行处理顶部和两侧边距，弹窗仅为软件键盘缩小可用区域。
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun chapterCommentsDialogProperties(dismissOnBackPress: Boolean): DialogProperties =
    DialogProperties(dismissOnBackPress = dismissOnBackPress, dismissOnClickOutside = false,
        usePlatformDefaultWidth = false, usePlatformInsets = false)
