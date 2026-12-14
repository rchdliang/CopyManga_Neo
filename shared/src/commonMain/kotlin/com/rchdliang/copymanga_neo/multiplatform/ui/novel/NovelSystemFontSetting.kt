package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.NovelReaderPreferences
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppAlertDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyColumn
import kotlinx.coroutines.CancellationException

private val builtInFonts = listOf("SYSTEM" to "系统默认", "SERIF" to "衬线", "SANS" to "无衬线")

@Composable
internal fun NovelSystemFontSetting(
    preferences: NovelReaderPreferences,
    onPreferences: (NovelReaderPreferences) -> Unit
) {
    val platform = LocalNovelReaderPlatform.current
    var open by rememberSaveable { mutableStateOf(false) }
    var fonts by remember(platform) { mutableStateOf<List<NovelSystemFont>?>(null) }
    var failed by remember(platform) { mutableStateOf(false) }
    LaunchedEffect(platform, open, preferences.systemFont != null) {
        if (platform?.supportsSystemFonts == true && fonts == null && (open || preferences.systemFont != null)) {
            failed = false
            try {
                fonts = platform.systemFonts()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                failed = true
            }
        }
    }
    val selected = fonts?.firstOrNull { it.id == preferences.systemFont }
    val fallback = builtInFonts.firstOrNull { it.first == preferences.font }?.second ?: "系统默认"
    val name = when {
        selected != null -> selected.name
        preferences.systemFont != null && platform?.supportsSystemFonts == true && fonts == null && !failed -> null
        else -> fallback
    }
    NovelFontEntry(name) { open = true }
    if (open) NovelFontPicker(preferences, fonts, failed, onPreferences) { open = false }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NovelFontEntry(name: String?, open: () -> Unit) {
    SegmentedListItem(
        onClick = open,
        modifier = Modifier.fillMaxWidth().testTag("font-entry"),
        shapes = novelSettingShapes(0, 3),
        colors = novelSettingColors(),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { Icon(Icons.Outlined.FontDownload, null) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    name ?: "正在读取…", Modifier.widthIn(max = 152.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (name == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium
                )
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp))
            }
        }) { Text("字体", style = MaterialTheme.typography.bodyLarge) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NovelFontOption(
    name: String,
    selected: Boolean,
    family: FontFamily?,
    weight: Int,
    index: Int,
    count: Int,
    onClick: () -> Unit
) {
    SegmentedListItem(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().semantics { role = Role.RadioButton },
        shapes = novelSettingShapes(index, count),
        colors = novelSettingColors(),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { RadioButton(selected = selected, onClick = null) }) {
        Text(
            name,
            fontFamily = family,
            fontWeight = androidx.compose.ui.text.font.FontWeight(weight),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun NovelFontPicker(
    preferences: NovelReaderPreferences,
    fonts: List<NovelSystemFont>?,
    error: Boolean,
    onPreferences: (NovelReaderPreferences) -> Unit,
    close: () -> Unit
) {
    val platform = LocalNovelReaderPlatform.current
    val usePreset = preferences.systemFont == null || platform?.supportsSystemFonts != true ||
            (fonts != null && fonts.none { it.id == preferences.systemFont })
    AppAlertDialog(onDismissRequest = close, title = { Text("字体") }, text = {
        MouseDragLazyColumn(
            Modifier.fillMaxWidth().heightIn(max = 392.dp).selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            item {
                Text(
                    "汉字　かな　Aa　0O 1Il", Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    style = novelTextStyle(preferences), maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            itemsIndexed(builtInFonts, key = { _, f -> "builtin-" + f.first }) { i, (id, name) ->
                NovelFontOption(
                    name,
                    usePreset && preferences.font == id,
                    novelFont(id),
                    preferences.fontWeight,
                    i,
                    builtInFonts.size
                ) { onPreferences(preferences.copy(font = id, systemFont = null)); close() }
            }
            if (platform?.supportsSystemFonts == true) {
                item { Box(Modifier.padding(top = 8.dp)) { NovelSettingHeading("设备字体") } }
                when {
                    error -> item { Text("无法读取设备字体", Modifier.padding(12.dp)) }
                    fonts == null -> item { Text("正在读取设备字体…", Modifier.padding(12.dp)) }
                    fonts.isEmpty() -> item { Text("没有可用的设备字体", Modifier.padding(12.dp)) }
                    else -> itemsIndexed(fonts, key = { _, font -> "device-" + font.id }) { i, font ->
                        NovelFontOption(
                            font.name,
                            font.id == preferences.systemFont,
                            platform.systemFontFamily(font.id, preferences.fontWeight),
                            preferences.fontWeight,
                            i,
                            fonts.size
                        ) {
                            onPreferences(preferences.copy(font = "SYSTEM", systemFont = font.id)); close()
                        }
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("关闭") } })
}
