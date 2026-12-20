package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.multiplatform.ui.components.DialogActionButton
import com.rchdliang.copymanga_neo.multiplatform.ui.components.DialogActionRole
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.rememberControlledSliderState
import com.rchdliang.copymanga_neo.multiplatform.ui.components.verticalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.themeSeedColor
import kotlin.math.roundToInt

private fun Int.hexColor() = "#" + toString(16).padStart(6, '0').uppercase()

private fun String.parseRgb(): Int? {
    val digits = trim().removePrefix("#")
    return digits.takeIf { it.length == 6 && it.all { digit -> digit in "0123456789ABCDEFabcdef" } }?.toInt(16)
}

@Composable
internal fun ThemeColorDialog(initial: Int?, onDismiss: () -> Unit, onApply: (Int) -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    var rgb by rememberSaveable { mutableIntStateOf(initial ?: (primary.toArgb() and 0xFFFFFF)) }
    var input by rememberSaveable { mutableStateOf(rgb.hexColor()) }
    val valid = input.parseRgb() != null
    GroupedListDialog(
        title = "自定义主题色",
        onDismissRequest = onDismiss,
        text = {
            Column(Modifier.verticalScrollWithMouse(rememberScrollState())) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { value ->
                        input = value
                        value.parseRgb()?.let { rgb = it }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("十六进制色值") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    singleLine = true,
                    isError = !valid,
                    trailingIcon = { Box(Modifier.size(28.dp).background(themeSeedColor(rgb), CircleShape)) }
                )
                listOf("红", "绿", "蓝").forEachIndexed { index, name ->
                    val shift = 16 - 8 * index
                    val channel = (rgb shr shift) and 255
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(name)
                        Slider(
                            state = rememberControlledSliderState(channel.toFloat(), 0f..255f),
                            modifier = Modifier.weight(1f).semantics { contentDescription = name },
                            onValueChange = { value ->
                                rgb = (rgb and (255 shl shift).inv()) or (value.roundToInt() shl shift)
                                input = rgb.hexColor()
                            }
                        )
                        Text(channel.toString(), Modifier.width(36.dp))
                    }
                }
            }
        },
        confirmButton = { DialogActionButton("应用", { onApply(rgb) }, enabled = valid) },
        dismissButton = { DialogActionButton("取消", onDismiss, DialogActionRole.Dismiss) }
    )
}
