package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalAppHaptics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import com.rchdliang.copymanga_neo.multiplatform.ui.components.TabContentPager
import com.rchdliang.copymanga_neo.multiplatform.ui.components.rememberPagerSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.NovelReaderPreferences
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AnchoredSelectionMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.SelectionMenuValue
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListGap
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ReadingAdjustmentRow
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyColumn
import kotlin.math.roundToInt

private val modes = listOf("SCROLL" to "上下滚动", "PAGED" to "左右翻页")
private val pages = listOf("AUTO" to "自动", "SINGLE" to "单页", "DOUBLE" to "双页")
private val colors = listOf("SYSTEM" to "跟随应用", "LIGHT" to "浅色", "DARK" to "深色", "PAPER" to "柔和底色")

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun novelSettingShapes(index: Int, count: Int) =
    if (count == 1) ListItemDefaults.shapes(shape = MaterialTheme.shapes.large) else ListItemDefaults.segmentedShapes(
        index,
        count
    )

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun novelSettingColors() = ListItemDefaults.segmentedColors(
    containerColor = MaterialTheme.colorScheme.surfaceBright,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceBright,
    supportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
internal fun NovelSettingHeading(text: String) {
    Text(
        text, Modifier.padding(start = 16.dp, bottom = 8.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall
    )
}

@Composable
private fun NovelReadingSample(preferences: NovelReaderPreferences) {
    val style = novelTextStyle(preferences)
    NovelReaderTheme(preferences) {
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("page-sample"),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = preferences.margin.dp, vertical = 12.dp)) {
                // 宽屏也在同一个文本块内展示两个行基线。
                Text(
                    "第一段的第1行文字，\n第一段的第2行文字。",
                    Modifier.testTag("sample-text"), style = style, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(preferences.paragraphSpacing.dp))
                Text(
                    "第二段的文字。",
                    Modifier.testTag("sample-next"), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NovelAdjustmentRow(
    icon: ImageVector,
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    format: (Float) -> String,
    index: Int,
    count: Int,
    onChanged: (Float) -> Unit
) {
    var local by remember(range) { mutableFloatStateOf(value) }
    var active by remember(range) { mutableStateOf(false) }
    LaunchedEffect(value, range, steps) { if (!active) local = value }
    ReadingAdjustmentRow(
        icon = icon, label = title, valueLabel = format(local), value = local, range = range, steps = steps,
        shape = novelSettingShapes(index, count).shape,
        onValueChange = { active = true; local = it; onChanged(it) },
        onValueChangeFinished = { active = false },
        modifier = Modifier.testTag("adjust-$title"),
        sliderModifier = Modifier.testTag("slider-$title")
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NovelDropdownSetting(
    icon: ImageVector, title: String, key: String, options: List<Pair<String, String>>, value: String,
    index: Int, count: Int, enabled: Boolean = true, reason: String? = null, onChanged: (String) -> Unit
) {
    AnchoredSelectionMenu(
        choices = options.map { it.first }, selected = value, label = { id -> options.first { it.first == id }.second },
        enabled = enabled, tagPrefix = "choice-$key-", onSelect = onChanged
    ) { openMenu ->
        SegmentedListItem(
            onClick = openMenu,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().testTag("row-" + key),
            shapes = novelSettingShapes(index, count),
            colors = novelSettingColors(),
            verticalAlignment = Alignment.CenterVertically,
            leadingContent = { Icon(icon, null) },
            supportingContent = reason?.let {
                {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            trailingContent = {
                SelectionMenuValue(options.firstOrNull { it.first == value }?.second.orEmpty(), enabled)
            }
        ) { Text(title, style = MaterialTheme.typography.bodyLarge) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NovelSwitchSetting(
    title: String,
    tag: String,
    icon: ImageVector,
    checked: Boolean,
    index: Int,
    count: Int,
    onToggle: () -> Unit
) {
    val feedback = LocalAppHaptics.current
    val interaction = remember { MutableInteractionSource() }
    SegmentedListItem(
        onClick = { feedback.toggle(!checked); onToggle() },
        modifier = Modifier.fillMaxWidth().testTag(tag)
            .semantics { role = Role.Switch; toggleableState = ToggleableState(checked) },
        interactionSource = interaction,
        shapes = novelSettingShapes(index, count),
        colors = novelSettingColors(),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { Icon(icon, null) },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                interactionSource = interaction,
                thumbContent = {
                    Icon(
                        if (checked) Icons.Outlined.Check else Icons.Outlined.Close,
                        null,
                        Modifier.size(SwitchDefaults.IconSize)
                    )
                })
        }) { Text(title, style = MaterialTheme.typography.bodyLarge) }
}

@Composable
private fun NovelTextSettings(preferences: NovelReaderPreferences, onPreferences: (NovelReaderPreferences) -> Unit) {
    Column {
        NovelSettingHeading("文字")
        Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
            NovelSystemFontSetting(preferences, onPreferences)
            NovelAdjustmentRow(
                Icons.Outlined.FormatSize,
                "字号",
                preferences.fontSize,
                12f..36f,
                23,
                { "${it.roundToInt()} sp" },
                1,
                3
            ) { onPreferences(preferences.copy(fontSize = it)) }
            NovelAdjustmentRow(
                Icons.Outlined.LineWeight,
                "字重",
                preferences.fontWeight.toFloat(),
                100f..900f,
                0,
                { it.roundToInt().toString() },
                2,
                3
            ) {
                onPreferences(preferences.copy(fontWeight = it.roundToInt(), bold = false))
            }
        }
    }
}

@Composable
private fun NovelSpacingSettings(preferences: NovelReaderPreferences, onPreferences: (NovelReaderPreferences) -> Unit) {
    val platform = LocalNovelReaderPlatform.current
    Column {
        NovelSettingHeading("间距")
        Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
            NovelAdjustmentRow(
                Icons.Outlined.FormatLineSpacing, "行距", preferences.lineHeight, 1.1f..2.4f, 25,
                { platform?.formatLineHeight(it) ?: novelLineHeightLabel(it) }, 0, 3
            ) { onPreferences(preferences.copy(lineHeight = it)) }
            NovelAdjustmentRow(
                Icons.Outlined.SpaceBar,
                "段间距",
                preferences.paragraphSpacing,
                0f..24f,
                11,
                { "${it.roundToInt()} dp" },
                1,
                3
            ) {
                onPreferences(preferences.copy(paragraphSpacing = it))
            }
            NovelAdjustmentRow(
                Icons.Outlined.HorizontalDistribute,
                "左右边距",
                preferences.margin,
                8f..48f,
                19,
                { "${it.roundToInt()} dp" },
                2,
                3
            ) {
                onPreferences(preferences.copy(margin = it))
            }
        }
    }
}

@Composable
private fun NovelPageModeSettings(
    preferences: NovelReaderPreferences,
    onPreferences: (NovelReaderPreferences) -> Unit
) {
    Column {
        val supportsVolumeKeys = LocalNovelReaderPlatform.current?.supportsNovelVolumeKeys == true
        val count = if (supportsVolumeKeys) 3 else 2
        NovelSettingHeading("阅读方式")
        Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
            NovelDropdownSetting(Icons.Outlined.Swipe, "翻阅", "mode", modes, preferences.mode, 0, count) {
                onPreferences(
                    preferences.copy(mode = it)
                )
            }
            NovelDropdownSetting(
                Icons.Outlined.ViewColumn,
                "分页布局",
                "layout",
                pages,
                preferences.columns,
                1,
                count,
                enabled = preferences.mode == "PAGED",
                reason = if (preferences.mode == "SCROLL") "仅左右翻页时可用" else null
            ) { onPreferences(preferences.copy(columns = it)) }
            if (supportsVolumeKeys) NovelSwitchSetting(
                "音量键翻页", "volume-keys", Icons.AutoMirrored.Outlined.VolumeUp, preferences.volumeKeys, 2, count
            ) { onPreferences(preferences.copy(volumeKeys = !preferences.volumeKeys)) }
        }
    }
}

@Composable
private fun NovelAppearanceSettings(
    preferences: NovelReaderPreferences,
    onPreferences: (NovelReaderPreferences) -> Unit
) {
    Column {
        NovelSettingHeading("外观")
        Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
            NovelDropdownSetting(
                Icons.Outlined.Palette,
                "阅读配色",
                "color",
                colors,
                preferences.theme,
                0,
                2
            ) { onPreferences(preferences.copy(theme = it)) }
            NovelSwitchSetting(
                "保持屏幕常亮", "screen-on", Icons.Outlined.LightMode, preferences.keepScreenOn, 1, 2
            ) { onPreferences(preferences.copy(keepScreenOn = !preferences.keepScreenOn)) }
        }
    }
}

@Composable
internal fun ColumnScope.NovelReaderSettings(
    preferences: NovelReaderPreferences,
    onPreferences: (NovelReaderPreferences) -> Unit
) {
    val pager = rememberPagerState { 2 }
    val selectPage = rememberPagerSelection(pager, animated = false)
    val typeScroll = rememberLazyListState()
    val readScroll = rememberLazyListState()
    PrimaryTabRow(selectedTabIndex = pager.currentPage, containerColor = Color.Transparent) {
        listOf("排版", "阅读").forEachIndexed { index, title ->
            Tab(
                selected = pager.currentPage == index,
                onClick = { selectPage(index) },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = { Text(title) }
            )
        }
    }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val density = LocalDensity.current
        val scale = density.fontScale
        var initialHeight by remember(maxWidth, density) { mutableIntStateOf(0) }
        var reservedHeight by remember(maxWidth, density) { mutableIntStateOf(0) }
        TabContentPager(pager, Modifier.fillMaxSize()) { page ->
            // 只随窗口和系统字号改变布局，拖动字号时保持同一个预览和滚动列表。
            val pin = page == 0 && maxHeight >= 460.dp * scale.coerceAtLeast(1f)
            val sampleAfterOptions = page == 1 && (maxWidth < 360.dp || maxHeight < 440.dp * scale)
            val top = if (pin) 12.dp else 0.dp
            val bottom = 16.dp
            val gap = 10.dp
            // 高窗口也要留出回滚空间，避免列表内容不足一屏时滚动补偿被截断。
            val remaining = maxHeight - top - bottom - gap - with(density) { initialHeight.toDp() }
            Box(Modifier.fillMaxSize().padding(top = top)) {
                if (!pin || reservedHeight > 0) MouseDragLazyColumn(
                    Modifier.fillMaxSize(), state = if (page == 0) typeScroll else readScroll,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = if (pin) 0.dp else 12.dp,
                        bottom = bottom
                    ),
                    verticalArrangement = Arrangement.spacedBy(gap)
                ) {
                    if (!sampleAfterOptions) item(key = "sample") {
                        if (pin) Spacer(Modifier.height(with(density) { reservedHeight.toDp() }))
                        else NovelReadingSample(preferences)
                    }
                    if (page == 0) {
                        item(key = "typography") {
                            Column(
                                Modifier.heightIn(min = if (pin) remaining.coerceAtLeast(0.dp) else 0.dp),
                                verticalArrangement = Arrangement.spacedBy(gap)
                            ) {
                                NovelTextSettings(preferences, onPreferences)
                                NovelSpacingSettings(preferences, onPreferences)
                            }
                        }
                    } else {
                        item(key = "mode") { NovelPageModeSettings(preferences, onPreferences) }
                        item(key = "appearance") { NovelAppearanceSettings(preferences, onPreferences) }
                        if (sampleAfterOptions) item(key = "sample") { NovelReadingSample(preferences) }
                    }
                }
                if (pin) Box(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).onSizeChanged { size ->
                        // 初次按实际高度留位。放大时增加可回滚空间，抵消占位变化，避免滑块跟着移动。
                        if (initialHeight == 0) initialHeight = size.height
                        val height = maxOf(initialHeight, size.height)
                        if (reservedHeight > 0 && height != reservedHeight && typeScroll.firstVisibleItemIndex == 0) {
                            val offset = typeScroll.firstVisibleItemScrollOffset + height - reservedHeight
                            typeScroll.requestScrollToItem(0, offset.coerceAtLeast(0))
                        }
                        reservedHeight = height
                    }
                ) { NovelReadingSample(preferences) }
            }
        }
    }
}
