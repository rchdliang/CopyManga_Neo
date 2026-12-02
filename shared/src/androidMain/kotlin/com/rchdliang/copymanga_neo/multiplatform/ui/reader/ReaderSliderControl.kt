package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

@Composable
internal actual fun ReaderSliderControl(
    value: Float, range: IntRange, steps: Int, enabled: Boolean, modifier: Modifier, interactions: MutableInteractionSource,
    onValueChange: (Float) -> Unit, onValueChangeFinished: (() -> Unit)?, thumb: @Composable () -> Unit,
    track: @Composable (SliderState) -> Unit
) {
    val state = remember(range, steps) { SliderState(value, steps = steps, trackRange = range.first.toFloat()..range.last.toFloat()) }
    state.value = value
    Slider(
        state = state, onValueChange = onValueChange, onValueChangeFinished = onValueChangeFinished,
        enabled = enabled, modifier = modifier, interactionSource = interactions, thumb = { thumb() }, track = track
    )
}
