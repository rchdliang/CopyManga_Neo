package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import com.rchdliang.copymanga_neo.domain.model.NovelReadingVolume
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ConfirmRemovalDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListGap
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyColumn
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText
import kotlin.math.roundToInt

@Composable
internal fun NovelSheetHeader(title: String, onClose: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            title, Modifier
                .weight(1f)
                .padding(vertical = 12.dp),
            style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface
        )
        IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "关闭") }
    }
}


@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ColumnScope.NovelReaderBookmarks(
    bookmarks: List<LocalReadingRecord>,
    volume: NovelReadingVolume,
    onOpen: (LocalReadingRecord) -> Unit,
    onDelete: (LocalReadingRecord) -> Unit
) {
    MouseDragLazyColumn(
        Modifier.weight(1f).fillMaxWidth(),
        contentPadding = if (bookmarks.isEmpty()) PaddingValues(0.dp)
            else PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(GroupedListGap)
    ) {
        if (bookmarks.isEmpty()) item {
            EmptyContent(
                icon = Icons.Outlined.BookmarkBorder,
                title = "还没有书签",
                description = "阅读时点“添加书签”保存位置。"
            )
        }
        itemsIndexed(bookmarks, key = { _, record ->
            "${record.chapter}:${record.section}:${record.line}:${record.character}:${record.fraction}"
        }) { index, bookmark ->
            val first = bookmarks.getOrNull(index - 1)?.chapter != bookmark.chapter
            val last = bookmarks.getOrNull(index + 1)?.chapter != bookmark.chapter
            Column {
                if (first) Text(
                    metadataText(bookmark.name),
                    Modifier.padding(start = 12.dp, top = if (index == 0) 6.dp else 12.dp, bottom = 6.dp)
                        .semantics { heading() },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val shapes = when {
                    first && last -> ListItemDefaults.shapes(shape = MaterialTheme.shapes.large)
                    first -> ListItemDefaults.segmentedShapes(0, 2)
                    last -> ListItemDefaults.segmentedShapes(1, 2)
                    else -> ListItemDefaults.shapes()
                }
                val currentVolume = bookmark.chapter == volume.volume.id
                val illustration = if (currentVolume) volume.sections.firstOrNull {
                    it.type == 2 && it.key == bookmark.section
                } else null
                val lineLabel = "第 ${bookmark.line.toLong() + 1} 行"
                val displayed = LocalNovelDisplay.current?.displayed ?: volume.document
                val detail = when {
                    illustration != null -> lineLabel
                    currentVolume -> displayed.lines.getOrNull(bookmark.line)?.let { line ->
                        line.substring(0, displayed.clampCharacter(bookmark.line, 80)).takeIf { it.isNotBlank() }
                    }
                    else -> null
                }
                var confirmDelete by remember(bookmark) { mutableStateOf(false) }
                if (confirmDelete) ConfirmRemovalDialog("删除书签？", "将移除这个阅读位置，阅读历史保留。",
                    onConfirm = { confirmDelete = false; onDelete(bookmark) }, onDismiss = { confirmDelete = false })

                SegmentedListItem(
                    onClick = { onOpen(bookmark) },
                    shapes = shapes,
                    colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { Icon(if (illustration == null) Icons.Outlined.BookmarkBorder else Icons.Outlined.Image, null) },
                    supportingContent = detail?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
                    trailingContent = {
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.DeleteOutline, "删除这条书签") }
                    }
                ) {
                    Text(metadataText(illustration?.name ?: lineLabel), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(
    name = "小说书签",
    showBackground = true,
    widthDp = 412,
    heightDp = 800
)
@Composable
private fun NovelReaderBookmarksPreview() {
    val volume = previewNovelVolume()
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.fillMaxSize()) {
                NovelSheetHeader("本书书签") {}
                NovelReaderBookmarks(
                    listOf(
                        LocalReadingRecord(
                            "preview",
                            "novel",
                            volume.book.path,
                            volume.volume.id,
                            volume.volume.name,
                            line = 2
                        ),
                        LocalReadingRecord(
                            "preview",
                            "novel",
                            volume.book.path,
                            volume.volume.id,
                            volume.volume.name,
                            section = "image-2",
                            line = 4
                        )
                    ), volume, {}, {})
            }
        }
    }
}

/** Fixed two-decimal reader setting, independent of JVM platformLocale/String.format. */
internal fun novelLineHeightLabel(value: Float): String {
    val hundredths = (value * 100).roundToInt()
    return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')} 倍"
}
