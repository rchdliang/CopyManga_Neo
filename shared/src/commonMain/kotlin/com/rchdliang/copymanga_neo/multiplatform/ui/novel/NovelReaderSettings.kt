package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.NovelReaderPreferences
import com.rchdliang.copymanga_neo.domain.model.NovelReadingVolume
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppSelectionMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListGap
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyColumn
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText
import com.rchdliang.copymanga_neo.domain.reading.NovelDisplayDocument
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

private data class NovelSettingExcerpt(val heading: String, val first: String, val second: String)

private fun firstSentence(text: String): String {
    val ending = text.indexOfFirst { it in "。！？.!?" }
    return if (ending >= 0) text.substring(0, ending + 1) else text
}

private fun excerpt(volume: NovelReadingVolume?, line: Int, display: NovelDisplayDocument?): NovelSettingExcerpt {
    if (volume == null) return NovelSettingExcerpt("正文预览", "", "")
    val lines = (display?.displayed ?: volume.document).lines
    val position = volume.document.clampLine(line)
    val chapter = volume.sections.filter { it.type == 1 && it.start <= position }.maxByOrNull { it.start }
    val end = (chapter?.end ?: lines.size).coerceIn(position, lines.size)
    // 部分目录把章名本身算作起始行，另一些直接指向第一段正文。
    fun headingKey(text: String) = text.filterNot { it.isWhitespace() || it == '·' }
    val skipHeading = chapter != null && position == chapter.start &&
            headingKey(volume.document.lines[position]) == headingKey(chapter.name)
    val start = if (skipHeading) (position + 1).coerceAtMost(end) else position
    val paragraphs = lines.subList(start, end).asSequence()
        .map(String::trim).filter(String::isNotEmpty).take(2).toList()
    return NovelSettingExcerpt(
        chapter?.name ?: volume.volume.name,
        paragraphs.getOrNull(0).orEmpty(),
        paragraphs.getOrNull(1).orEmpty()
    )
}

