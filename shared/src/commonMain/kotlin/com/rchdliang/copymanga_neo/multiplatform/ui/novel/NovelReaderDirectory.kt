/*
 * Fast scroller adapted from Kixyu Book ReaderDirectory.kt.
 * Copyright (c) 2026 kkyu9527. MIT License; see assets/licenses/kixyubook-MIT.txt.
 * https://github.com/kkyu9527/kixyubook
 */
package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import com.rchdliang.copymanga_neo.multiplatform.ui.components.DialogActionButton
import com.rchdliang.copymanga_neo.multiplatform.ui.components.DialogActionRole
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LabelWithPill
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MetadataPill

import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyColumn
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.multiplatform.ui.components.edgeToEdgeDialogProperties
import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import com.rchdliang.copymanga_neo.domain.model.NovelAnnotation
import com.rchdliang.copymanga_neo.domain.model.NovelCachedVolume
import com.rchdliang.copymanga_neo.domain.model.ChapterDownloadStatus
import com.rchdliang.copymanga_neo.domain.model.DownloadTaskStatus
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import com.rchdliang.copymanga_neo.domain.model.NovelSection
import com.rchdliang.copymanga_neo.domain.model.NovelVolume
import com.rchdliang.copymanga_neo.domain.model.displayBookTitle
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import com.rchdliang.copymanga_neo.multiplatform.ui.components.userFacingError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** 手机使用底部圆角面板，大窗口使用左侧目录；面板始终覆盖正文，不触发阅读重排。 */
@Composable
internal fun NovelReaderDirectoryOverlay(
    state: NovelReaderState,
    currentLine: Int,
    skipCacheConfirmation: Boolean,
    onCacheBookText: (skipFutureConfirmation: Boolean) -> Unit,
    bookmarks: List<LocalReadingRecord>,
    showBookmarks: Boolean,
    onSection: (NovelVolume, NovelSection) -> Unit,
    loadChapters: suspend (String) -> Result<List<NovelSection>>,
    onReload: () -> Unit,
    onBookmark: (LocalReadingRecord) -> Unit,
    onDeleteBookmark: (LocalReadingRecord) -> Unit,
    onDismiss: () -> Unit,
    annotations: List<NovelAnnotation> = emptyList(),
    onAnnotation: (NovelAnnotation) -> Unit = {},
    onEditAnnotation: (NovelAnnotation) -> Unit = {},
    onDeleteAnnotation: (NovelAnnotation) -> Unit = {}
) {
    if (LocalRouteActive.current) AppDialog(
        onDismissRequest = onDismiss,
        properties = edgeToEdgeDialogProperties(dismissOnClickOutside = true)
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(WindowInsets.displayCutout)
                )
        ) {
            val expanded = maxWidth >= 840.dp
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = .32f))
                    .clickable(onClick = onDismiss)
            )
            Surface(
                modifier = Modifier
                    .align(if (expanded) Alignment.CenterStart else Alignment.BottomCenter)
                    .padding(12.dp)
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .height(if (expanded) maxHeight - 24.dp else maxHeight * .84f),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp
            ) {
                var confirmCache by rememberSaveable(state.detailPath) { mutableStateOf(false) }
                if (confirmCache) NovelBookTextCacheDialog(
                    onDismiss = { confirmCache = false },
                    onConfirm = { skip ->
                        confirmCache = false
                        onCacheBookText(skip)
                    }
                )
                NovelReaderDirectory(
                    state, currentLine, {
                        if (skipCacheConfirmation) onCacheBookText(false) else confirmCache = true
                    }, bookmarks, showBookmarks, onSection, loadChapters, onReload,
                    onBookmark, onDeleteBookmark, onDismiss,
                    annotations = annotations, onAnnotation = onAnnotation,
                    onEditAnnotation = onEditAnnotation, onDeleteAnnotation = onDeleteAnnotation
                )
            }
        }
    }
}

@Composable
internal fun NovelBookTextCacheDialog(onDismiss: () -> Unit, onConfirm: (Boolean) -> Unit) {
    var skip by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("缓存全书") },
        text = {
            Column {
                Text("将把全书的文本缓存到本地，不包括图片。已下载或已缓存的卷会直接复用。")
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp)
                        .toggleable(value = skip, role = Role.Checkbox, onValueChange = { skip = it })
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = skip, onCheckedChange = null)
                    Spacer(Modifier.width(12.dp))
                    Text("不再提示")
                }
            }
        },
        confirmButton = { DialogActionButton("缓存", { onConfirm(skip) }) },
        dismissButton = { DialogActionButton("取消", onDismiss, DialogActionRole.Dismiss) }
    )
}

