package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** 先声明主要操作。并排时在末端，换行时在首行，与 Material AlertDialog 一致。 */
@Composable
internal fun DialogActionRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val direction = LocalLayoutDirection.current
    val reversed = if (direction == LayoutDirection.Ltr) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides reversed) {
        FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides direction, content = content)
        }
    }
}
