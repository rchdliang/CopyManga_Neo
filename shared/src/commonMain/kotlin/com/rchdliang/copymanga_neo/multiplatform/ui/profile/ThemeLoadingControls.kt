package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.ComicRefreshInterval
import com.rchdliang.copymanga_neo.domain.model.NetworkSettings
import com.rchdliang.copymanga_neo.domain.model.ThemeLoadingPolicy
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AnchoredSelectionMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ReadingAdjustmentRow
import com.rchdliang.copymanga_neo.multiplatform.ui.components.SelectionMenuValue
import com.rchdliang.copymanga_neo.multiplatform.ui.components.groupedListShape
import kotlin.math.roundToInt

@Composable
internal fun ThemeLoadingControls(
    settings: NetworkSettings,
    enabled: Boolean,
    onRefreshInterval: (ComicRefreshInterval) -> Unit,
    onConcurrency: (Int) -> Unit,
    onInterval: (Int) -> Unit
) {
    val itemContainerColor = MaterialTheme.colorScheme.surfaceContainer
    AnchoredSelectionMenu(
        choices = ComicRefreshInterval.entries,
        selected = settings.comicRefreshInterval,
        label = ComicRefreshInterval::label,
        enabled = enabled,
        onSelect = onRefreshInterval
    ) { openMenu ->
        val firstShape = groupedListShape(first = true, last = false)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(firstShape)
                .clickable(enabled = enabled, role = Role.Button, onClick = openMenu),
            shape = firstShape,
            color = itemContainerColor
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    Icons.Outlined.Autorenew,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "缓存刷新周期",
                        modifier = Modifier.align(Alignment.CenterVertically).padding(end = 8.dp),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (enabled) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    )
                    SelectionMenuValue(settings.comicRefreshInterval.label, enabled)
                }
            }
        }
    }
    ReadingAdjustmentRow(
        icon = Icons.Outlined.Collections, label = "同时预加载", valueLabel = "${settings.themeFetchConcurrency} 部",
        value = settings.themeFetchConcurrency.toFloat(), range = 1f..ThemeLoadingPolicy.MAX_CONCURRENCY.toFloat(),
        steps = ThemeLoadingPolicy.MAX_CONCURRENCY - 2, enabled = enabled,
        containerColor = itemContainerColor,
        shape = groupedListShape(first = false, last = false),
        onValueChange = { onConcurrency(it.roundToInt()) }
    )
    ReadingAdjustmentRow(
        icon = Icons.Outlined.Timer, label = "请求间隔",
        valueLabel = "${settings.themeFetchIntervalMillis / 1000.0} 秒",
        value = settings.themeFetchIntervalMillis.toFloat(),
        range = 0f..ThemeLoadingPolicy.MAX_INTERVAL_MILLIS.toFloat(),
        steps = ThemeLoadingPolicy.MAX_INTERVAL_MILLIS / 100 - 1,
        containerColor = itemContainerColor,
        shape = groupedListShape(first = false, last = true),
        enabled = enabled,
        onValueChange = { onInterval((it / 100).roundToInt() * 100) }
    )
}
