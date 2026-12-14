package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt

@Composable
internal fun ReaderPageSlider(
    value: Float, total: Int, label: String, modifier: Modifier = Modifier,
    onChange: (Float) -> Unit, onFinished: () -> Unit
) {
    val interactions = remember { MutableInteractionSource() }
    val dragged by interactions.collectIsDraggedAsState()
    val haptics = LocalHapticFeedback.current
    val last = (total - 1).coerceAtLeast(1)
    val enabled = total > 1
    ReaderSliderControl(
        value = value, range = 0..last, steps = last - 1, enabled = enabled,
        interactions = interactions, modifier = modifier.fillMaxWidth().testTag("reader-page-slider"),
        onValueChange = { raw ->
            val page = raw.roundToInt().coerceIn(0, last)
            if (page != value.roundToInt()) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            onChange(page.toFloat())
        },
        onValueChangeFinished = onFinished,
        thumb = {
            Box {
                SliderDefaults.Thumb(interactions, modifier = Modifier.testTag("reader-page-thumb"), enabled = enabled)
                if (enabled && dragged) ReaderPageBubble(label)
            }
        }
    )
}

@Composable
private fun ReaderSliderControl(
    value: Float, range: IntRange, steps: Int, enabled: Boolean, modifier: Modifier, interactions: MutableInteractionSource,
    onValueChange: (Float) -> Unit, onValueChangeFinished: (() -> Unit)?, thumb: @Composable () -> Unit,
    track: @Composable (SliderState) -> Unit = { SliderDefaults.Track(it, enabled = enabled) }
) {
    val state = remember(range, steps) { SliderState(value, steps = steps, trackRange = range.first.toFloat()..range.last.toFloat()) }
    state.value = value
    Slider(
        state = state, onValueChange = onValueChange, onValueChangeFinished = onValueChangeFinished,
        enabled = enabled, modifier = modifier, interactionSource = interactions, thumb = { thumb() }, track = track
    )
}

@Composable
private fun ReaderPageBubble(label: String) {
    val margin = with(LocalDensity.current) { 4.dp.roundToPx() }
    var tipFraction by remember { mutableFloatStateOf(.5f) }
    val position = remember(margin) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
                popupContentSize: IntSize): IntOffset {
                val thumb = anchorBounds.left + anchorBounds.width / 2f
                val x = (thumb - popupContentSize.width / 2f).roundToInt().coerceIn(margin,
                    (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin))
                tipFraction = ((thumb - x) / popupContentSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                return IntOffset(x, (anchorBounds.top - popupContentSize.height - margin).coerceAtLeast(0))
            }
        }
    }
    val fill = MaterialTheme.colorScheme.primary
    Popup(popupPositionProvider = position, properties = PopupProperties(focusable = false)) {
        Text("第 $label 页", maxLines = 1, softWrap = false,
            style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Ltr),
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.testTag("reader-page-bubble").drawBehind {
                val caret = 7.dp.toPx()
                val bottom = size.height - caret
                drawRoundRect(fill, size = Size(size.width, bottom), cornerRadius = CornerRadius(10.dp.toPx()))
                val tip = size.width * tipFraction
                val base = tip.coerceIn(caret + 2.dp.toPx(), size.width - caret - 2.dp.toPx())
                drawPath(Path().apply {
                    moveTo(base - caret, bottom - 1.dp.toPx())
                    lineTo(tip, size.height)
                    lineTo(base + caret, bottom - 1.dp.toPx())
                    close()
                }, fill)
            }.padding(start = 12.dp, end = 12.dp, top = 5.dp, bottom = 12.dp))
    }
}
