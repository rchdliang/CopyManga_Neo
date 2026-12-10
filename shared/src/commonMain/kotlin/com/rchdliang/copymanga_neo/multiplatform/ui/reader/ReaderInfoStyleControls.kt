package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ReadingAdjustmentRow
import kotlin.math.roundToInt

@Composable
internal fun ReaderInfoPositionRow(valueLabel: String, onClick: () -> Unit) {
    ReaderSettingsRow(Icons.Outlined.Place, "显示位置", modifier = Modifier.testTag("reader-menu-显示位置"), onClick = onClick) {
        Text(valueLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderInfoAdjustmentItem(
    icon: ImageVector, label: String, index: Int, value: Int, range: IntRange, format: (Int) -> String,
    steps: Int = range.last - range.first - 1, count: Int = 3, onChange: (Int) -> Unit, onFinished: () -> Unit
) {
    ReadingAdjustmentRow(
        icon = icon, label = label, valueLabel = format(value), value = value.toFloat(),
        range = range.first.toFloat()..range.last.toFloat(), steps = steps,
        shape = ListItemDefaults.segmentedShapes(index, count).shape,
        onValueChange = { onChange(it.roundToInt()) }, onValueChangeFinished = onFinished,
        modifier = Modifier.testTag("reader-info-row-$label"),
        sliderModifier = Modifier.testTag("reader-slider-$label")
    )
}
