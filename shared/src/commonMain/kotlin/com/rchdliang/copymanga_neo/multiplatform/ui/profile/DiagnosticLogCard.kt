package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppSwitch
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalAppHaptics
import com.rchdliang.copymanga_neo.multiplatform.ui.components.groupedListShape

@Composable
internal fun DiagnosticLogsPage(errors: ErrorLogViewModel, network: NetworkLogViewModel, onBack: () -> Unit) {
    ProfileSettingsScaffold("诊断日志", onBack, contentSpacing = ProfileListDefaults.NavigationGroupGap) {
        ErrorLogCard(errors)
        NetworkLogCard(network)
    }
}

@Composable
internal fun DiagnosticLogCard(
    title: String, bytes: Long, busy: Boolean, error: String?,
    onExport: () -> Unit, onClear: () -> Unit,
    recording: Boolean = true, onRecordingChange: ((Boolean) -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val feedback = LocalAppHaptics.current
    val actionable = bytes > 0 && !busy
    val surface = colors.surfaceContainerLow
    ProfileNavigationGroup(title) {
        val interactionSource = remember { MutableInteractionSource() }
        val recordingControl = if (onRecordingChange == null) Modifier else Modifier.toggleable(
            value = recording, interactionSource = interactionSource, indication = LocalIndication.current,
            enabled = !busy, role = Role.Switch,
            onValueChange = { checked -> feedback.toggle(checked); onRecordingChange(checked) }
        )
        ListItem(
            modifier = Modifier.clip(groupedListShape(first = true, last = false)).then(recordingControl),
            colors = ListItemDefaults.colors(containerColor = surface),
            leadingContent = {
                Icon(if (onRecordingChange == null) Icons.Outlined.BugReport else Icons.Outlined.Wifi,
                    contentDescription = null, tint = colors.primary)
            },
            content = { Text(if (onRecordingChange == null) "自动记录" else "记录网络请求") },
            supportingContent = {
                Column {
                    if (bytes > 0 || error == null) {
                        Text(if (bytes > 0) "已占用 ${formatStorageBytes(bytes)}" else "暂无日志")
                    }
                    error?.let {
                        Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.error)
                    }
                }
            },
            trailingContent = if (onRecordingChange == null) null else {
                { AppSwitch(checked = recording, onCheckedChange = null, enabled = !busy, interactionSource = interactionSource) }
            }
        )
        Surface(shape = groupedListShape(first = false, last = true), color = surface) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                LogActionButton("导出", title, Icons.Outlined.FileDownload, colors.primary, actionable, onExport)
                VerticalDivider(Modifier.height(20.dp), color = colors.outlineVariant)
                LogActionButton("清空", title, Icons.Outlined.DeleteOutline, colors.error, actionable, onClear)
            }
        }
    }
}

@Composable
private fun RowScope.LogActionButton(
    label: String, logName: String, icon: ImageVector, color: Color, enabled: Boolean, action: () -> Unit
) {
    TextButton(
        onClick = action, enabled = enabled,
        modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { onClick(label = "$label$logName", action = null) },
        colors = ButtonDefaults.textButtonColors(contentColor = color)
    ) {
        Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}
