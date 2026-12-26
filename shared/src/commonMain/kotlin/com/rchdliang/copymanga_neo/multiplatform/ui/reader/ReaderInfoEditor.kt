package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoItem
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoPosition
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoSettings
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoStyle
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AnchoredSelectionMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BackHandler
import com.rchdliang.copymanga_neo.multiplatform.ui.components.TabContentPager
import com.rchdliang.copymanga_neo.multiplatform.ui.components.rememberPagerSelection
import com.rchdliang.copymanga_neo.multiplatform.ui.components.verticalScrollWithMouse

/** 浮层始终使用与阅读时相同的全屏坐标；所有调整共用一份草稿，退出时一次保存。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderInfoEditor(
    chapter: String, pages: String, time: String?, battery: ReaderBatteryStatus?,
    settings: ReaderInfoSettings, onDone: (ReaderInfoSettings) -> Unit
) {
    var draft by remember { mutableStateOf(settings) }
    var expanded by remember { mutableStateOf(true) }
    var area by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val items = ReaderInfoItem.entries
    val pager = rememberPagerState { items.size + 1 }
    val selectPage = rememberPagerSelection(pager, animated = false)
    fun select(page: Int) {
        expanded = true
        selectPage(page)
    }
    BackHandler(isTransient = true) { onDone(draft) }
    val outline = MaterialTheme.colorScheme.primary
    val halo = MaterialTheme.colorScheme.surface

    Box(Modifier.fillMaxSize().testTag("reader-info-editor"), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null,
            onClickLabel = if (expanded) "收起面板" else "显示面板") { expanded = !expanded })
        if (!expanded) FilledTonalButton(onClick = { expanded = true }) { Text("显示面板") }

        ReaderInfoOverlay(chapter, pages, time, battery, draft,
            freeAreaModifier = Modifier.onGloballyPositioned { area = it }) { item ->
            val active = expanded && pager.currentPage == item.ordinal + 1
            val selectItem = { select(item.ordinal + 1) }
            readerInfoDragModifier(item, { area }, onSelect = selectItem) { x, y ->
                draft = draft.update(item) {
                    it.copy(position = ReaderInfoPosition.CUSTOM, horizontalFraction = x, verticalFraction = y)
                }
            }.then(if (active) Modifier.drawBehind {
                inset(-2.dp.toPx()) {
                    val corner = CornerRadius(4.dp.toPx())
                    drawRoundRect(halo, cornerRadius = corner, style = Stroke(3.dp.toPx()))
                    drawRoundRect(outline, cornerRadius = corner, style = Stroke(1.5.dp.toPx()))
                }
            } else Modifier).semantics(mergeDescendants = true) {
                selected = active
                onClick("调整${item.label}") { selectItem(); true }
            }
        }

        if (expanded) BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
            Surface(Modifier.widthIn(max = 420.dp).fillMaxWidth().heightIn(max = maxHeight * .72f),
                shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { draft = ReaderInfoSettings() }) {
                            Icon(Icons.Outlined.RestartAlt, "重置全部阅读信息")
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { expanded = false }) { Text("收起面板") }
                        TextButton(onClick = { onDone(draft) }) { Text("完成") }
                    }
                    Column(Modifier.verticalScrollWithMouse(rememberScrollState())) {
                        PrimaryScrollableTabRow(selectedTabIndex = pager.currentPage, edgePadding = 0.dp,
                            minTabWidth = 56.dp, containerColor = Color.Transparent) {
                            for (page in 0..items.size) {
                                val label = items.getOrNull(page - 1)?.label ?: "边距"
                                Tab(selected = pager.currentPage == page, onClick = { select(page) },
                                    selectedContentColor = MaterialTheme.colorScheme.primary,
                                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("reader-option-信息项-$label"), text = { Text(label, maxLines = 1, softWrap = false) })
                            }
                        }
                        TabContentPager(pager, Modifier.fillMaxWidth()) { page ->
                            val item = items.getOrNull(page - 1)
                            Column(Modifier.fillMaxWidth().padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                                if (item == null) {
                                    val range = ReaderInfoSettings.MARGIN_RANGE
                                    ReaderInfoAdjustmentItem(Icons.Outlined.VerticalAlignTop, "上边距", 0, draft.topMarginDp, range,
                                        { "$it dp" }) { draft = draft.copy(topMarginDp = it) }
                                    ReaderInfoAdjustmentItem(Icons.Outlined.VerticalAlignBottom, "下边距", 1, draft.bottomMarginDp, range,
                                        { "$it dp" }) { draft = draft.copy(bottomMarginDp = it) }
                                    ReaderInfoAdjustmentItem(Icons.Outlined.SwapHoriz, "左右边距", 2, draft.horizontalMarginDp, range,
                                        { "$it dp" }) { draft = draft.copy(horizontalMarginDp = it) }
                                } else ReaderInfoStylePage(draft[item]) { change -> draft = draft.update(item, change) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderInfoStylePage(style: ReaderInfoStyle, edit: ((ReaderInfoStyle) -> ReaderInfoStyle) -> Unit) {
    AnchoredSelectionMenu(
        choices = ReaderInfoPosition.entries, selected = style.position, label = { it.label },
        onSelect = { position -> edit { it.copy(position = position) } }, tagPrefix = "reader-option-显示位置-"
    ) { openMenu -> ReaderInfoPositionRow(style.position.label, openMenu) }
    if (style.position != ReaderInfoPosition.HIDDEN) {
        ReaderInfoAdjustmentItem(Icons.Outlined.Palette, "文字颜色", 0, style.resolvedGray, 0..255,
            { when (it) { 0 -> "黑色"; 255 -> "白色"; else -> "灰度 $it" } }, steps = 0) { gray -> edit { it.withGray(gray) } }
        ReaderInfoAdjustmentItem(Icons.Outlined.FormatSize, "字号", 1, style.fontSizeSp, 10..28,
            { "$it sp" }) { size -> edit { it.copy(fontSizeSp = size) } }
        ReaderInfoAdjustmentItem(Icons.Outlined.BorderColor, "描边宽度", 2, style.outlineDp, 0..4,
            { if (it == 0) "无描边" else "$it dp" }) { width -> edit { it.copy(outlineDp = width) } }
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
