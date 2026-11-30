package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun DiagnosticLogsPage(errors: ErrorLogViewModel, network: NetworkLogViewModel, onBack: () -> Unit) {
    ProfileSettingsScaffold("诊断日志", onBack) {
        ErrorLogCard(errors)
        NetworkLogCard(network)
        Text("日志仅存本机，分享前请检查。", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun DiagnosticLogCard(
    title: String, logName: String, bytes: Long, busy: Boolean, error: String?,
    onExport: () -> Unit, onClear: () -> Unit, automatic: Boolean = false,
    recordingSwitch: (@Composable () -> Unit)? = null
) {
    val actionable = !busy && bytes > 0
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(formatStorageBytes(bytes) + if (automatic) " · 自动记录" else "",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                recordingSwitch?.invoke()
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onExport, enabled = actionable,
                    modifier = Modifier.semantics { onClick(label = "导出$logName", action = null) }) { Text("导出") }
                TextButton(onClick = onClear, enabled = actionable,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.semantics { onClick(label = "清空$logName", action = null) }) { Text("清空") }
            }
        }
    }
}
