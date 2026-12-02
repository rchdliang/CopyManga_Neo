package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rchdliang.copymanga_neo.multiplatform.ui.components.verticalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.components.windowLayerBack
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderInfoTrack(
    label: String, value: Int, range: IntRange, valueLabel: String, modifier: Modifier,
    steps: Int, onChange: (Int) -> Unit, onFinished: (() -> Unit)? = null, thickness: Dp = 4.dp
) {
    val interactions = remember { MutableInteractionSource() }
    ReaderSliderControl(value = value.toFloat(), range = range, steps = steps, enabled = true,
        onValueChange = { onChange(it.roundToInt()) }, onValueChangeFinished = onFinished, interactions = interactions,
        thumb = {
            // 原生滑条按滑块槽测量交互高度，细滑块居中放在完整的触控区域里。
            Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                SliderDefaults.Thumb(interactions, thumbSize = DpSize(4.dp, 24.dp))
            }
        },
        track = { state -> SliderDefaults.Track(state, Modifier.height(thickness),
            drawStopIndicator = null, drawTick = { _, _ -> }, thumbTrackGapSize = 2.dp) },
        modifier = modifier.testTag("reader-slider-$label").semantics {
            contentDescription = label
            stateDescription = valueLabel
        })
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderInfoActionRow(
    icon: ImageVector, label: String, valueLabel: String, index: Int, count: Int, onClick: () -> Unit,
    swatch: Int? = null, trailing: @Composable () -> Unit
) {
    val shapes = if (count == 1) ListItemDefaults.shapes(shape = MaterialTheme.shapes.large)
        else ListItemDefaults.segmentedShapes(index, count)
    SegmentedListItem(onClick = onClick, shapes = shapes,
        modifier = Modifier.fillMaxWidth().testTag("reader-menu-$label"),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { Icon(icon, null) }, trailingContent = trailing
    ) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, Modifier.align(Alignment.CenterVertically).padding(end = 8.dp), fontWeight = FontWeight.Normal)
            Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (swatch != null) ColorSwatch(swatch, 18.dp)
                Text(valueLabel, style = MaterialTheme.typography.bodyMedium,
                    color = if (swatch == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderInfoAdjustmentItem(
    icon: ImageVector, label: String, index: Int, value: Int, range: IntRange, format: (Int) -> String,
    onChange: (Int) -> Unit, onFinished: () -> Unit
) {
    val valueLabel = format(value)
    Surface(modifier = Modifier.fillMaxWidth().testTag("reader-info-row-$label"),
        shape = ListItemDefaults.segmentedShapes(index, 2).shape, color = MaterialTheme.colorScheme.surfaceBright) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(valueLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ReaderInfoTrack(label, value, range, valueLabel, Modifier.fillMaxWidth(),
                steps = range.last - range.first - 1, onChange = onChange, onFinished = onFinished, thickness = 6.dp)
        }
    }
}

@Composable
internal fun ReaderColorChannelSlider(label: String, value: Int, modifier: Modifier = Modifier, onChange: (Int) -> Unit) {
    val valueLabel = value.toString()
    val slider: @Composable (Modifier) -> Unit = { trackModifier ->
        ReaderInfoTrack(label, value, 0..255, valueLabel, trackModifier, steps = 0, onChange = onChange)
    }
    val density = LocalDensity.current
    val labelWidth = with(density) { 60.sp.toDp() }
    val valueWidth = with(density) { 42.sp.toDp() }
    val spacing = 12.dp
    val valueText: @Composable (Modifier) -> Unit = { valueModifier ->
        Text(valueLabel, valueModifier, textAlign = TextAlign.End, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (maxWidth >= labelWidth + valueWidth + spacing * 2 + 96.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing)) {
                Text(label, Modifier.width(labelWidth), style = MaterialTheme.typography.bodyMedium)
                slider(Modifier.weight(1f))
                valueText(Modifier.width(valueWidth))
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    valueText(Modifier)
                }
                slider(Modifier.fillMaxWidth())
            }
        }
    }
}

private fun rgbHex(rgb: Int) = "#" + rgb.toString(16).padStart(6, '0').uppercase()

@Composable
private fun ColorSwatch(rgb: Int, size: Dp) {
    Box(Modifier.size(size).background(readerRgbColor(rgb), CircleShape)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
}

@Composable
internal fun ReaderInfoColorChoice(rgb: Int, onSelect: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val valueLabel = when (rgb) { 0 -> "黑色"; 0xFFFFFF -> "白色"; else -> rgbHex(rgb) }
    ReaderInfoActionRow(Icons.Outlined.Palette, "文字颜色", valueLabel, index = 1, count = 2,
        onClick = { open = true }, swatch = rgb) {
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp))
    }
    if (open) {
        var draft by rememberSaveable { mutableIntStateOf(rgb) }
        AlertDialog(onDismissRequest = { open = false }, modifier = Modifier.windowLayerBack { open = false },
            title = { Text("文字颜色", fontWeight = FontWeight.Normal) },
            text = {
                Column(Modifier.verticalScrollWithMouse(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ColorSwatch(draft, 32.dp)
                            Text(rgbHex(draft), style = MaterialTheme.typography.bodyLarge)
                        }
                        Row {
                            TextButton(onClick = { draft = 0 }) { Text("黑色") }
                            TextButton(onClick = { draft = 0xFFFFFF }) { Text("白色") }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    listOf("红", "绿", "蓝").forEachIndexed { index, channel ->
                        val shift = (2 - index) * 8
                        ReaderColorChannelSlider(channel, (draft ushr shift) and 255) { value ->
                            draft = (draft and (255 shl shift).inv()) or (value shl shift)
                        }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("取消") } },
            confirmButton = { TextButton(onClick = { open = false; onSelect(draft) }) { Text("应用") } })
    }
}
