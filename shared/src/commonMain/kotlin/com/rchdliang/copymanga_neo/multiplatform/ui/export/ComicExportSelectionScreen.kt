package com.rchdliang.copymanga_neo.multiplatform.ui.export

import com.rchdliang.copymanga_neo.multiplatform.ui.components.DialogActionButton
import com.rchdliang.copymanga_neo.multiplatform.ui.components.DialogActionRole
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LabelWithPill
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MetadataPill

import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyColumn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppAlertDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ComicExportSelectionScreen(
    viewModel: ComicExportSelectionViewModel,
    exportViewModel: ComicExportViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val exportUi by exportViewModel.uiState.collectAsStateWithLifecycle()
    val progress by exportViewModel.progress.collectAsStateWithLifecycle()
    var collapsed by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var rangeGroupId by rememberSaveable { mutableStateOf<String?>(null) }
    ActiveRouteLaunchedEffect(exportUi.started) {
        if (exportUi.started) onBack()
    }
    ComicExportDialogs(exportViewModel)

    Scaffold(
        topBar = {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val separateActions = maxWidth < 192.dp + 180.dp * LocalDensity.current.fontScale
                val actions: @Composable () -> Unit = {
                    val enabled = state.allKeys.isNotEmpty()
                    IconButton(onClick = viewModel::selectAll, enabled = enabled) { Icon(Icons.Default.SelectAll, "全选") }
                    IconButton(onClick = viewModel::invert, enabled = enabled) { Icon(Icons.Default.Deselect, "反选") }
                    IconButton(onClick = viewModel::clear, enabled = state.selected.isNotEmpty()) { Icon(Icons.Default.ClearAll, "清空") }
                }
                Column {
                    TopAppBar(
                        title = { LabelWithPill("选择导出章节", state.plan?.let { "${it.comics.size} 部" },
                            style = MaterialTheme.typography.titleLarge) },
                        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
                        actions = { if (!separateActions && state.plan != null) actions() }
                    )
                    if (separateActions && state.plan != null) Row(
                        Modifier.fillMaxWidth().padding(end = 4.dp), horizontalArrangement = Arrangement.End
                    ) { actions() }
                }
            }
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Button(
                        onClick = { viewModel.selectedPlan()?.let(exportViewModel::preparePlan) },
                        enabled = state.selected.isNotEmpty() && !state.loading && !exportUi.visible && !progress.running,
                        modifier = Modifier.widthIn(max = 840.dp).fillMaxWidth()
                    ) { Text("导出 ${state.selected.size} 章") }
                    ComicExportProgress(
                        exportViewModel.progress, exportViewModel::cancel,
                        Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(top = 8.dp)
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            when {
                state.loading -> Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularWavyProgressIndicator()
                    Text("检查章节…")
                }
                state.error != null -> Column(
                    Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = viewModel::load) { Text("重试") }
                }
                else -> MouseDragLazyColumn(
                    Modifier.widthIn(max = 840.dp).fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {

                    if (state.plan?.skipped?.isNotEmpty() == true) {
                        item(key = "skipped") { SkippedExportChapters(state.plan!!.skipped) }
                    }
                    state.groups.forEach { group ->
                        val expanded = group.id !in collapsed
                        item(key = "group:${group.id}") {
                            val count = group.keys.count { it in state.selected }
                            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
                                Row(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    TriStateCheckbox(
                                        state = when (count) {
                                            0 -> ToggleableState.Off
                                            group.keys.size -> ToggleableState.On
                                            else -> ToggleableState.Indeterminate
                                        },
                                        onClick = { viewModel.toggleGroup(group) },
                                        modifier = Modifier.semantics {
                                            contentDescription = "${group.comicName} · ${group.displayName()} · 全选本组"
                                        }
                                    )
                                    Column(Modifier.weight(1f).clickable {
                                        collapsed = if (expanded) collapsed + group.id else collapsed - group.id
                                    }.padding(vertical = 8.dp)) {
                                        ExportCountRow(group.comicName, "$count / ${group.chapters.size}",
                                            MaterialTheme.typography.titleSmall, group.displayName().takeUnless { group.name == "default" })
                                    }
                                    TextButton(onClick = { rangeGroupId = group.id }) { Text("区间") }
                                    IconButton(onClick = {
                                        collapsed = if (expanded) collapsed + group.id else collapsed - group.id
                                    }) { Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        if (expanded) "收起章节" else "展开章节") }
                                }
                            }
                        }
                        if (expanded) itemsIndexed(group.chapters, key = { _, chapter -> "chapter:${group.id}:${chapter.uuid}" }) { index, chapter ->
                            val key = ExportChapterKey(group.comic, chapter.uuid)
                            val selected = key in state.selected
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                    .toggleable(selected, role = Role.Checkbox, onValueChange = { viewModel.toggle(key) })
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(selected, onCheckedChange = null)
                                Spacer(Modifier.width(16.dp))
                                ExportCountRow("${index + 1}. ${chapter.name}", "${chapter.pages.size} 张",
                                    MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
    state.groups.firstOrNull { it.id == rangeGroupId }?.let { group ->
        if (LocalRouteActive.current) key(group.id) {
            ExportRangeDialog(group, onDismiss = { rangeGroupId = null }) { first, last ->
                viewModel.selectRange(group, first, last)
                rangeGroupId = null
            }
        }
    }
}

@Composable
private fun ExportCountRow(title: String, count: String, style: TextStyle, subtitle: String? = null, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Column(Modifier.align(Alignment.CenterVertically).padding(end = 8.dp)) {
            Text(metadataText(title), style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(metadataText(subtitle), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        MetadataPill(count, Modifier.align(Alignment.CenterVertically), compact = true)
    }
}

private fun ExportChapterGroup.displayName(): String = if (name == "default") "默认分组" else name

@Composable
internal fun SkippedExportChapters(skipped: List<String>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column {
        TextButton(onClick = { expanded = !expanded }) {
            LabelWithPill("未纳入", "${skipped.size} 项", style = MaterialTheme.typography.labelLarge, compact = true)
            Spacer(Modifier.width(4.dp))
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (expanded) "收起原因" else "查看原因")
        }
        if (expanded) skipped.forEach {
            Text(metadataText(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp))
        }
    }
}

@Composable
private fun ExportRangeDialog(group: ExportChapterGroup, onDismiss: () -> Unit, onSelect: (Int, Int) -> Unit) {
    var first by rememberSaveable { mutableStateOf("1") }
    var last by rememberSaveable { mutableStateOf(group.chapters.size.toString()) }
    val start = first.toIntOrNull()
    val end = last.toIntOrNull()
    val valid = start != null && end != null && start in 1..group.chapters.size && end in start..group.chapters.size
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择区间") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(metadataText("${group.comicName} · ${group.displayName()}"))
                Text("序号 1–${group.chapters.size} · 替换本组选择", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(first, { first = it }, label = { Text("起始序号") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    OutlinedTextField(last, { last = it }, label = { Text("结束序号") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
                if (valid) {
                    LabelWithPill(metadataText("${group.chapters[start - 1].name} 至 ${group.chapters[end - 1].name}"), "${end - start + 1} 章",
                        style = MaterialTheme.typography.bodySmall, compact = true)
                } else Text("序号范围无效", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { DialogActionButton("选择", { onSelect(start!!, end!!) }, enabled = valid) },
        dismissButton = { DialogActionButton("取消", onDismiss, DialogActionRole.Dismiss) }
    )
}