@Composable
private fun NovelReadingSample(preferences: NovelReaderPreferences, content: NovelSettingExcerpt) {
    val style = novelTextStyle(preferences)
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("page-sample"), shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = preferences.margin.dp, vertical = 12.dp)) {
            Text(
                metadataText(content.heading), Modifier.testTag("sample-chapter"), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (content.first.isEmpty()) "汉字　かな　Aa　0O 1Il" else firstSentence(content.first),
                Modifier.testTag("sample-text"), style = style, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            if (content.second.isNotEmpty()) {
                Spacer(Modifier.height(preferences.paragraphSpacing.dp))
                Text(
                    firstSentence(content.second),
                    Modifier.testTag("sample-next"),
                    style = style,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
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
    val shown = format(local)
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("adjust-" + title), shape = novelSettingShapes(index, count).shape,
        color = MaterialTheme.colorScheme.surfaceBright
    ) {
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(
                    shown,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Slider(
                value = local,
                valueRange = range,
                steps = steps,
                onValueChange = { active = true; local = it; onChanged(it) },
                onValueChangeFinished = { active = false },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("slider-" + title)
                    .semantics { contentDescription = title; stateDescription = shown })
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NovelDropdownSetting(
    icon: ImageVector, title: String, key: String, options: List<Pair<String, String>>, value: String,
    index: Int, count: Int, enabled: Boolean = true, reason: String? = null, onChanged: (String) -> Unit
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
        SegmentedListItem(
            onClick = { open = true },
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
                Text(
                    options.firstOrNull { it.first == value }?.second.orEmpty(),
                    color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(
                        alpha = .38f
                    ),
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End
                )
            }
        ) { Text(title, style = MaterialTheme.typography.bodyLarge) }
        val anchor = press ?: IntOffset(if (rtl) inset else (area.width - inset).coerceAtLeast(0), area.height)
        Box(
            Modifier.align(Alignment.TopStart)
                .absoluteOffset { IntOffset(if (rtl) anchor.x - area.width else anchor.x, anchor.y) }.size(0.dp)
        ) {
            AppSelectionMenu(
                open && enabled,
                { open = false; press = null },
                options.map { it.first },
                value,
                { id -> options.first { it.first == id }.second },
                tagPrefix = "choice-" + key + "-",
                onSelect = onChanged
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun KeepScreenOnSetting(preferences: NovelReaderPreferences, onPreferences: (NovelReaderPreferences) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    SegmentedListItem(
        onClick = { onPreferences(preferences.copy(keepScreenOn = !preferences.keepScreenOn)) },
        modifier = Modifier.fillMaxWidth().testTag("screen-on")
            .semantics { role = Role.Switch; toggleableState = ToggleableState(preferences.keepScreenOn) },
        interactionSource = interaction,
        shapes = novelSettingShapes(1, 2),
        colors = novelSettingColors(),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { Icon(Icons.Outlined.LightMode, null) },
        trailingContent = {
            Switch(
                checked = preferences.keepScreenOn,
                onCheckedChange = null,
                interactionSource = interaction,
                thumbContent = {
                    Icon(
                        if (preferences.keepScreenOn) Icons.Outlined.Check else Icons.Outlined.Close,
                        null,
                        Modifier.size(SwitchDefaults.IconSize)
                    )
                })
        }) { Text("保持屏幕常亮", style = MaterialTheme.typography.bodyLarge) }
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
        NovelSettingHeading("阅读方式")
        Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
            NovelDropdownSetting(Icons.Outlined.Swipe, "翻阅", "mode", modes, preferences.mode, 0, 2) {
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
                2,
                enabled = preferences.mode == "PAGED",
                reason = if (preferences.mode == "SCROLL") "仅左右翻页时可用" else null
            ) { onPreferences(preferences.copy(columns = it)) }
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
            KeepScreenOnSetting(preferences, onPreferences)
        }
    }
}

@Composable
internal fun ColumnScope.NovelReaderSettings(
    preferences: NovelReaderPreferences,
    volume: NovelReadingVolume? = null,
    currentLine: Int = 0,
    onPreferences: (NovelReaderPreferences) -> Unit
) {
    val display = LocalNovelDisplay.current
    val sample = remember(volume, currentLine, display) { excerpt(volume, currentLine, display) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val typeScroll = rememberLazyListState();
    val readScroll = rememberLazyListState()
    PrimaryTabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
        listOf("排版", "阅读").forEachIndexed { i, n ->
            Tab(
                selected = tab == i,
                onClick = { tab = i },
                text = { Text(n, color = MaterialTheme.colorScheme.onSurface) })
        }
    }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale
        val pin = tab == 0 && maxHeight >= 460.dp * scale && preferences.fontSize * scale <= 29f
        val sampleAfterOptions = tab == 1 && (maxWidth < 360.dp || maxHeight < 440.dp * scale)
        Column(Modifier.fillMaxSize()) {
            if (pin) Box(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp)
            ) { NovelReadingSample(preferences, sample) }
            MouseDragLazyColumn(
                Modifier.weight(1f).fillMaxWidth(), state = if (tab == 0) typeScroll else readScroll,
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = if (pin) 8.dp else 12.dp,
                    bottom = 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!pin && !sampleAfterOptions) item(key = "sample") { NovelReadingSample(preferences, sample) }
                if (tab == 0) {
                    item(key = "font") { NovelTextSettings(preferences, onPreferences) }
                    item(key = "spacing") { NovelSpacingSettings(preferences, onPreferences) }
                } else {
                    item(key = "mode") { NovelPageModeSettings(preferences, onPreferences) }
                    item(key = "appearance") { NovelAppearanceSettings(preferences, onPreferences) }
                    if (sampleAfterOptions) item(key = "sample") { NovelReadingSample(preferences, sample) }
                }
            }
        }
    }
}
