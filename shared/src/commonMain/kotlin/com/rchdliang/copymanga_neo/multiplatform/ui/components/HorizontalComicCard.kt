package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rchdliang.copymanga_neo.domain.model.Author
import com.rchdliang.copymanga_neo.domain.model.ComicCoverVisibility
import com.rchdliang.copymanga_neo.domain.model.ComicLoadingMode
import com.rchdliang.copymanga_neo.multiplatform.ui.search.SearchBookRow
import com.rchdliang.copymanga_neo.domain.model.ComicSummary
import com.rchdliang.copymanga_neo.domain.model.NovelBook
import com.rchdliang.copymanga_neo.domain.model.Theme
import com.rchdliang.copymanga_neo.domain.model.asTheme
import com.rchdliang.copymanga_neo.domain.model.blocks
import com.rchdliang.copymanga_neo.domain.model.displayBookTitle
import com.rchdliang.copymanga_neo.domain.model.withFallback
import com.rchdliang.copymanga_neo.multiplatform.ui.comments.CommentTime
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme

/** 左侧保留纯净封面与可选角标，右侧顶部展示标题与作者，其下展示标签、简介、热度与更新时间。 */
@Composable
fun HorizontalComicCard(
    comic: ComicSummary, transitionKey: String, onClick: () -> Unit, statusText: String? = null,
    rank: Int? = null
) {
    val authors = comic.author?.joinToString(" / ") { it.name }?.takeIf { it.isNotBlank() }
        ?: comic.authorAlias
    if (LocalComicPresentation.current?.loading?.mode == ComicLoadingMode.OFF) {
        SearchBookRow(comic.name, comic.cover, authors.orEmpty(), transitionKey, comic.pathWord, onClick)
        return
    }
    val visibility = comicVisibility(comic.pathWord, detailed = true)
    val click = rememberComicSharedTransitionClick(
        transitionKey, comic.pathWord, comic.cover,
        comic.name, authors, onClick
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val coverWidth = maxWidth / 3
        val height = coverWidth * 4 / 3
        val cardShape = MaterialTheme.shapes.large
        if (visibility == ComicCoverVisibility.PENDING) {
            ComicPending(
                comic.pathWord,
                Modifier
                    .fillMaxWidth()
                    .height(height)
                    .clip(cardShape)
            )
        } else Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(cardShape)
                .clickable(onClick = click)
        ) {
            Surface(
                Modifier
                    .comicContainerSharedBounds(transitionKey)
                    .matchParentSize(),
                shape = cardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {}
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(coverWidth).fillMaxHeight()) {
                    ComicCoverImage(
                        path = comic.pathWord,
                        model = comic.cover,
                        contentDescription = metadataText(comic.name),
                        modifier = Modifier
                            .matchParentSize()
                            .comicCoverSharedElement(transitionKey),
                        shape = cardShape, visibility = visibility
                    )
                    if (rank != null && visibility == ComicCoverVisibility.VISIBLE) {
                        Text(
                            text = "# $rank",
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1
                        )
                    }
                }
                ComicCardInformation(
                    path = comic.pathWord,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    summary = comic,
                    title = comic.name,
                    subtitle = authors,
                    statusText = statusText
                )
            }
        }
    }
}

/** 轻小说详细横卡，复用漫画横卡的纯净封面与右侧信息排版，并独立从轻小说会话补全详情。 */
@Composable
internal fun HorizontalNovelCard(
    book: NovelBook,
    transitionKey: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalComicPresentation.current
    val resolved = context?.novelState?.books?.get(book.path)?.withFallback(book) ?: book
    val authors = resolved.authors.joinToString(" / ") { it.name }.ifBlank { "作者信息暂缺" }
    val displayTitle = displayBookTitle(resolved.path, resolved.name)
    val transitionPath = novelTransitionPath(book.path)
    if (context?.loading?.mode == ComicLoadingMode.OFF) {
        Box(modifier) { SearchBookRow(displayTitle, resolved.cover, authors, pathWord = transitionPath,
            transitionKey = transitionKey, onClick = onClick) }
        return
    }
    val visibility = comicVisibility(transitionPath, detailed = true, novel = resolved)
    val blocked = visibility == ComicCoverVisibility.BLURRED
    val click = rememberComicSharedTransitionClick(
        transitionKey, transitionPath, resolved.cover,
        displayTitle, authors, onClick
    )
    val error = context?.novelState?.failures?.get(book.path)
    val loading = !blocked && context != null && resolved.brief.isBlank() && error == null &&
        book.path !in context.novelState.books
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val coverWidth = maxWidth / 3
        val height = coverWidth * 4 / 3
        val cardShape = MaterialTheme.shapes.large
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(cardShape)
                .clickable(onClick = click)
        ) {
            Surface(
                Modifier
                    .comicContainerSharedBounds(transitionKey)
                    .matchParentSize(),
                shape = cardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {}
            Row(Modifier.fillMaxSize()) {
                ComicCoverImage(
                    path = transitionPath,
                    model = resolved.cover,
                    contentDescription = metadataText(displayTitle),
                    modifier = Modifier
                        .width(coverWidth)
                        .fillMaxHeight()
                        .comicCoverSharedElement(transitionKey),
                    shape = cardShape, visibility = visibility
                )
                val blockedThemes = context?.blockedThemes?.takeIf { it.isNotEmpty() }?.let { blocked ->
                    resolved.themes.filter { blocked.blocks(it.asTheme()) }.mapTo(mutableSetOf()) { it.name }
                }.orEmpty()
                BookCardInformation(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    title = displayTitle,
                    subtitle = authors,
                    themes = resolved.themes.map { it.name },
                    blockedThemes = blockedThemes,
                    brief = resolved.brief,
                    popular = resolved.popular,
                    updated = resolved.updated,
                    loading = loading,
                    error = error.takeIf { !blocked && resolved.brief.isBlank() },
                    onRetry = { context?.retryNovel?.invoke(book) }
                )
            }
        }
    }
}

