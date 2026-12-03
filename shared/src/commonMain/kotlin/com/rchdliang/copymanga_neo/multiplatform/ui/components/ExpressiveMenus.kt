package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressiveMenuPopup(
    expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismissRequest,
        modifier = Modifier.windowLayerBack(onDismissRequest)) {
        val focus = LocalFocusManager.current
        val input = LocalInputModeManager.current
        WindowLayerClipboard {
            Column(
                modifier = Modifier.onPreviewKeyEvent { event ->
                    when {
                        event.key == Key.Escape && event.type == KeyEventType.KeyUp -> { onDismissRequest(); true }
                        event.type == KeyEventType.KeyDown && (event.key == Key.DirectionDown || event.key == Key.DirectionUp) -> {
                            input.requestInputMode(InputMode.Keyboard)
                            focus.moveFocus(if (event.key == Key.DirectionDown) FocusDirection.Next else FocusDirection.Previous)
                            true
                        }
                        else -> false
                    }
                }.verticalScrollWithMouse(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(MenuDefaults.GroupSpacing),
                content = content
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> AppSelectionMenu(
    expanded: Boolean, onDismissRequest: () -> Unit, choices: List<T>, selected: T, label: (T) -> String,
    tagPrefix: String? = null, itemModifier: (T) -> Modifier = { Modifier },
    icon: (@Composable (T, Boolean) -> Unit)? = null, onSelect: (T) -> Unit
) {
    ExpressiveMenuPopup(expanded, onDismissRequest) {
        val initialFocus = remember { FocusRequester() }
        val focusIndex = choices.indexOf(selected).coerceAtLeast(0)
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1), modifier = Modifier.selectableGroup()) {
            choices.forEachIndexed { index, option ->
                val title = label(option)
                AppSelectableMenuItem(selected = option == selected, onClick = { onDismissRequest(); onSelect(option) },
                    shapes = MenuDefaults.itemShape(index, choices.size),
                    modifier = itemModifier(option)
                        .then(if (tagPrefix == null) Modifier else Modifier.testTag("$tagPrefix$title"))
                        .then(if (index == focusIndex) Modifier.focusRequester(initialFocus) else Modifier),
                    text = { Text(title) },
                    leadingIcon = icon?.let { draw -> { draw(option, false) } },
                    selectedLeadingIcon = {
                        if (icon != null) icon(option, true)
                        else Icon(Icons.Outlined.Check, null, Modifier.size(MenuDefaults.LeadingIconSize))
                    })
            }
        }
        LaunchedEffect(expanded) { if (expanded && choices.isNotEmpty()) initialFocus.requestFocus() }
    }
}

@Composable
internal fun SelectionMenuValue(text: String, enabled: Boolean) {
    Text(
        text = text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End,
        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
    )
}

/** 触摸和鼠标从按下处展开；键盘与无障碍操作从设置行末端展开。 */
@Composable
internal fun <T> AnchoredSelectionMenu(
    choices: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit,
    enabled: Boolean = true, tagPrefix: String? = null,
    row: @Composable (openMenu: () -> Unit) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    var press by remember { mutableStateOf<IntOffset?>(null) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val inset = with(LocalDensity.current) { 20.dp.roundToPx() }
    Box(Modifier.fillMaxWidth().onSizeChanged { area = it }.pointerInput(enabled) {
        if (enabled) awaitEachGesture {
            val point = awaitFirstDown(requireUnconsumed = false).position
            press = IntOffset(point.x.roundToInt(), point.y.roundToInt())
        }
    }) {
        row { open = true }
        val anchor = press ?: IntOffset(if (rtl) inset else (area.width - inset).coerceAtLeast(0), area.height)
        Box(Modifier.align(Alignment.TopStart)
            .absoluteOffset { IntOffset(if (rtl) anchor.x - area.width else anchor.x, anchor.y) }.size(0.dp)) {
            AppSelectionMenu(
                expanded = open && enabled && LocalRouteActive.current,
                onDismissRequest = { open = false; press = null },
                choices = choices, selected = selected, label = label, tagPrefix = tagPrefix, onSelect = onSelect
            )
        }
    }
}

/** AndroidX 与 Compose Multiplatform 对原生单选菜单项使用不同的 API 名称。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal expect fun AppSelectableMenuItem(
    selected: Boolean, onClick: () -> Unit, shapes: MenuItemShapes, modifier: Modifier,
    text: @Composable () -> Unit, leadingIcon: (@Composable () -> Unit)?, selectedLeadingIcon: @Composable () -> Unit
)

internal class MenuCommand(
    val label: String, val icon: ImageVector? = null, val enabled: Boolean = true,
    val destructive: Boolean = false, val invoke: () -> Unit
)

internal class MenuCommandGroup(val commands: List<MenuCommand>, val label: String? = null)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppCommandMenu(expanded: Boolean, onDismissRequest: () -> Unit, groups: () -> List<MenuCommandGroup>) {
    ExpressiveMenuPopup(expanded, onDismissRequest) {
        val visibleGroups = groups().filter { it.commands.isNotEmpty() }
        val initialFocus = remember { FocusRequester() }
        val first = visibleGroups.firstNotNullOfOrNull { group -> group.commands.firstOrNull { it.enabled } }
        visibleGroups.forEachIndexed { groupIndex, group ->
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(groupIndex, visibleGroups.size), modifier = Modifier.fillMaxWidth()) {
                group.label?.let { title -> DownloadMenuGroupLabel { Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                group.commands.forEachIndexed { index, command ->
                    val itemColors = if (command.destructive) MenuDefaults.itemColors(
                        textColor = MaterialTheme.colorScheme.error, leadingIconColor = MaterialTheme.colorScheme.error
                    ) else MenuDefaults.itemColors()
                    DropdownMenuItem(onClick = { onDismissRequest(); command.invoke() },
                        text = { Text(command.label) }, enabled = command.enabled, colors = itemColors,
                        leadingIcon = command.icon?.let { image -> { Icon(image, null) } },
                        modifier = if (command === first) Modifier.focusRequester(initialFocus) else Modifier,
                        shape = MenuDefaults.itemShape(index, group.commands.size).shape)
                }
            }
        }
        LaunchedEffect(expanded) { if (expanded && first != null) initialFocus.requestFocus() }
    }
}
