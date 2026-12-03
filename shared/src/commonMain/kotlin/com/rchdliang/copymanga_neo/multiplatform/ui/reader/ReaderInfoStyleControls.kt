package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ReadingAdjustmentRow
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderInfoPositionRow(valueLabel: String, onClick: () -> Unit) {
    SegmentedListItem(onClick = onClick, shapes = ListItemDefaults.shapes(shape = MaterialTheme.shapes.large),
        modifier = Modifier.fillMaxWidth().testTag("reader-menu-显示位置"),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { Icon(Icons.Outlined.Place, null) }
    ) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("显示位置", Modifier.align(Alignment.CenterVertically).padding(end = 8.dp), fontWeight = FontWeight.Normal)
            Text(valueLabel, Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderInfoAdjustmentItem(
    icon: ImageVector, label: String, index: Int, value: Int, range: IntRange, format: (Int) -> String,
    steps: Int = range.last - range.first - 1, onChange: (Int) -> Unit, onFinished: () -> Unit
) {
    ReadingAdjustmentRow(
        icon = icon, label = label, valueLabel = format(value), value = value.toFloat(),
        range = range.first.toFloat()..range.last.toFloat(), steps = steps,
        shape = ListItemDefaults.segmentedShapes(index, 3).shape,
        onValueChange = { onChange(it.roundToInt()) }, onValueChangeFinished = onFinished,
        modifier = Modifier.testTag("reader-info-row-$label"),
        sliderModifier = Modifier.testTag("reader-slider-$label")
    )
}
