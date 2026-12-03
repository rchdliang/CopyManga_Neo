package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** 下载区标题、书目计数和请求模式共用的非交互标签。 */
@Composable
internal fun MetadataPill(
    text: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        color = if (enabled) containerColor else colors.surfaceContainerHigh,
        contentColor = if (enabled) contentColor else colors.onSurface.copy(alpha = .38f),
        shape = shape
    ) {
        Text(
            text, Modifier.padding(horizontal = if (compact) 6.dp else 10.dp, vertical = if (compact) 2.dp else 5.dp),
            style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun LabelWithPill(
    label: String, badge: String?, modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium, color: Color = LocalContentColor.current,
    compact: Boolean = false, enabled: Boolean = true, trailing: Boolean = false,
    badgeContainerColor: Color = MaterialTheme.colorScheme.secondaryContainer
) {
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(
            if (compact) 4.dp else 10.dp, if (trailing) Alignment.End else Alignment.Start
        ),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, Modifier.align(Alignment.CenterVertically), style = style, color = color)
        if (trailing) Spacer(Modifier.weight(1f))
        badge?.let {
            MetadataPill(it, Modifier.align(Alignment.CenterVertically), compact, enabled, containerColor = badgeContainerColor)
        }
    }
}

@Composable
internal fun MetadataPills(vararg values: String, modifier: Modifier = Modifier) {
    FlowRow(
        modifier, horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        values.forEach { MetadataPill(it, compact = true) }
    }
}
