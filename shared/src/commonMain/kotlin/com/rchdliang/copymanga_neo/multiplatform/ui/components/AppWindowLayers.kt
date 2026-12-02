package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Compose creates a new input owner for each popup and dialog. Keep the host services across owners. */
internal class WindowLayerInput(
    val clipboard: Clipboard,
    val mouseNavigation: Modifier.(() -> Unit) -> Modifier,
)

internal val LocalWindowLayerInput = staticCompositionLocalOf<WindowLayerInput?> { null }

@Composable
internal fun Modifier.windowLayerBack(onBack: () -> Unit): Modifier =
    LocalWindowLayerInput.current?.let { with(it) { mouseNavigation(onBack) } } ?: this

@Composable
internal fun WindowLayerClipboard(content: @Composable () -> Unit) {
    val input = LocalWindowLayerInput.current
    if (input == null) content()
    else CompositionLocalProvider(LocalClipboard provides input.clipboard, content = content)
}

@Composable
internal fun AppDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    Dialog(onDismissRequest, properties) {
        if (LocalWindowLayerInput.current == null) content()
        else WindowLayerClipboard {
            Box(Modifier.windowLayerBack { if (properties.dismissOnBackPress) onDismissRequest() },
                propagateMinConstraints = true) { content() }
        }
    }
}

@Composable
internal fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(expanded, onDismissRequest, modifier.windowLayerBack(onDismissRequest)) {
        WindowLayerClipboard { content() }
    }
}
