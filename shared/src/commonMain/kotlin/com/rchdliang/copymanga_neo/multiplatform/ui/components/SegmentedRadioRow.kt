package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SegmentedRadioRow(
    label: String, selected: Boolean, index: Int, count: Int, enabled: Boolean = true,
    supporting: String? = null, onSelect: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val shapes = if (count == 1) ListItemDefaults.shapes(shape = MaterialTheme.shapes.large)
        else ListItemDefaults.segmentedShapes(index, count)
    SegmentedListItem(selected = selected, onClick = onSelect, enabled = enabled, shapes = shapes,
        colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceBright,
            selectedContainerColor = colors.secondaryContainer, selectedContentColor = colors.onSecondaryContainer),
        modifier = Modifier.fillMaxWidth().semantics { role = Role.RadioButton },
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { RadioButton(selected = selected, onClick = null, enabled = enabled) },
        supportingContent = supporting?.let { { Text(it) } }
    ) { Text(label) }
}
