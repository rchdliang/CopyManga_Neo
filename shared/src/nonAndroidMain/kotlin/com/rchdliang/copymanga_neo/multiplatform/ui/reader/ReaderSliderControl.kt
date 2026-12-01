package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal actual fun ReaderSliderControl(
    value: Float, last: Int, enabled: Boolean, modifier: Modifier, interactions: MutableInteractionSource,
    onValueChange: (Float) -> Unit, onValueChangeFinished: () -> Unit, thumb: @Composable () -> Unit
) {
    Slider(
        value = value, valueRange = 0f..last.toFloat(), steps = last - 1,
        onValueChange = onValueChange, onValueChangeFinished = onValueChangeFinished,
        enabled = enabled, modifier = modifier, interactionSource = interactions, thumb = { thumb() }
    )
}
