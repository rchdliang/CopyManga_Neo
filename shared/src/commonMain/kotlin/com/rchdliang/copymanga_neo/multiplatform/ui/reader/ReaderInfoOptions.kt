package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.*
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoItem
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoPosition
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoSettings
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoStyle
import com.rchdliang.copymanga_neo.domain.model.ReaderToolsSettings
import com.rchdliang.copymanga_neo.multiplatform.resources.Res
import com.rchdliang.copymanga_neo.multiplatform.resources.reader_info_sample
import org.jetbrains.compose.resources.painterResource

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderInfoOptions(
    settings: ReaderInfoSettings, onToolsChange: ((ReaderToolsSettings) -> ReaderToolsSettings) -> Unit
) {
    var selected by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(ReaderInfoItem.PAGES) }
    val item = selected
    val style = settings[item]
    var draftSize by remember(item, style.fontSizeSp) { mutableStateOf<Int?>(null) }
    var draftOutline by remember(item, style.outlineDp) { mutableStateOf<Int?>(null) }
    val preview = if (draftSize == null && draftOutline == null) settings else settings.update(item) {
        it.copy(fontSizeSp = draftSize ?: it.fontSizeSp, outlineDp = draftOutline ?: it.outlineDp)
    }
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
    Box(Modifier.fillMaxWidth().aspectRatio(2.15f).testTag("reader-info-preview").clip(MaterialTheme.shapes.large)) {
        Image(painterResource(Res.drawable.reader_info_sample), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .18f)))
        ReaderInfoOverlay("示例章节", "7 / 24", "09:41", ReaderBatteryStatus(85), preview,
            freeAreaModifier = Modifier.onGloballyPositioned { freeArea = it }) { target ->
            val isSelected = target == item
            readerInfoDragModifier(target, { freeArea }, onSelect = { selected = target }) { x, y ->
                onToolsChange { tools -> tools.copy(readingInfo = tools.readingInfo.update(target) {
                    it.copy(position = ReaderInfoPosition.CUSTOM, horizontalFraction = x, verticalFraction = y)
                }) }
            }.then(if (isSelected) selectionFrame else Modifier).semantics { this.selected = isSelected }
        }
    }
    ReaderInfoTabs(item) { selected = it }
    val visible = style.position != ReaderInfoPosition.HIDDEN
    var positionMenuOpen by remember(item) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        ReaderInfoActionRow(Icons.Outlined.Place, "显示位置", style.position.label, index = 0, count = if (visible) 2 else 1,
            onClick = { positionMenuOpen = true }) {
            Box {
                Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                ReaderOptionsMenu("显示位置", style.position, ReaderInfoPosition.entries, { it.label },
                    positionMenuOpen, { positionMenuOpen = false }) { position -> edit { it.copy(position = position) } }
            }
        }
        if (visible) key(item) {
            ReaderInfoColorChoice(style.resolvedTextRgb) { rgb ->
                edit { it.copy(textRgb = rgb.takeUnless { color -> color == 0 || color == 0xFFFFFF }, darkText = rgb == 0) }
            }
        }
    }
    if (visible) {
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            ReaderInfoAdjustmentItem(Icons.Outlined.FormatSize, "字号", 0, draftSize ?: style.fontSizeSp, 10..28,
                { "$it sp" }, onChange = { draftSize = it }, onFinished = {
                    draftSize?.let { size -> if (size != style.fontSizeSp) edit { it.copy(fontSizeSp = size) } }
                    draftSize = null
                })
            ReaderInfoAdjustmentItem(Icons.Outlined.BorderColor, "描边宽度", 1, draftOutline ?: style.outlineDp, 0..4,
                { if (it == 0) "无描边" else "$it dp" }, onChange = { draftOutline = it }, onFinished = {
                    draftOutline?.let { width -> if (width != style.outlineDp) edit { it.copy(outlineDp = width) } }
                    draftOutline = null
                })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderInfoTabs(selected: ReaderInfoItem, onSelect: (ReaderInfoItem) -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyMedium
    val longest = ReaderInfoItem.entries.maxOf { measurer.measure(it.label, style, maxLines = 1).size.width }
    val minLabelWidth = with(LocalDensity.current) { longest.toDp() } + 8.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val equalWidth = maxWidth / ReaderInfoItem.entries.size
        PrimaryScrollableTabRow(selectedTabIndex = selected.ordinal, edgePadding = 0.dp,
            minTabWidth = if (equalWidth >= minLabelWidth) equalWidth else 48.dp, containerColor = Color.Transparent) {
            ReaderInfoItem.entries.forEach { choice ->
                Tab(selected = selected == choice, onClick = { onSelect(choice) },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("reader-option-信息项-${choice.label}")) {
                    Text(choice.label, Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        style = style, textAlign = TextAlign.Center, maxLines = 1, softWrap = false)
                }
            }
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
