package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material.icons.outlined.Keyboard
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListGap
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListHeading
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListRow
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.ReaderToolsSettings

internal fun readerLayoutStatus(mode: String, active: Boolean, continuous: Boolean): String = when {
    continuous -> "连续阅读使用单页"
    mode == "SINGLE" -> "当前使用单页"
    mode == "AUTO" && active -> "当前使用双页 · 随窗口调整"
    mode == "AUTO" -> "当前使用单页 · 窗口较宽时显示双页"
    active -> "当前使用双页"
    else -> "当前使用单页 · 横向宽屏可显示双页"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderSpreadOptions(
    tools: ReaderToolsSettings, onChange: ((ReaderToolsSettings) -> ReaderToolsSettings) -> Unit,
    chapter: String?, page: Int, count: Int, spreadActive: Boolean, continuous: Boolean,
    pageLayout: String, onPageLayoutChange: (String) -> Unit
) {
    ReaderDisplayChoice(Icons.Outlined.ViewWeek, "页面布局", pageLayout, listOf("SINGLE", "DOUBLE", "AUTO"),
        { when (it) { "DOUBLE" -> "双页"; "AUTO" -> "自动"; else -> "单页" } }, last = false, onSelect = onPageLayoutChange)
}

@Composable
internal fun ReaderPairingOption(tools: ReaderToolsSettings, onChange: ((ReaderToolsSettings) -> ReaderToolsSettings) -> Unit,
    chapter: String?, page: Int, count: Int,
    firstPageSingle: () -> Boolean = { true }, onFirstPageSingleChange: (Boolean) -> Unit = {},
    chapterName: String? = null) {
    val navigate = LocalReaderSettingsNavigation.current
    val currentTools by rememberUpdatedState(tools)
    ReaderSettingsLink(Icons.Outlined.ViewWeek, "本章配页", index = 0, count = 2, enabled = !chapter.isNullOrBlank()) {
        navigate(ReaderSettingsPage("本章配页", grouped = true, titleWeight = FontWeight.Normal, secondaryAction = {
            if (chapter != null && currentTools.pairingRestarts[chapter].orEmpty().isNotEmpty()) {
                TextButton(onClick = {
                    onChange { it.copy(pairingRestarts = it.pairingRestarts - chapter) }
                    navigate(null)
                }) { Text("恢复默认配页") }
            }
        }) {
            Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
                GroupedListHeading("整部漫画", FontWeight.Normal)
                ReaderSettingSwitch(Icons.Outlined.ViewWeek, "每章首张单页", firstPageSingle(), useReadingSettingsRow = false, change = onFirstPageSingleChange)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GroupedListHeading(chapterName?.takeIf { it.isNotBlank() }?.let { "仅本章 · ${metadataText(it)}" } ?: "仅本章", FontWeight.Normal)
                ReaderPairingEditor(currentTools, onChange, chapter, page, count) { navigate(null) }
            }
        })
    }
}

internal fun validPairingInput(input: String, count: Int): Int? = input.toIntOrNull()?.minus(1)?.takeIf { it in 0 until (count - 1) }

@Composable
internal fun ReaderPairingEditor(
    tools: ReaderToolsSettings,
    onChange: ((ReaderToolsSettings) -> ReaderToolsSettings) -> Unit,
    chapter: String?,
    page: Int,
    count: Int,
    done: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    if (chapter.isNullOrBlank() || count < 2) {
        Text("本章没有可调整的配页", color = colors.onSurfaceVariant)
        return
    }

    var input by remember(chapter, page) { mutableStateOf((page + 1).toString()) }
    val target = validPairingInput(input, count)
    val boundaries = tools.pairingRestarts[chapter].orEmpty()
    val duplicate = target in boundaries
    val currentPage = input.toIntOrNull()
    val canStepBack = currentPage != null && currentPage in 2..count
    val canStepForward = target != null && target < count - 2

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = input, onValueChange = { input = it }, singleLine = true,
                label = { Text("起始页") }, modifier = Modifier.weight(1f).semantics {
                    if (target == null) error("请输入 1–${count - 1} 的页码")
                    else if (duplicate) stateDescription = "此处已调整"
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = target == null
            )
            IconButton(enabled = canStepBack, onClick = { currentPage?.let { input = (it - 1).toString() } }) {
                Icon(Icons.Outlined.Remove, "起始页减一")
            }
            IconButton(enabled = canStepForward, onClick = { target?.let { input = (it + 2).toString() } }) {
                Icon(Icons.Outlined.Add, "起始页加一")
            }
        }
        Button(enabled = target != null && !duplicate, modifier = Modifier.align(Alignment.End), onClick = {
            val start = target ?: return@Button
            onChange { current ->
                val updated = (current.pairingRestarts[chapter].orEmpty() + start).distinct().sorted()
                current.copy(pairingRestarts = current.pairingRestarts + (chapter to updated))
            }
            done()
        }) { Text("应用") }
    }
    Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
        GroupedListHeading("已保存的调整", FontWeight.Normal)
        if (boundaries.isEmpty()) Text("本章使用默认配页", style = typography.bodyMedium, color = colors.onSurfaceVariant)
        else {
            boundaries.forEachIndexed { index, start ->
                GroupedListRow(Icons.Outlined.ViewWeek, "从第 ${start + 1} 页起",
                    first = index == 0, last = index == boundaries.lastIndex, labelWeight = FontWeight.Normal, trailing = {
                        IconButton(modifier = Modifier.size(48.dp), onClick = {
                            onChange { current ->
                                val remaining = current.pairingRestarts[chapter].orEmpty() - start
                                val restarts = if (remaining.isEmpty()) current.pairingRestarts - chapter
                                    else current.pairingRestarts + (chapter to remaining)
                                current.copy(pairingRestarts = restarts)
                            }
                            done()
                        }) {
                            Icon(Icons.Outlined.Close, contentDescription = "移除从第 ${start + 1} 页起的配页调整",
                                tint = colors.onSurfaceVariant)
                        }
                    })
            }
        }
    }
}

@Composable
internal fun ReaderOperationHelp() {
    val navigate = LocalReaderSettingsNavigation.current
    ReaderSettingsLink(Icons.AutoMirrored.Outlined.HelpOutline, "操作说明", index = 1, count = 2) {
        navigate(ReaderSettingsPage("操作说明", grouped = true) {
            Column {
                GroupedListHeading("触控")
                Text("轻点两侧或滑动翻页，双击或双指缩放。放大后拖动平移，复原后点左右 15% 区域翻页。",
                    style = MaterialTheme.typography.bodyMedium)
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 400.dp
                val bindings = listOf(
                    "按阅读方向翻页" to "← / →",
                    "长图上下滚动" to "↑、↓、滚轮或鼠标左键拖动",
                    "按屏滚动 / 翻页" to "PageUp、PageDown / 空格、Shift＋空格",
                    "缩放 / 复原" to "＋、－ / 0",
                    "平移画面" to "放大后用方向键或滚轮",
                    "以指针为中心缩放" to "Ctrl＋滚轮",
                    "输入框获得焦点" to "暂停阅读快捷键"
                )
                Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
                    GroupedListHeading("键盘与鼠标")
                    bindings.forEachIndexed { index, (action, keys) ->
                        ReaderSettingsRow(Icons.Outlined.Keyboard, action, supporting = keys.takeUnless { wide },
                            first = index == 0, last = index == bindings.lastIndex,
                            trailing = if (!wide) null else {
                                { Text(keys, Modifier.widthIn(max = 160.dp), style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            })
                    }
                }
            }
        })
    }
}