/** 不重复显示字段标题，窄屏时元信息自然换行。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ComicCardInformation(
    path: String,
    modifier: Modifier = Modifier,
    summary: ComicSummary? = null,
    title: String? = summary?.name,
    subtitle: String? = null,
    statusText: String? = null,
    statusColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    statusContainerColor: Color = Color.Unspecified,
    compact: Boolean = false
) {
    val context = LocalComicPresentation.current
    val info = context?.observe(path) { it.metadata[path] }
    val error = context?.observe(path) { it.failures[path] }
    val blocked = context?.observe(path) { it.visibility(path, detailed = true) == ComicCoverVisibility.BLURRED } == true
    val rawThemes = (info?.themes ?: summary?.theme).orEmpty()
    val blockedThemes = context?.observe(path) { state ->
        if (state.blocked.isEmpty()) emptySet()
        else rawThemes.filter { state.blocked.blocks(it) }.mapTo(mutableSetOf()) { it.name }
    }.orEmpty()
    BookCardInformation(
        modifier = modifier,
        title = title,
        subtitle = subtitle,
        statusText = statusText,
        statusColor = statusColor,
        statusContainerColor = statusContainerColor,
        compact = compact,
        themes = rawThemes.map { it.name },
        blockedThemes = blockedThemes,
        brief = info?.brief,
        popular = summary?.popular ?: info?.popular,
        updated = summary?.lastUpdate ?: info?.lastUpdate,
        loading = !blocked && context != null && info == null && error == null,
        error = error.takeIf { !blocked && info == null },
        onRetry = { context?.retry?.invoke(path) }
    )
}

private val briefWhitespace = Regex("\\s+")

/** 漫画和轻小说共用预览排版，数据与请求保持各自类型和会话。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BookCardInformation(
    modifier: Modifier = Modifier,
    themes: List<String>,
    brief: String?,
    popular: Int?,
    updated: String?,
    loading: Boolean = false,
    error: String? = null,
    onRetry: () -> Unit = {},
    title: String? = null,
    subtitle: String? = null,
    statusText: String? = null,
    statusColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    statusContainerColor: Color = Color.Unspecified,
    compact: Boolean = false,
    blockedThemes: Set<String> = emptySet()
) {
    Column(
        modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (!title.isNullOrBlank() || !subtitle.isNullOrBlank() || !statusText.isNullOrBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (!title.isNullOrBlank()) {
                    Text(
                        text = metadataText(title),
                        style = if (compact) MaterialTheme.typography.titleSmall
                        else MaterialTheme.typography.titleMedium.copy(lineHeight = 21.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!subtitle.isNullOrBlank() || !statusText.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        if (!statusText.isNullOrBlank()) {
                            if (statusContainerColor != Color.Unspecified) {
                                Surface(
                                    color = statusContainerColor,
                                    shape = MaterialTheme.shapes.extraSmall
                                ) {
                                    Text(
                                        text = metadataText(statusText),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = statusColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            } else {
                                Text(
                                    text = metadataText(statusText),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
        if (themes.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                maxLines = 1
            ) {
                themes.forEach { theme ->
                    val isBlocked = theme in blockedThemes
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (isBlocked) MaterialTheme.colorScheme.errorContainer
                        else MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            metadataText(theme),
                            Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isBlocked) MaterialTheme.colorScheme.onErrorContainer
                            else MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        if (loading || error != null) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.CenterStart
            ) {
                if (error != null) TextButton(onClick = loadingAction(onRetry)) {
                    Text("重试", color = MaterialTheme.colorScheme.primary)
                } else LoadingIndicator(Modifier.size(28.dp), color = MaterialTheme.colorScheme.primary)
            }
        } else Text(
            metadataText(remember(brief) {
                brief?.replace(briefWhitespace, " ")?.trim()?.takeIf { it.isNotEmpty() } ?: "暂无简介"
            }),
            // 标题、标签和底栏先测量，简介按剩余高度显示完整行并省略溢出部分。
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            overflow = TextOverflow.Ellipsis
        )
        if (popular != null || !updated.isNullOrBlank()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                popular?.let { CardMetadata(Icons.Outlined.LocalFireDepartment, it.toCompactLocale()) }
                updated?.takeIf { it.isNotBlank() }?.let { raw ->
                    val formatted = remember(raw) { CommentTime.formatUpdate(raw) }
                    if (formatted.isNotBlank()) CardMetadata(Icons.Outlined.Schedule, formatted)
                }
            }
        }
    }
}

@Composable
private fun CardMetadata(icon: androidx.compose.ui.graphics.vector.ImageVector, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value, color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall, maxLines = 1
        )
    }
}

@Preview(name = "横向漫画卡片", showBackground = true, widthDp = 360)
@Composable
private fun HorizontalComicCardPreview() {
    CopyManga_NeoTheme {
        HorizontalComicCard(
            ComicSummary(
                "星海漫游指南", "preview", null, listOf(Author("示例作者", null)), 1286000,
                null, null, listOf(Theme("冒险", "adventure"), Theme("科幻", "scifi")), null, "2026-10-18"
            ),
            "preview",
            {},
            rank = 1
        )
    }
}
