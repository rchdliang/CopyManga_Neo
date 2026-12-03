package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.StorageUsage

@Composable
internal fun StorageUsageCard(usage: StorageUsage?, loading: Boolean) {
    val colors = MaterialTheme.colorScheme
    val total = usage?.capacityBytes?.takeIf { it > 0 }
    val used = usage?.usedBytes
    val app = usage?.appUsedBytes?.takeIf { it >= 0 }
    val other = if (used != null && app != null) (used - app).coerceAtLeast(0) else null
    Surface(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainerLow
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("存储空间", Modifier.align(Alignment.CenterVertically).padding(end = 12.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium)
                Text(
                    if (usage == null) (if (loading) "正在统计" else "暂不可用")
                    else "总空间 ${total?.let(::formatStorageBytes) ?: "—"}",
                    Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant)
            }
            if (used != null && total != null) {
                val parts = listOf(
                    (app?.coerceAtMost(used) ?: 0L) to colors.primary,
                    (other ?: used) to colors.outline, usage.availableBytes to colors.secondaryContainer
                )
                Row(Modifier.fillMaxWidth().height(12.dp).semantics {
                    contentDescription = "存储空间占用"
                    progressBarRangeInfo = ProgressBarRangeInfo((used.toDouble() / total).toFloat(), 0f..1f)
                }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    parts.forEach { (bytes, color) ->
                        if (bytes > 0) Spacer(Modifier.weight((bytes.toDouble() / total).toFloat())
                            .fillMaxHeight().background(color, RoundedCornerShape(3.dp)))
                    }
                }
            } else if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (usage != null) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StorageAmount("App 已用", app, colors.primary)
                    if (other != null && other > 0) StorageAmount("其他占用", other, colors.outline)
                    StorageAmount("剩余空间", usage.availableBytes, colors.secondaryContainer)
                }
            }
        }
    }
}

@Composable
private fun StorageAmount(label: String, bytes: Long?, color: Color) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Spacer(Modifier.size(8.dp).background(color, CircleShape))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(bytes?.let(::formatStorageBytes) ?: "—", style = MaterialTheme.typography.bodyMedium)
    }
}
