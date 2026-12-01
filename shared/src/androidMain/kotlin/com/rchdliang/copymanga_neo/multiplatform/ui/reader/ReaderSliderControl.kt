package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

@Composable
internal actual fun ReaderSliderControl(
    value: Float, last: Int, enabled: Boolean, modifier: Modifier, interactions: MutableInteractionSource,
    onValueChange: (Float) -> Unit, onValueChangeFinished: () -> Unit, thumb: @Composable () -> Unit
) {
    val state = remember(last) { SliderState(value, steps = last - 1, trackRange = 0f..last.toFloat()) }
    state.value = value
    Slider(
        state = state, onValueChange = onValueChange, onValueChangeFinished = onValueChangeFinished,
        enabled = enabled, modifier = modifier, interactionSource = interactions, thumb = { thumb() }
    )
}
