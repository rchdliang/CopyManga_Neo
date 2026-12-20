package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.rchdliang.copymanga_neo.domain.model.NovelBook
import com.rchdliang.copymanga_neo.domain.model.displayBookTitle
import com.rchdliang.copymanga_neo.multiplatform.ui.search.SearchBookRow

fun novelTransitionPath(path: String): String = "novel:$path"

/** 来源区分卡片实例，类型前缀避免相同 pathword 与漫画封面碰撞。 */
@Composable
fun NovelTransitionCard(
    book: NovelBook,
    source: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = true,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    selectionMode: Boolean = false,
    statusText: String? = null,
    statusColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    statusContainerColor: Color = Color.Unspecified,
    showExpandedCoverLabels: Boolean = true,
    compactOverlay: Boolean = false
) {
    if (compact) ComicCard(
        name = displayBookTitle(book.path, book.name),
        cover = book.cover,
        subtitle = book.authors.joinToString(" / ") { it.name }.ifBlank { "作者信息暂缺" },
        statusText = statusText,
        statusColor = statusColor,
        statusContainerColor = statusContainerColor,
        sharedTransitionKey = if (selectionMode) null else "novel:$source:${book.path}",
        comicPathWord = novelTransitionPath(book.path),
        enableExpansion = !selectionMode && onLongClick == null,
        showExpandedCoverLabels = showExpandedCoverLabels,
        novelPreview = book,
        onClick = onClick,
        isSelected = isSelected,
        onLongClick = onLongClick,
        modifier = modifier,
        compactOverlay = compactOverlay
    )
    else SearchBookRow(
        name = displayBookTitle(book.path, book.name), cover = book.cover,
        authors = book.authors.joinToString(" / ") { it.name }.ifBlank { "作者信息暂缺" },
        transitionKey = "novel:$source:${book.path}", pathWord = novelTransitionPath(book.path),
        onClick = onClick
    )
}
