package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.Composable
import com.rchdliang.copymanga_neo.domain.model.NetworkSettings
import com.rchdliang.copymanga_neo.domain.model.ThemeLoadingPolicy
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ReadingAdjustmentRow
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ThemeLoadingControls(
    settings: NetworkSettings,
    enabled: Boolean,
    onConcurrency: (Int) -> Unit,
    onInterval: (Int) -> Unit
) {
    ReadingAdjustmentRow(
        icon = Icons.Outlined.Collections, label = "同时预加载", valueLabel = "${settings.themeFetchConcurrency} 部",
        value = settings.themeFetchConcurrency.toFloat(), range = 1f..ThemeLoadingPolicy.MAX_CONCURRENCY.toFloat(),
        steps = ThemeLoadingPolicy.MAX_CONCURRENCY - 2, enabled = enabled,
        shape = ListItemDefaults.segmentedShapes(0, 2).shape, onValueChange = { onConcurrency(it.roundToInt()) }
    )
    ReadingAdjustmentRow(
        icon = Icons.Outlined.Timer, label = "请求间隔",
        valueLabel = "${settings.themeFetchIntervalMillis / 1000.0} 秒",
        value = settings.themeFetchIntervalMillis.toFloat(),
        range = 0f..ThemeLoadingPolicy.MAX_INTERVAL_MILLIS.toFloat(),
        steps = ThemeLoadingPolicy.MAX_INTERVAL_MILLIS / 100 - 1,
        shape = ListItemDefaults.segmentedShapes(1, 2).shape, enabled = enabled,
        onValueChange = { onInterval((it / 100).roundToInt() * 100) }
    )
}
