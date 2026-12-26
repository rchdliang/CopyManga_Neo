package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

internal val GroupedListGap = 2.dp

@Composable
internal fun GroupedListDialog(
    title: String, onDismissRequest: () -> Unit, text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit, dismissButton: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    titleWeight: FontWeight = FontWeight.Normal,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer
) {
    AppBasicAlertDialog(onDismissRequest = onDismissRequest, properties = properties,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).widthIn(max = 560.dp).fillMaxWidth()) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = containerColor) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text(title, Modifier.padding(start = 4.dp, top = 16.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.titleLarge, fontWeight = titleWeight)
                Box(Modifier.fillMaxWidth().weight(1f, fill = false)) { text() }
                DialogActionRow(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp)) {
                    confirmButton()
                    dismissButton?.invoke()
                }
            }
        }
    }
}

@Composable
internal fun groupedListShape(first: Boolean, last: Boolean): CornerBasedShape {
    val inner = MaterialTheme.shapes.extraSmall
    val outer = MaterialTheme.shapes.large
    return inner.copy(
        topStart = if (first) outer.topStart else inner.topStart,
        topEnd = if (first) outer.topEnd else inner.topEnd,
        bottomStart = if (last) outer.bottomStart else inner.bottomStart,
        bottomEnd = if (last) outer.bottomEnd else inner.bottomEnd
    )
}

@Composable
internal fun GroupedListHeading(label: String, fontWeight: FontWeight = FontWeight.Normal) {
    Text(label, Modifier.padding(vertical = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium, fontWeight = fontWeight,
        color = MaterialTheme.colorScheme.onSurface)
}

@Composable
internal fun GroupedListRow(
    icon: ImageVector?, label: String, supporting: String? = null,
    first: Boolean = true, last: Boolean = true, modifier: Modifier = Modifier,
    enabled: Boolean = true, onClick: (() -> Unit)? = null,
    labelColor: Color = MaterialTheme.colorScheme.onSurface, labelWeight: FontWeight = FontWeight.Normal,
    interactionSource: MutableInteractionSource? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val secondary = if (enabled) colors.onSurfaceVariant else colors.onSurface.copy(alpha = .38f)
    Row(
        modifier.fillMaxWidth().clip(groupedListShape(first, last)).background(colors.surface)
            .then(
                when {
                    onClick == null -> Modifier
                    interactionSource != null -> Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        enabled = enabled,
                        onClick = onClick
                    )
                    else -> Modifier.clickable(enabled = enabled, onClick = onClick)
                }
            )
            .heightIn(min = if (supporting == null) 52.dp else 58.dp).padding(start = 20.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = secondary)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = labelWeight,
                color = if (enabled) labelColor else secondary)
            supporting?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = secondary) }
        }
        if (trailing != null) trailing()
        else if (onClick != null) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp), tint = secondary)
    }
}
