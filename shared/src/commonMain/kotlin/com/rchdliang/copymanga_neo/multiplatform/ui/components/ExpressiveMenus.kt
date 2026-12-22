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
import androidx.compose.ui.graphics.TransformOrigin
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
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val MenuShadowPadding = 12.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class ShadowPaddedMenuPosition(
    private val delegate: DropdownMenuPopupPositionProvider,
    private val padding: Int
) : DropdownMenuPopupPositionProvider {
    override var transformOrigin by mutableStateOf(TransformOrigin.Center)
        private set

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val menuSize = IntSize(
            (popupContentSize.width - 2 * padding).coerceAtLeast(0),
            (popupContentSize.height - 2 * padding).coerceAtLeast(0)
        )
        val position = delegate.calculatePosition(anchorBounds, windowSize, layoutDirection, menuSize)
        val origin = delegate.transformOrigin
        transformOrigin = TransformOrigin(
            (padding + origin.pivotFractionX * menuSize.width) / popupContentSize.width.coerceAtLeast(1),
            (padding + origin.pivotFractionY * menuSize.height) / popupContentSize.height.coerceAtLeast(1)
        )
        return position - IntOffset(padding, padding)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressiveMenuPopup(
    expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit
) {
    val basePosition = MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Below)
    val shadowPaddingPx = with(LocalDensity.current) { MenuShadowPadding.roundToPx() }
    val position = remember(basePosition, shadowPaddingPx) {
        ShadowPaddedMenuPosition(basePosition, shadowPaddingPx)
    }
    val dismiss by rememberUpdatedState(onDismissRequest)
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        popupPositionProvider = position,
        modifier = Modifier.windowLayerBack(onDismissRequest)
    ) {
        val focus = LocalFocusManager.current
        val input = LocalInputModeManager.current
        WindowLayerClipboard {
            Column(
                modifier = Modifier.pointerInput(shadowPaddingPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (down.position.x < shadowPaddingPx || down.position.x >= size.width - shadowPaddingPx ||
                            down.position.y < shadowPaddingPx || down.position.y >= size.height - shadowPaddingPx
                        ) {
                            down.consume()
                            dismiss()
                        }
                    }
                }.padding(horizontal = MenuShadowPadding).onPreviewKeyEvent { event ->
                    when {
                        event.key == Key.Escape && event.type == KeyEventType.KeyUp -> { onDismissRequest(); true }
                        event.type == KeyEventType.KeyDown && (event.key == Key.DirectionDown || event.key == Key.DirectionUp) -> {
                            input.requestInputMode(InputMode.Keyboard)
                            focus.moveFocus(if (event.key == Key.DirectionDown) FocusDirection.Next else FocusDirection.Previous)
                            true
                        }
                        else -> false
                    }
                }.verticalScrollWithMouse(rememberScrollState()).padding(vertical = MenuShadowPadding),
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
    icon: (@Composable (T, Boolean) -> Unit)? = null,
    trailing: (@Composable (T, Boolean) -> Unit)? = null,
    onSelect: (T) -> Unit
) {
    ExpressiveMenuPopup(expanded, onDismissRequest) {
        val initialFocus = remember { FocusRequester() }
        val focusIndex = choices.indexOf(selected).coerceAtLeast(0)
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1), modifier = Modifier.selectableGroup()) {
            choices.forEachIndexed { index, option ->
                val title = label(option)
                val isSelected = option == selected
                SelectableDropdownMenuItem(selected = isSelected, onClick = { onDismissRequest(); onSelect(option) },
                    shapes = MenuDefaults.itemShape(index, choices.size),
                    modifier = itemModifier(option)
                        .then(if (tagPrefix == null) Modifier else Modifier.testTag("$tagPrefix$title"))
                        .then(if (index == focusIndex) Modifier.focusRequester(initialFocus) else Modifier),
                    text = { Text(title) },
                    leadingIcon = icon?.let { draw -> { draw(option, false) } },
                    selectedLeadingIcon = {
                        if (icon != null) icon(option, true)
                        else Icon(Icons.Outlined.Check, null, Modifier.size(MenuDefaults.LeadingIconSize))
                    },
                    trailingContent = trailing?.let { draw -> { draw(option, isSelected) } })
            }
        }
        LaunchedEffect(expanded) { if (expanded && choices.isNotEmpty()) initialFocus.requestFocus() }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> AppMultiSelectionMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    choices: List<T>,
    isSelected: (T) -> Boolean,
    label: (T) -> String,
    tagPrefix: String? = null,
    itemModifier: (T) -> Modifier = { Modifier },
    trailing: (@Composable (T, Boolean) -> Unit)? = null,
    onToggle: (T) -> Unit
) {
    ExpressiveMenuPopup(expanded, onDismissRequest) {
        val initialFocus = remember { FocusRequester() }
        val focusIndex = choices.indexOfFirst(isSelected).coerceAtLeast(0)
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
            choices.forEachIndexed { index, option ->
                val title = label(option)
                val selected = isSelected(option)
                SelectableDropdownMenuItem(
                    selected = selected,
                    onClick = { onToggle(option) },
                    shapes = MenuDefaults.itemShape(index, choices.size),
                    modifier = itemModifier(option)
                        .then(if (tagPrefix == null) Modifier else Modifier.testTag("$tagPrefix$title"))
                        .then(if (index == focusIndex) Modifier.focusRequester(initialFocus) else Modifier),
                    text = { Text(title) },
                    leadingIcon = {
                        Spacer(Modifier.size(MenuDefaults.LeadingIconSize))
                    },
                    selectedLeadingIcon = {
                        Icon(Icons.Outlined.Check, null, Modifier.size(MenuDefaults.LeadingIconSize))
                    },
                    trailingContent = trailing?.let { draw -> { draw(option, selected) } }
                )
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
    var pendingPress by remember { mutableStateOf<IntOffset?>(null) }
    var anchor by remember { mutableStateOf(IntOffset.Zero) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val inset = with(LocalDensity.current) { 20.dp.roundToPx() }
    Box(Modifier.fillMaxWidth().onSizeChanged { area = it }.pointerInput(enabled) {
        if (enabled) awaitEachGesture {
            val point = awaitFirstDown(requireUnconsumed = false).position
            pendingPress = IntOffset(point.x.roundToInt(), point.y.roundToInt())
            try {
                do {
                    val event = awaitPointerEvent()
                } while (event.changes.any { it.pressed })
            } finally {
                pendingPress = null
            }
        }
    }) {
        row {
            anchor = pendingPress
                ?: IntOffset(if (rtl) inset else (area.width - inset).coerceAtLeast(0), area.height)
            open = true
        }
        Box(Modifier.align(Alignment.TopStart)
            .absoluteOffset { IntOffset(if (rtl) anchor.x - area.width else anchor.x, anchor.y) }.size(0.dp)) {
            AppSelectionMenu(
                expanded = open && enabled && LocalRouteActive.current,
                onDismissRequest = { open = false },
                choices = choices, selected = selected, label = label, tagPrefix = tagPrefix, onSelect = onSelect
            )
        }
    }
}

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
                group.label?.let { title -> MenuDefaults.DropdownMenuGroupLabel { Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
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
