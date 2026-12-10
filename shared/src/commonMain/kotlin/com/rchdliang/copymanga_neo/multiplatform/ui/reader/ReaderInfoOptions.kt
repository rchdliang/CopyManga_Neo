package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import com.rchdliang.copymanga_neo.multiplatform.ui.components.TabContentPager
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.SwapVert
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AnchoredSelectionMenu
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.layout.ContentScale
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
    settings: ReaderInfoSettings, onEditPositions: (() -> Unit)? = null,
    onToolsChange: ((ReaderToolsSettings) -> ReaderToolsSettings) -> Unit
) {
    val items = ReaderInfoItem.entries
    val pager = rememberPagerState(initialPage = ReaderInfoItem.PAGES.ordinal) { items.size }
    val scope = rememberCoroutineScope()
    val item = items[pager.currentPage]
    val drafts = items.map { entry ->
        val style = settings[entry]
        remember(entry, style.fontSizeSp, style.outlineDp, style.resolvedGray) { ReaderInfoDraft() }
    }
    val draft = drafts[pager.currentPage]
    val preview = if (draft.gray == null && draft.size == null && draft.outline == null) settings else settings.update(item) {
        val appearance = it.copy(fontSizeSp = draft.size ?: it.fontSizeSp, outlineDp = draft.outline ?: it.outlineDp)
        draft.gray?.let(appearance::withGray) ?: appearance
    }
    fun select(target: ReaderInfoItem) {
        scope.launch { pager.scrollToPage(target.ordinal) }
    }

    var horizontal by remember(settings.horizontalMarginDp) { mutableStateOf<Int?>(null) }
    var vertical by remember(settings.verticalMarginDp) { mutableStateOf<Int?>(null) }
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
        ReaderInfoOverlay("示例章节", "7 / 24", "09:41", ReaderBatteryStatus(85),
            preview.copy(horizontalMarginDp = horizontal ?: settings.horizontalMarginDp,
                verticalMarginDp = vertical ?: settings.verticalMarginDp), applyWindowInsets = false) { target ->
            val isSelected = target == item
            Modifier.clickable { select(target) }.then(if (isSelected) selectionFrame else Modifier)
                .semantics { this.selected = isSelected }
        }
    }
    if (onEditPositions != null) {
        FilledTonalButton(onClick = onEditPositions, modifier = Modifier.fillMaxWidth(),
            enabled = items.any { settings[it].position != ReaderInfoPosition.HIDDEN }) { Text("在全屏阅读器中拖动") }
    }
    ReaderInfoTabs(item, ::select)
    TabContentPager(pager, Modifier.fillMaxWidth()) { page ->
        val target = items[page]
        val pageDraft = drafts[page]
        DisposableEffect(pageDraft) {
            onDispose {
                pageDraft.gray = null
                pageDraft.size = null
                pageDraft.outline = null
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ReaderInfoStylePage(settings[target], pageDraft) { change ->
                onToolsChange { tools -> tools.copy(readingInfo = tools.readingInfo.update(target, change)) }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        ReaderInfoAdjustmentItem(Icons.Outlined.SwapHoriz, "左右边距", 0, horizontal ?: settings.horizontalMarginDp,
            ReaderInfoSettings.MARGIN_RANGE, { "$it dp" }, count = 2, onChange = { horizontal = it }, onFinished = {
                horizontal?.let { dp -> onToolsChange { it.copy(readingInfo = it.readingInfo.copy(horizontalMarginDp = dp)) } }
                horizontal = null
            })
        ReaderInfoAdjustmentItem(Icons.Outlined.SwapVert, "上下边距", 1, vertical ?: settings.verticalMarginDp,
            ReaderInfoSettings.MARGIN_RANGE, { "$it dp" }, count = 2, onChange = { vertical = it }, onFinished = {
                vertical?.let { dp -> onToolsChange { it.copy(readingInfo = it.readingInfo.copy(verticalMarginDp = dp)) } }
                vertical = null
            })
    }
}

private class ReaderInfoDraft {
    var gray by mutableStateOf<Int?>(null)
    var size by mutableStateOf<Int?>(null)
    var outline by mutableStateOf<Int?>(null)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReaderInfoStylePage(style: ReaderInfoStyle, draft: ReaderInfoDraft, edit: ((ReaderInfoStyle) -> ReaderInfoStyle) -> Unit) {
    AnchoredSelectionMenu(
        choices = ReaderInfoPosition.entries, selected = style.position, label = { it.label },
        onSelect = { position -> edit { it.copy(position = position) } }, tagPrefix = "reader-option-显示位置-"
    ) { openMenu ->
        ReaderInfoPositionRow(style.position.label, openMenu)
    }
    if (style.position != ReaderInfoPosition.HIDDEN) {
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            ReaderInfoAdjustmentItem(Icons.Outlined.Palette, "文字颜色", 0, draft.gray ?: style.resolvedGray, 0..255,
                { when (it) { 0 -> "黑色"; 255 -> "白色"; else -> "灰度 $it" } }, steps = 0,
                onChange = { draft.gray = it }, onFinished = {
                    draft.gray?.let { gray -> if (gray != style.resolvedGray) edit { it.withGray(gray) } }
                    draft.gray = null
                })
            ReaderInfoAdjustmentItem(Icons.Outlined.FormatSize, "字号", 1, draft.size ?: style.fontSizeSp, 10..28,
                { "$it sp" }, onChange = { draft.size = it }, onFinished = {
                    draft.size?.let { size -> if (size != style.fontSizeSp) edit { it.copy(fontSizeSp = size) } }
                    draft.size = null
                })
            ReaderInfoAdjustmentItem(Icons.Outlined.BorderColor, "描边宽度", 2, draft.outline ?: style.outlineDp, 0..4,
                { if (it == 0) "无描边" else "$it dp" }, onChange = { draft.outline = it }, onFinished = {
                    draft.outline?.let { width -> if (width != style.outlineDp) edit { it.copy(outlineDp = width) } }
                    draft.outline = null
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