private sealed interface NovelDirectoryRow {
    val key: String

    data class Volume(val volume: NovelVolume) : NovelDirectoryRow {
        override val key = "volume:${volume.id}"
    }

    data class Chapter(val volume: NovelVolume, val section: NovelSection?, val index: Int) : NovelDirectoryRow {
        override val key = "chapter:${volume.id}:${section?.key ?: "opening"}"
    }
}

/** 展开分卷时缓存正文，选择章节时才移动阅读位置。 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NovelReaderDirectory(
    state: NovelReaderState,
    currentLine: Int,
    onCacheBookText: () -> Unit,
    bookmarks: List<LocalReadingRecord>,
    showBookmarks: Boolean = false,
    onSection: (NovelVolume, NovelSection) -> Unit,
    loadChapters: suspend (String) -> Result<List<NovelSection>>,
    onReload: () -> Unit,
    onBookmark: (LocalReadingRecord) -> Unit,
    onDeleteBookmark: (LocalReadingRecord) -> Unit,
    onDismiss: () -> Unit,
    annotations: List<NovelAnnotation> = emptyList(),
    onAnnotation: (NovelAnnotation) -> Unit = {},
    onEditAnnotation: (NovelAnnotation) -> Unit = {},
    onDeleteAnnotation: (NovelAnnotation) -> Unit = {}
) {
    val reading = state.reader ?: return
    val volume = reading.volume
    val sections = remember(reading.sections, reading.document) { reading.directoryChapters() }
    val cachedById = remember(state.cachedVolumes) { state.cachedVolumes.associateBy { it.volume.id } }
    val volumes = remember(state.volumes, state.cachedVolumes, volume) {
        (state.volumes + state.cachedVolumes.map { it.volume } + volume).distinctBy { it.id }.sortedBy { it.index }
    }
    val catalogueIds = remember(state.volumes, volume.id) { state.volumes.mapTo(mutableSetOf(volume.id)) { it.id } }
    val remainingCount = catalogueIds.count { it !in cachedById }
    val cacheKnown = state.cacheIndexReady && state.volumes.isNotEmpty() && state.volumesError == null
    val allCached = cacheKnown && remainingCount == 0
    val downloadingId = when (state.downloadInfo?.status) {
        DownloadTaskStatus.REQUESTING_PAGE, DownloadTaskStatus.DOWNLOADING ->
            state.downloadTask?.volumes?.firstOrNull { it.status == ChapterDownloadStatus.DOWNLOADING }?.id
        else -> null
    }
    val currentChapter = sections.indexOfLast { it.start <= currentLine }
    var tab by rememberSaveable { mutableIntStateOf(if (showBookmarks) 1 else 0) }
    var expandedId by rememberSaveable(volume.id) { mutableStateOf<String?>(volume.id) }
    val directories = remember(state.owner, state.mode, reading.book.path) { mutableStateMapOf<String, List<NovelSection>>() }
    var directoryError by remember(expandedId) { mutableStateOf<String?>(null) }
    var loadingVolumeId by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val expandedSections = if (expandedId == volume.id) sections else expandedId?.let { directories[it] }.orEmpty()

    LaunchedEffect(expandedId, tab, retry) {
        val id = expandedId ?: return@LaunchedEffect
        if (tab != 0) return@LaunchedEffect
        if (id == volume.id && (!state.cacheIndexReady || id in cachedById)) return@LaunchedEffect
        if (id in directories && id in cachedById) return@LaunchedEffect
        directories.remove(id)
        directoryError = null
        loadingVolumeId = id
        try {
            val result = loadChapters(id)
            ensureActive()
            result.fold(
                onSuccess = { directories[id] = it },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    directoryError = userFacingError(error, "正文暂时无法缓存")
                }
            )
        } finally {
            if (loadingVolumeId == id) loadingVolumeId = null
        }
    }
    val rows = remember(volumes, expandedId, expandedSections) {
        buildList<NovelDirectoryRow> {
            for (item in volumes) {
                add(NovelDirectoryRow.Volume(item))
                if (item.id == expandedId) {
                    add(NovelDirectoryRow.Chapter(item, null, -1))
                    expandedSections.forEachIndexed { index, section -> add(NovelDirectoryRow.Chapter(item, section, index)) }
                }
            }
        }
    }

    fun selectedIndex(items: List<NovelDirectoryRow>): Int = items.indexOfFirst {
        it is NovelDirectoryRow.Chapter && it.volume.id == volume.id && it.index == currentChapter
    }.takeIf { it >= 0 } ?: items.indexOfFirst {
        it is NovelDirectoryRow.Volume && it.volume.id == volume.id
    }.coerceAtLeast(0)

    val list = rememberLazyListState(
        initialFirstVisibleItemIndex = (selectedIndex(rows) - 2).coerceAtLeast(0)
    )
    val scope = rememberCoroutineScope()
    val latestRows by rememberUpdatedState(rows)
    fun locate() {
        expandedId = volume.id
        scope.launch {
            val ready = snapshotFlow { latestRows }.first { items ->
                items.any { it is NovelDirectoryRow.Chapter && it.volume.id == volume.id }
            }
            val target = (selectedIndex(ready) - 2).coerceAtLeast(0)
            snapshotFlow { list.layoutInfo.totalItemsCount }.first { it == ready.size }
            list.animateScrollToItem(target)
        }
    }
    ActiveRouteLaunchedEffect(tab) { if (tab == 0) onReload() }
    LaunchedEffect(volumes, tab, expandedId) {
        val id = expandedId ?: return@LaunchedEffect
        if (tab != 0) return@LaunchedEffect
        val target = if (id == volume.id) (selectedIndex(rows) - 2).coerceAtLeast(0)
            else rows.indexOfFirst { it is NovelDirectoryRow.Volume && it.volume.id == id }
        if (target >= 0) list.scrollToItem(target)
    }

    val bookmarkedVolumes = remember(bookmarks) { bookmarks.mapTo(hashSetOf()) { it.chapter } }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                LabelWithPill(
                    label = "目录",
                    badge = if (state.volumes.isNotEmpty()) "${volumes.size} 卷" else null,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    metadataText(displayBookTitle(reading.book.path, reading.book.name)),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "关闭目录") }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            val showIcons = maxWidth >= 330.dp * LocalDensity.current.fontScale
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(
                    Triple("章节", Icons.AutoMirrored.Outlined.FormatListBulleted, null),
                    Triple("书签", Icons.Outlined.Bookmarks, bookmarks.size),
                    Triple("标注", Icons.Outlined.FormatColorFill, annotations.size)
                ).forEachIndexed { index, (title, icon, count) ->
                    SegmentedButton(
                        selected = tab == index, onClick = { tab = index },
                        shape = SegmentedButtonDefaults.itemShape(index, 3),
                        contentPadding = PaddingValues(horizontal = if (showIcons) 8.dp else 3.dp),
                        icon = { if (showIcons) Icon(icon, null, Modifier.size(18.dp)) }
                    ) { LabelWithPill(title, count?.toString(), style = MaterialTheme.typography.labelLarge, compact = true) }
                }
            }
        }
        if (tab == 0) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val hasPendingText = cacheKnown && !allCached
                Button(
                    onClick = onCacheBookText,
                    enabled = hasPendingText && !state.cachingBookText,
                    colors = if (hasPendingText) ButtonDefaults.buttonColors(
                        disabledContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ) else ButtonDefaults.textButtonColors(),
                    contentPadding = if (hasPendingText) ButtonDefaults.ButtonWithIconContentPadding
                        else ButtonDefaults.TextButtonContentPadding
                ) {
                    val label = when {
                        allCached -> "已缓存"
                        state.cachingBookText -> "缓存中"
                        else -> "缓存全书"
                    }
                    Icon(if (allCached) Icons.Outlined.CheckCircle else Icons.Outlined.Download,
                        contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    LabelWithPill(label, remainingCount.takeIf { hasPendingText }?.toString(),
                        style = MaterialTheme.typography.labelLarge, compact = true)
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = ::locate) {
                    Icon(Icons.Outlined.MyLocation, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("当前章节", color = MaterialTheme.colorScheme.primary)
                }
            }
            if (state.cachingBookText && cacheKnown) {
                val fraction by animateFloatAsState((catalogueIds.size - remainingCount).toFloat() / catalogueIds.size)
                LinearWavyProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                        .semantics { contentDescription = "全书正文缓存进度" }
                )
            } else if (state.volumesLoading || state.cachingBookText) {
                LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp))
            }
            state.volumesError?.let { error ->
                Row(
                    Modifier.padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        error,
                        Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(onClick = onReload) {
                        Text(
                            "重试",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val fastScroll = rows.size >= 30
                MouseDragLazyColumn(
                    Modifier
                        .fillMaxSize()
                        .padding(end = if (fastScroll) 32.dp else 0.dp),
                    state = list, contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    rows.forEach { row ->
                        if (row is NovelDirectoryRow.Volume) stickyHeader(key = row.key) {
                            val id = row.volume.id
                            val current = id == volume.id
                            val cached = cachedById[id]
                            NovelDirectoryVolume(
                                row.volume, current, row.volume.id == expandedId,
                                chapterCount = cached?.let { if (current) sections.size else directories[id]?.size ?: it.chapterCount },
                                caching = id == downloadingId || (cached == null && (id == state.cachingTextVolumeId || id == loadingVolumeId)),
                                bookmarked = row.volume.id in bookmarkedVolumes,
                                onExpand = { expandedId = row.volume.id.takeUnless { it == expandedId } }
                            )
                            if (expandedId == row.volume.id && directoryError != null) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(directoryError.orEmpty(), Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                                    TextButton(onClick = { retry++ }) { Text("重试") }
                                }
                            }
                        } else item(key = row.key) {
                            val chapter = row as NovelDirectoryRow.Chapter
                            val section = chapter.section
                            val selected = chapter.volume.id == volume.id && chapter.index == currentChapter
                            val end = expandedSections.getOrNull(chapter.index + 1)?.start ?: Int.MAX_VALUE
                            val hasBookmark = bookmarks.any { mark ->
                                mark.chapter == chapter.volume.id && mark.line in (section?.start ?: 0) until end
                            }
                            ListItem(
                                headlineContent = {
                                    Text(metadataText(section?.name?.trim()?.ifBlank { "未命名章节" }
                                        ?: "卷首 / 完整正文"),
                                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                                },
                                leadingContent = {
                                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                                        Text(
                                            if (section != null) "${chapter.index + 1}" else "·",
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                },
                                trailingContent = {
                                    if (hasBookmark) Icon(
                                        Icons.Filled.Bookmark,
                                        "有书签",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                modifier = Modifier
                                    .padding(
                                        start = 28.dp,
                                        end = 12.dp,
                                        top = 2.dp,
                                        bottom = 2.dp
                                    )
                                    .clip(MaterialTheme.shapes.large)
                                    .semantics { this.selected = selected }
                                    .clickable(role = Role.Button) {
                                        onSection(
                                            chapter.volume, section ?: NovelSection(
                                                "",
                                                "卷首",
                                                1,
                                                0,
                                                0,
                                                null
                                            )
                                        )
                                    },
                                colors = ListItemDefaults.colors(
                                    containerColor =
                                        if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                            )
                        }
                    }
                }
                if (fastScroll) NovelDirectoryFastScroller(
                    rows.size, list,
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .padding(vertical = 8.dp)
                )
            }
        } else if (tab == 1) NovelReaderBookmarks(bookmarks, reading, onBookmark, onDeleteBookmark)
        else NovelReaderAnnotations(annotations, onAnnotation, onEditAnnotation, onDeleteAnnotation, volume.id)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NovelDirectoryVolume(
    volume: NovelVolume, current: Boolean, expanded: Boolean,
    chapterCount: Int?, caching: Boolean, bookmarked: Boolean, onExpand: () -> Unit
) {
    Surface(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        val expandAction = (if (expanded) "收起" else "展开") + (if (current) "本卷" else volume.name) + "章节"
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = expandAction, onClick = onExpand)
                .semantics { stateDescription = if (expanded) "已展开" else "已收起" }
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (current) Icon(if (expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight,
                    expandAction, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Text(
                metadataText(volume.name), Modifier.weight(1f).padding(vertical = 12.dp, horizontal = 4.dp),
                maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            if (bookmarked) Icon(
                Icons.Filled.Bookmark, "本卷有书签", Modifier.padding(start = 8.dp).size(20.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            if (caching) {
                CircularWavyProgressIndicator(
                    modifier = Modifier.padding(start = 8.dp).size(22.dp).semantics { contentDescription = "缓存中" }
                )
            } else if (chapterCount != null) {
                MetadataPill("$chapterCount 章", Modifier.padding(start = 8.dp), compact = true,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            }
        }
    }
}

@Composable
private fun NovelDirectoryFastScroller(
    count: Int,
    list: LazyListState,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val thumbPx = with(LocalDensity.current) { 48.dp.toPx() }
    var trackPx by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var scrollJob by remember { mutableStateOf<Job?>(null) }
    val listFraction by remember(list, count) {
        derivedStateOf { list.firstVisibleItemIndex.toFloat() / (count - 1).coerceAtLeast(1) }
    }

    fun scroll(value: Float) {
        dragFraction = value.coerceIn(0f, 1f)
        scrollJob?.cancel()
        scrollJob = scope.launch { list.scrollToItem(((count - 1) * dragFraction).roundToInt()) }
    }

    val travel = (trackPx - thumbPx).coerceAtLeast(0f)
    Box(
        modifier
            .width(32.dp)
            .onSizeChanged { trackPx = it.height.toFloat() }
            .pointerInput(count, thumbPx) {
                detectTapGestures { point ->
                    scroll(
                        (point.y - thumbPx / 2) / (size.height - thumbPx).coerceAtLeast(
                            1f
                        )
                    )
                }
            }
    ) {
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxHeight()
                .width(2.dp)
                .background(
                    MaterialTheme.colorScheme.outlineVariant,
                    MaterialTheme.shapes.extraLarge
                )
        )
        Surface(
            Modifier
                .align(Alignment.TopCenter)
                .offset {
                    IntOffset(
                        0,
                        (travel * if (dragging) dragFraction else listFraction).roundToInt()
                    )
                }
                .size(28.dp, 48.dp)
                .draggable(
                    state = rememberDraggableState { delta ->
                        scroll(
                            dragFraction + delta / travel.coerceAtLeast(
                                1f
                            )
                        )
                    },
                    orientation = Orientation.Vertical,
                    onDragStarted = { dragging = true; dragFraction = listFraction },
                    onDragStopped = { dragging = false }
                ),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Icon(
                Icons.Outlined.DragHandle, "快速滚动目录", Modifier.padding(4.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Preview(name = "小说目录 · 手机", showBackground = true, widthDp = 412, heightDp = 720)
@Preview(name = "小说目录 · 平板侧栏", showBackground = true, widthDp = 480, heightDp = 760)
@Preview(
    name = "小说目录 · 深色",
    showBackground = true,
    widthDp = 412,
    heightDp = 720,
    uiMode = 0x20 // Android-compatible preview NIGHT_YES metadata, without an Android dependency.
)
@Composable
private fun NovelReaderDirectoryPreview() {
    val volume = previewNovelVolume()
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            NovelReaderDirectory(
                NovelReaderState(
                    cacheIndexReady = true, cachingBookText = true, cachingTextVolumeId = "previous",
                    cachedVolumes = listOf(NovelCachedVolume(RequestMode.WEB, "preview", volume.book, volume.volume,
                        0, 1, 0, chapterCount = volume.directoryChapters().size)),
                    reader = volume, volumes = listOf(
                        volume.volume.copy(id = "previous", name = "序卷", index = -1),
                        volume.volume,
                        volume.volume.copy(id = "next", name = "第二卷 · 新的城市", index = 1)
                    )
                ),
                currentLine = 0,
                onCacheBookText = {},
                bookmarks = listOf(
                    LocalReadingRecord(
                        "preview",
                        "novel",
                        volume.book.path,
                        volume.volume.id,
                        volume.volume.name,
                        line = 17
                    )
                ),
                onSection = { _, _ -> },
                loadChapters = { Result.success(volume.directoryChapters()) },
                onReload = {},
                onBookmark = {},
                onDeleteBookmark = {},
                onDismiss = {}
            )
        }
    }
}
