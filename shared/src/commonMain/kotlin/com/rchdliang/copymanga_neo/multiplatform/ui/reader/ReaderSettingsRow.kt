package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** 阅读设置中普通选择行、开关和只读说明共用的分组列表项。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderSettingsRow(
    icon: ImageVector?,
    label: String,
    modifier: Modifier = Modifier,
    first: Boolean = true,
    last: Boolean = true,
    supporting: String? = null,
    onClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val shapes = when {
        first && last -> ListItemDefaults.shapes(shape = MaterialTheme.shapes.large)
        first -> ListItemDefaults.segmentedShapes(0, 3)
        last -> ListItemDefaults.segmentedShapes(2, 3)
        else -> ListItemDefaults.segmentedShapes(1, 3)
    }
    val content: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (icon != null) Icon(icon, null, Modifier.size(24.dp), tint = colors.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(label, Modifier.align(Alignment.CenterVertically).padding(end = 8.dp),
                        style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                    if (trailing != null) Box(Modifier.align(Alignment.CenterVertically)) { trailing() }
                }
                if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
    }
    if (onClick == null) {
        Surface(modifier.fillMaxWidth(), shape = shapes.shape, color = colors.surfaceBright, content = content)
    } else {
        SegmentedListItem(
            onClick = onClick, modifier = modifier.fillMaxWidth(), shapes = shapes,
            interactionSource = interactionSource,
            colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceBright),
            contentPadding = PaddingValues(0.dp), verticalAlignment = Alignment.CenterVertically, content = content
        )
    }
}
