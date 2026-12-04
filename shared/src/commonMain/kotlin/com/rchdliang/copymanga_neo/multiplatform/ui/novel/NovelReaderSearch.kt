package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import androidx.compose.material.icons.outlined.SearchOff

import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppSelectionMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyColumn
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.multiplatform.ui.components.edgeToEdgeDialogProperties
import com.rchdliang.copymanga_neo.domain.model.NovelTextRange
import com.rchdliang.copymanga_neo.domain.reading.NOVEL_SEARCH_MATCH_LIMIT
import com.rchdliang.copymanga_neo.domain.reading.NovelBookMatch
import com.rchdliang.copymanga_neo.domain.reading.NovelBookSearchProgress
import com.rchdliang.copymanga_neo.domain.reading.NovelSearchScope
import com.rchdliang.copymanga_neo.domain.reading.NovelTextMatch
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ConfirmationDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LabelWithPill
import kotlinx.coroutines.delay
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText

/** 搜索是覆盖在正文上的独立面板，IME 和结果数量不会改变阅读区尺寸。 */
@Composable
internal fun NovelReaderSearchOverlay(
    state: NovelReaderSearchUiState,
    onSearch: (String, NovelSearchScope) -> Unit,
    onCancel: () -> Unit,
    onSelect: (NovelBookMatch) -> Unit,
    onClose: () -> Unit,
    isBookTextCached: suspend () -> Boolean?
) {
    if (LocalRouteActive.current) AppDialog(
        onDismissRequest = onClose,
        properties = edgeToEdgeDialogProperties(dismissOnClickOutside = true)
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(WindowInsets.displayCutout)
                        .union(WindowInsets.ime)
                )
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = .32f))
                    .clickable(onClick = onClose)
            )
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .height((maxHeight * .84f).coerceAtMost(640.dp)),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp
            ) {
                NovelReaderSearchPanel(state, onSearch, onCancel, onSelect, onClose, isBookTextCached)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NovelReaderSearchPanel(
    state: NovelReaderSearchUiState,
    onSearch: (String, NovelSearchScope) -> Unit,
    onCancel: () -> Unit,
    onSelect: (NovelBookMatch) -> Unit,
    onClose: () -> Unit,
    isBookTextCached: suspend () -> Boolean? = { false }
) {
    var input by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(state.query, TextRange(state.query.length)))
    }
    val query = input.text.trim()
    val scope = state.scope
    var edited by rememberSaveable { mutableStateOf(false) }
    var checkingCache by remember { mutableStateOf(false) }
    var confirmBookSearch by rememberSaveable { mutableStateOf(false) }
    var scopeMenu by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val dirty = query != state.query
    val runSearch by rememberUpdatedState(onSearch)
    fun submit(selectedScope: NovelSearchScope = scope) {
        edited = false
        keyboard?.hide()
        if (selectedScope != scope || dirty || (!state.running && !state.progress.complete)) {
            runSearch(query, selectedScope)
        }
    }

    val canAutoSearch = edited && input.composition == null && LocalRouteActive.current &&
        !scopeMenu && !checkingCache && !confirmBookSearch
    LaunchedEffect(query, scope, canAutoSearch) {
        if (canAutoSearch) {
            if (query.isNotEmpty()) delay(400)
            edited = false
            if (dirty || (query.isNotEmpty() && !state.running && !state.progress.complete)) runSearch(query, scope)
        }
    }
    val submitBook by rememberUpdatedState { submit(NovelSearchScope.BOOK) }
    LaunchedEffect(checkingCache) {
        if (checkingCache) {
            when (isBookTextCached()) {
                true -> submitBook()
                false -> confirmBookSearch = true
                null -> Unit
            }
            checkingCache = false
        }
    }

    if (confirmBookSearch) ConfirmationDialog(
        title = "全书搜索",
        description = "将把全书的文本下载到本地，是否继续？",
        confirmLabel = "下载",
        onConfirm = {
            confirmBookSearch = false
            submit(NovelSearchScope.BOOK)
        },
        onDismiss = { confirmBookSearch = false }
    )

    val groups =
        remember(state.progress.matches) { state.progress.matches.groupBy { it.paragraphKey }.values.toList() }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val hits = state.progress.totalHits
            val badge = when {
                dirty || query.isEmpty() -> null
                hits > NOVEL_SEARCH_MATCH_LIMIT -> "${NOVEL_SEARCH_MATCH_LIMIT}+"
                hits > 0 || state.progress.complete -> hits.toString()
                else -> null
            }
            LabelWithPill(
                "全文搜索", badge, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "关闭搜索") }
        }
        OutlinedTextField(
            input, { next ->
                if (input.text != next.text) {
                    edited = true
                    if (state.running && next.text.trim() != state.query) onCancel()
                }
                input = next
            },
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            shape = MaterialTheme.shapes.large, maxLines = 2,
            placeholder = { Text("查找正文", color = MaterialTheme.colorScheme.onSurfaceVariant) },
            leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(20.dp)) },
            trailingIcon = {
                Row {
                    if (input.text.isNotEmpty()) IconButton(onClick = {
                        input = TextFieldValue()
                        edited = false
                        runSearch("", scope)
                    }) {
                        Icon(Icons.Outlined.Close, "清空搜索", Modifier.size(18.dp))
                    }
                    IconButton(onClick = { submit() }, enabled = query.isNotBlank()) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, "开始搜索")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() })
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "搜索范围", Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box {
                TextButton(onClick = { scopeMenu = true }, enabled = !checkingCache) {
                    Text(
                        if (scope == NovelSearchScope.BOOK) "全书" else "本卷",
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (LocalRouteActive.current) AppSelectionMenu(
                    expanded = scopeMenu, onDismissRequest = { scopeMenu = false },
                    choices = listOf(NovelSearchScope.VOLUME, NovelSearchScope.BOOK), selected = scope,
                    label = { if (it == NovelSearchScope.BOOK) "全书" else "本卷" }
                ) { choice ->
                    if (choice == NovelSearchScope.BOOK && choice != scope) {
                        keyboard?.hide()
                        checkingCache = true
                    } else submit(choice)
                }
            }
        }
        val progress = state.progress
        if (!dirty && progress.skippedVolumes.isNotEmpty()) {
            val skipped = progress.skippedVolumes
            Text(
                metadataText("游客无法读取，已跳过 ${skipped.size} 卷：" + skipped.joinToString("、", limit = 3, truncated = "…")),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
        val emptyResult = !state.running && progress.complete && progress.totalHits == 0 && progress.error == null
        if (query.isBlank() || dirty || emptyResult) {
            val title = when {
                query.isBlank() -> "搜索正文"
                dirty -> "准备搜索"
                progress.skippedVolumes.isNotEmpty() -> "已搜索的卷中没有匹配的文字"
                else -> "没有匹配的文字"
            }
            EmptyContent(
                if (emptyResult && !dirty && query.isNotBlank()) Icons.Outlined.SearchOff else Icons.Outlined.Search,
                title = title, modifier = Modifier.weight(1f),
                description = when {
                    query.isBlank() -> "输入关键词，或长按正文中的文字搜索。"
                    dirty -> "停止输入后自动搜索。"
                    else -> "试试其他关键词。"
                }
            )
            return@Column
        }
        if (state.running || !progress.complete) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val summary = when {
                    state.running -> "正在搜索…"
                    progress.error != null -> "搜索中断"
                    else -> "搜索已暂停"
                }
                Text(summary, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                if (state.running) TextButton(onClick = onCancel) { Text("停止") }
                else TextButton(onClick = { submit() }) { Text(if (progress.error == null) "继续" else "重试") }
            }
        }
        if (state.running) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (state.scope == NovelSearchScope.BOOK && progress.totalVolumes > 0) {
                    val processed = progress.completedVolumes + progress.skippedVolumes.size
                    LinearWavyProgressIndicator(
                        progress = { processed.toFloat() / progress.totalVolumes },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("已处理 $processed / ${progress.totalVolumes} 卷",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        if (!dirty) state.progress.error?.let { error ->
            Text(
                metadataText(error), Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall
            )
        }
        if (!dirty && state.progress.totalHits > state.progress.matches.size) {
            Text(
                "显示前 " + state.progress.matches.size + " 处，可缩小关键词继续查找。",
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
        MouseDragLazyColumn(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (!dirty) itemsIndexed(
                groups,
                key = { _, group -> group.first().paragraphKey }) { index, group ->
                val hit = group.firstOrNull { it.key == state.selected?.key } ?: group.first()
                val active =
                    group.any { it.key == state.selected?.key } || state.selected == null && index == 0
                val colors = MaterialTheme.colorScheme
                val match = hit.match
                val excerpt = remember(match, colors) {
                    AnnotatedString.Builder(match.excerpt).apply {
                        if (match.matchStart < match.matchEnd)
                            addStyle(SpanStyle(color = colors.primary), match.matchStart, match.matchEnd)
                    }.toAnnotatedString()
                }
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = if (active) colors.secondaryContainer else colors.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { keyboard?.hide(); onSelect(hit) }
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Text(
                            (index + 1).toString(),
                            Modifier
                                .width(24.dp)
                                .padding(top = 2.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                metadataText(if (hit.chapterName.isBlank() || hit.chapterName == hit.volumeName) hit.volumeName
                                    else hit.volumeName + " · " + hit.chapterName),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurface
                            )
                            Text(
                                excerpt,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        if (group.size > 1) Text(
                            group.size.toString() + "处", Modifier.padding(start = 4.dp),
                            style = MaterialTheme.typography.labelSmall, color = colors.primary
                        )
                        else Icon(
                            Icons.Outlined.ChevronRight,
                            null,
                            Modifier.size(18.dp),
                            tint = colors.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun NovelReaderSearchNavigation(
    state: NovelReaderSearchUiState, onMove: (Int) -> Unit, onOpen: () -> Unit, onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val index = state.progress.matches.indexOfFirst { it.key == state.selected?.key }
    val more = !state.progress.complete || state.progress.totalHits > state.progress.matches.size
    Surface(
        modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 3.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onMove(-1) },
                enabled = index > 0
            ) { Icon(Icons.Outlined.ChevronLeft, "上一处匹配") }
            TextButton(onClick = onOpen) {
                Text(
                    (index + 1).coerceAtLeast(1).toString() + " / " + state.progress.matches.size +
                            if (more) "+" else "", color = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(
                onClick = { onMove(1) },
                enabled = index >= 0 && index < state.progress.matches.lastIndex
            ) {
                Icon(Icons.Outlined.ChevronRight, "下一处匹配")
            }
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "结束搜索") }
        }
    }
}

@Preview(name = "全文搜索 · 手机", showBackground = true, widthDp = 412, heightDp = 620)
@Preview(name = "全文搜索 · 平板", showBackground = true, widthDp = 640, heightDp = 620)
@Preview(
    name = "全文搜索 · 深色",
    showBackground = true,
    widthDp = 412,
    heightDp = 620,
    uiMode = 0x20 // Android-compatible preview NIGHT_YES metadata, without an Android dependency.
)
@Composable
private fun NovelSearchPreview() {
    val hits = listOf(
        NovelBookMatch(
            "one", "第一卷", "第二章 · 旅途",
            NovelTextMatch(
                NovelTextRange(2, 1, 2, 3),
                "街边的店铺刚刚打开，下一段旅途已经在等待。",
                13,
                15
            )
        ),
        NovelBookMatch(
            "two", "第二卷", "第三章 · 新的城市",
            NovelTextMatch(
                NovelTextRange(4, 0, 4, 2),
                "沿着道路，她继续这场旅途。桥对岸传来钟声。",
                10,
                12
            )
        )
    )
    val state = NovelReaderSearchUiState(
        query = "旅途", scope = NovelSearchScope.BOOK,
        visible = true, progress = NovelBookSearchProgress(hits, 2, 2, 2, 2, complete = true)
    )
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            NovelReaderSearchPanel(state, { _, _ -> }, {}, {}, {})
        }
    }
}
