package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MenuItemShapes
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal actual fun AppSelectableMenuItem(
    selected: Boolean, onClick: () -> Unit, shapes: MenuItemShapes, modifier: Modifier,
    text: @Composable () -> Unit, leadingIcon: (@Composable () -> Unit)?, selectedLeadingIcon: @Composable () -> Unit
) {
    SelectableDropdownMenuItem(selected = selected, onClick = onClick, text = text, shapes = shapes,
        modifier = modifier, leadingIcon = leadingIcon, selectedLeadingIcon = selectedLeadingIcon)
}
