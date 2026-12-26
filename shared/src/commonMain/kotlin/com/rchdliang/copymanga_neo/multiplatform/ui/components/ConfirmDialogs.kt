package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal enum class DialogActionRole { Confirm, Dismiss, Destructive }

@Composable
internal fun DialogActionButton(
    label: String,
    onClick: () -> Unit,
    role: DialogActionRole = DialogActionRole.Confirm,
    enabled: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    val textColor = when (role) {
        DialogActionRole.Confirm -> colors.primary
        DialogActionRole.Dismiss -> colors.onSurfaceVariant
        DialogActionRole.Destructive -> colors.error
    }
    val feedback = LocalAppHaptics.current
    TextButton(onClick = {
        if (role != DialogActionRole.Dismiss) feedback.button()
        onClick()
    }, enabled = enabled, colors = ButtonDefaults.textButtonColors(contentColor = textColor)) {
        Text(label)
    }
}

@Composable
internal fun ConfirmationDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    description: String? = null,
    dismissLabel: String = "取消",
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
    dismissEnabled: Boolean = true,
    onDismissRequest: () -> Unit = onDismiss
) {
    if (!LocalRouteActive.current) return
    AppAlertDialog(
        onDismissRequest = { if (dismissEnabled) onDismissRequest() },
        title = { Text(title) },
        text = description?.let { { Text(it) } },
        confirmButton = {
            val role = if (destructive) DialogActionRole.Destructive else DialogActionRole.Confirm
            DialogActionButton(confirmLabel, onConfirm, role, confirmEnabled)
        },
        dismissButton = { DialogActionButton(dismissLabel, onDismiss, DialogActionRole.Dismiss, dismissEnabled) }
    )
}

@Composable
internal fun UnsavedChangesDialog(
    busy: Boolean = false,
    onContinue: () -> Unit,
    onDiscard: () -> Unit,
    onSave: (() -> Unit)? = null,
    changes: (@Composable () -> Unit)? = null
) {
    if (!LocalRouteActive.current) return
    if (onSave != null) {
        SaveChangesPrompt(busy, onContinue, onDiscard, onSave, changes)
        return
    }
    ConfirmationDialog(
        title = "放弃未保存的更改？",
        confirmLabel = "不保存",
        dismissLabel = "继续编辑",
        onConfirm = onDiscard,
        onDismiss = onContinue,
        destructive = true,
        confirmEnabled = !busy,
        dismissEnabled = !busy
    )
}

@Composable
private fun SaveChangesPrompt(
    busy: Boolean,
    onContinue: () -> Unit,
    onDiscard: () -> Unit,
    onSave: () -> Unit,
    changes: (@Composable () -> Unit)?
) {
    AppBasicAlertDialog(onDismissRequest = { if (!busy) onContinue() }, modifier = Modifier.widthIn(max = 448.dp)) {
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 3.dp) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                        Icon(Icons.Outlined.EditNote, null, Modifier.padding(10.dp).size(24.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Text("保存更改？", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                }
                Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScrollWithMouse(rememberScrollState())) {
                    if (changes != null) changes() else Text("保存后将返回上一页。", style = MaterialTheme.typography.bodyMedium)
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val discard: @Composable () -> Unit = {
                        DialogActionButton("不保存", onDiscard, DialogActionRole.Destructive, enabled = !busy)
                    }
                    val keepEditing: @Composable () -> Unit = {
                        DialogActionButton("继续编辑", onContinue, DialogActionRole.Dismiss, enabled = !busy)
                    }
                    if (maxWidth >= 300.dp * LocalDensity.current.fontScale) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            discard()
                            Spacer(Modifier.weight(1f))
                            keepEditing()
                            Button(onClick = onSave, enabled = !busy) { Text("保存并返回") }
                        }
                    } else {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(onClick = onSave, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("保存并返回") }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                discard()
                                keepEditing()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ConfirmRemovalDialog(title: String, description: String, onConfirm: () -> Unit, onDismiss: () -> Unit, confirmLabel: String = "删除") {
    ConfirmationDialog(title, confirmLabel, onConfirm, onDismiss, description, destructive = true)
}
