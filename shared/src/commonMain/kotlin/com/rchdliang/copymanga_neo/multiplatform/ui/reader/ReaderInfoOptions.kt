package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoItem
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoPosition
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoSettings
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoStyle
import com.rchdliang.copymanga_neo.domain.model.ReaderToolsSettings
import com.rchdliang.copymanga_neo.multiplatform.resources.Res
import com.rchdliang.copymanga_neo.multiplatform.resources.reader_info_sample
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListGap
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun ReaderInfoOptions(
    settings: ReaderInfoSettings, onToolsChange: ((ReaderToolsSettings) -> ReaderToolsSettings) -> Unit
) {
    var selected by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(ReaderInfoItem.PAGES) }
    val item = selected
    val style = settings[item]
    fun edit(change: (ReaderInfoStyle) -> ReaderInfoStyle) {
        onToolsChange { tools -> tools.copy(readingInfo = tools.readingInfo.update(item, change)) }
    }

    var freeArea by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val outline = MaterialTheme.colorScheme.primary
    val halo = MaterialTheme.colorScheme.surface
    val selectionFrame = Modifier.drawBehind {
        inset(-2.dp.toPx()) {
            val corner = CornerRadius(4.dp.toPx())
            drawRoundRect(halo, cornerRadius = corner, style = Stroke(3.dp.toPx()))
            drawRoundRect(outline, cornerRadius = corner, style = Stroke(1.5.dp.toPx()))
        }
    }
    Text("拖动调整位置，点按选择信息项。所有漫画共用。",
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.medium).padding(12.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Box(Modifier.fillMaxWidth().aspectRatio(2.15f).testTag("reader-info-preview").clip(MaterialTheme.shapes.large)) {
        Image(painterResource(Res.drawable.reader_info_sample), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .18f)))
        ReaderInfoOverlay("示例章节", "7 / 24", "09:41", ReaderBatteryStatus(85), settings,
            freeAreaModifier = Modifier.onGloballyPositioned { freeArea = it }) { target ->
            val isSelected = target == item
            readerInfoDragModifier(target, { freeArea }, onSelect = { selected = target }) { x, y ->
                onToolsChange { tools -> tools.copy(readingInfo = tools.readingInfo.update(target) {
                    it.copy(position = ReaderInfoPosition.CUSTOM, horizontalFraction = x, verticalFraction = y)
                }) }
            }.then(if (isSelected) selectionFrame else Modifier).semantics { this.selected = isSelected }
        }
    }
    Column {
        Text("信息项", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ReaderInfoItem.entries.forEach { choice ->
                FilterChip(selected = item == choice, onClick = { selected = choice },
                    modifier = Modifier.testTag("reader-option-信息项-${choice.label}"), label = { Text(choice.label) })
            }
        }
    }
    val visible = style.position != ReaderInfoPosition.HIDDEN
    Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
        ReaderGroupedChoice(Icons.Outlined.Place, "显示位置", style.position, ReaderInfoPosition.entries, { it.label },
            last = !visible) { position -> edit { it.copy(position = position) } }
        if (visible) {
            ReaderGroupedChoice(Icons.Outlined.FormatSize, "字号", style.fontSizeSp, (10..28).toList(), { "$it sp" },
                first = false, last = false) { size -> edit { it.copy(fontSizeSp = size) } }
            ReaderGroupedChoice(Icons.Outlined.BorderColor, "描边宽度", style.outlineDp, (0..4).toList(),
                { if (it == 0) "无描边" else "$it dp" }, first = false, last = false) { width -> edit { it.copy(outlineDp = width) } }
            ReaderGroupedChoice(Icons.Outlined.Palette, "文字颜色", style.darkText, listOf(false, true),
                { if (it) "黑色" else "白色" }, first = false) { dark -> edit { it.copy(darkText = dark) } }
        }
    }
}

private val ReaderInfoItem.label get() = when (this) {
    ReaderInfoItem.CLOCK -> "时间"
    ReaderInfoItem.BATTERY -> "电量"
    ReaderInfoItem.CHAPTER -> "章节名"
    ReaderInfoItem.PAGES -> "页码"
}

private val ReaderInfoPosition.label get() = when (this) {
    ReaderInfoPosition.TOP_LEFT -> "左上"
    ReaderInfoPosition.TOP_CENTER -> "顶部居中"
    ReaderInfoPosition.TOP_RIGHT -> "右上"
    ReaderInfoPosition.BOTTOM_LEFT -> "左下"
    ReaderInfoPosition.BOTTOM_CENTER -> "底部居中"
    ReaderInfoPosition.BOTTOM_RIGHT -> "右下"
    ReaderInfoPosition.CUSTOM -> "自由位置"
    ReaderInfoPosition.HIDDEN -> "隐藏"
}
