package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppBasicAlertDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    BasicAlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier.windowLayerBack { if (properties.dismissOnBackPress) onDismissRequest() },
        properties = properties,
    ) {
        WindowLayerClipboard(content)
    }
}

@Composable
internal fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = { WindowLayerClipboard(confirmButton) },
        modifier = modifier.windowLayerBack { if (properties.dismissOnBackPress) onDismissRequest() },
        dismissButton = dismissButton?.let { button -> { WindowLayerClipboard(button) } },
        icon = icon?.let { content -> { WindowLayerClipboard(content) } },
        title = title?.let { content -> { WindowLayerClipboard(content) } },
        text = text?.let { content -> { WindowLayerClipboard(content) } },
        properties = properties,
    )
}
