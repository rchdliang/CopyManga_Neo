package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AnchoredSelectionMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppSelectionMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListRow
import com.rchdliang.copymanga_neo.multiplatform.ui.components.SelectionMenuValue

@Composable
internal fun <T> ReaderDisplayChoice(
    icon: ImageVector?, label: String, selected: T, choices: List<T>, title: (T) -> String,
    first: Boolean = true, last: Boolean = true, onSelect: (T) -> Unit
) {
    AnchoredSelectionMenu(choices, selected, title, onSelect, tagPrefix = "reader-option-$label-") { openMenu ->
        GroupedListRow(icon, label, first = first, last = last,
            modifier = Modifier.testTag("reader-menu-$label"), onClick = openMenu) {
            SelectionMenuValue(title(selected), enabled = true)
        }
    }
}

@Composable
internal fun <T> ReaderGroupedChoice(
    icon: ImageVector?, label: String, selected: T, choices: List<T>, title: (T) -> String,
    first: Boolean = true, last: Boolean = true, onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    GroupedListRow(icon, label, first = first, last = last,
        modifier = Modifier.testTag("reader-menu-$label"), onClick = { expanded = true }) {
        Box {
            SelectionMenuValue(title(selected), enabled = true)
            AppSelectionMenu(expanded, { expanded = false }, choices, selected, title,
                tagPrefix = "reader-option-$label-", onSelect = onSelect)
        }
    }
}
