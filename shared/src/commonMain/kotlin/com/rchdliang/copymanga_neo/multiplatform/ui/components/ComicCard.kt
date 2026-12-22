package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.graphicsLayer
import com.rchdliang.copymanga_neo.domain.model.ComicCoverVisibility
import com.rchdliang.copymanga_neo.domain.model.DownloadKind
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.LocalPlatformContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.request.crossfade
import coil3.request.ImageRequest
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText
import com.rchdliang.copymanga_neo.multiplatform.ui.preview.PreviewAwareAsyncImage
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme

private class CardPosition {
    var coordinates: LayoutCoordinates? = null
    var expandedBounds: Rect? = null

    fun bounds(): Rect? = coordinates?.takeIf { it.isAttached }?.let {
        Rect(it.positionInRoot(), androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat()))
    }
}

/**
 * 通用漫画卡片组件，支持标题、副标题、可选状态文本、长按多选
 *
 * @param name 标题
 * @param cover 封面 URL
 * @param subtitle 副标题（如作者、章节数）
 * @param statusText 可选的状态文本（如阅读进度/最新章节），为 null 时不显示
 * @param statusColor 状态文本颜色，默认使用主题 onSurfaceVariant
 * @param rank 排行榜名次，显示在封面右上角
 * @param isSelected 是否显示选中遮罩和居中勾选标记
 * @param sharedTransitionKey 当前卡片实例的唯一共享转场 key
 * @param comicPathWord 漫画路由 pathWord，用于详情页匹配导航快照
 * @param onClick 点击回调
 * @param onLongClick 长按回调，为 null 时不处理长按
 */
@Composable
fun ComicCard(
    name: String,
    cover: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    statusText: String? = null,
    statusColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    statusContainerColor: Color = Color.Unspecified,
    isSelected: Boolean = false,
    sharedTransitionKey: String? = null,
    comicPathWord: String? = sharedTransitionKey,
    onLongClick: (() -> Unit)? = null,
    enableExpansion: Boolean = false,
    floating: Boolean = false,
    allowPendingContent: Boolean = false,
    novelPreview: com.rchdliang.copymanga_neo.domain.model.NovelBook? = null,
    rank: Int? = null,
    coverKind: DownloadKind? = null,
    showExpandedCoverLabels: Boolean = true,
    compactOverlay: Boolean = false
) {
    val cardShape = if (compactOverlay) MaterialTheme.shapes.medium else MaterialTheme.shapes.large
    val visibility = comicVisibility(comicPathWord, novel = novelPreview)
    val presentation = LocalComicPresentation.current
    val instance = remember { Any().toString() }
    val position = remember { CardPosition() }
    val expanded = !floating && presentation?.expandedId == instance
    val positionModifier = when {
        expanded -> Modifier.onGloballyPositioned {
            position.coordinates = it
            if (position.bounds() != position.expandedBounds) presentation.onSourceMovedOrRemoved(instance)
        }
        enableExpansion && onLongClick == null -> Modifier.onPlaced { position.coordinates = it }
        else -> Modifier
    }
    val latestPresentation by androidx.compose.runtime.rememberUpdatedState(presentation)
    androidx.compose.runtime.DisposableEffect(instance) {
        onDispose {
            if (!floating) latestPresentation?.onSourceMovedOrRemoved?.invoke(instance)
        }
    }
    val blocked = visibility == ComicCoverVisibility.BLURRED
    val transitionOnClick = if (sharedTransitionKey != null) {
        rememberComicSharedTransitionClick(
            transitionKey = sharedTransitionKey,
            pathWord = comicPathWord ?: sharedTransitionKey,
            cover = cover,
            name = name,
            subtitle = subtitle,
            onClick = onClick
        )
    } else {
        onClick
    }
    val containerTransitionModifier = if (sharedTransitionKey != null) {
        Modifier.comicContainerSharedBounds(sharedTransitionKey)
    } else {
        Modifier
    }
    val coverTransitionModifier = if (sharedTransitionKey != null) {
        Modifier.comicCoverSharedElement(sharedTransitionKey)
    } else {
        Modifier
    }

    Box(
        contentAlignment = Alignment.BottomStart,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(3f / 4f)
            .then(positionModifier)
            .then(if (expanded) Modifier.graphicsLayer { alpha = 0f } else Modifier)
            .clip(cardShape)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = allowPendingContent || visibility != ComicCoverVisibility.PENDING,
                onClick = transitionOnClick,
                onLongClick = if (enableExpansion && onLongClick == null && presentation != null && comicPathWord != null) {
                    expand@{
                        val bounds = position.bounds() ?: return@expand
                        position.expandedBounds = bounds
                        presentation.expand(
                            ComicExpansion(
                                instance, comicPathWord, name, cover,
                                subtitle, statusText, bounds, transitionOnClick, novelPreview, rank, coverKind,
                                showCoverLabels = showExpandedCoverLabels,
                                compactOverlay = compactOverlay,
                                statusColor = statusColor,
                                statusContainerColor = statusContainerColor
                            )
                        )
                    }
                } else onLongClick
            )
    ) {
        if (visibility == ComicCoverVisibility.PENDING && !allowPendingContent) {
            ComicPending(comicPathWord, Modifier.fillMaxSize())
        } else {
            Surface(
                shape = cardShape,
                tonalElevation = 1.dp,
                modifier = containerTransitionModifier
                    .matchParentSize()
                    .clip(cardShape)
            ) {}

            val platform = LocalPlatformContext.current
            ComicCoverImage(
                path = comicPathWord,
                model = remember(platform, cover, sharedTransitionKey == null) {
                    ImageRequest.Builder(platform)
                        .crossfade(sharedTransitionKey == null)
                        .data(cover)
                        .build()
                },
                contentDescription = metadataText(name),
                contentScale = ContentScale.Crop,
                modifier = coverTransitionModifier
                    .fillMaxSize()
                    .clip(cardShape),
                shape = cardShape,
                visibility = visibility
            )

            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    if (compactOverlay) Modifier.padding(horizontal = 5.dp, vertical = 4.dp)
                    else Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = metadataText(name),
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = if (compactOverlay) MaterialTheme.typography.titleSmall
                        else MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    subtitle?.takeUnless { blocked }?.let { sub ->
                        Spacer(Modifier.height(if (compactOverlay) 2.dp else 3.dp))
                        Text(
                            text = sub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = if (compactOverlay) MaterialTheme.typography.labelSmall
                            else MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    statusText?.takeUnless { blocked }?.let { status ->
                        Spacer(Modifier.height(if (compactOverlay) 2.dp else 3.dp))
                        if (statusContainerColor != Color.Unspecified) {
                            Surface(
                                color = statusContainerColor,
                                shape = MaterialTheme.shapes.extraSmall
                            ) {
                                Text(
                                    text = metadataText(status),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = statusColor,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        } else {
                            Text(
                                text = metadataText(status),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor
                            )
                        }
                    }
                }
            }
        }

        val badgePadding = if (compactOverlay) 4.dp else 6.dp

        if (rank != null && visibility == ComicCoverVisibility.VISIBLE) {
            Text(
                text = "# $rank",
                modifier = Modifier.align(Alignment.TopEnd).padding(badgePadding)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1
            )
        }

        if (coverKind != null && rank == null) {
            val colors = MaterialTheme.colorScheme
            val isNovel = coverKind == DownloadKind.NOVEL
            MetadataPill(
                if (isNovel) "小说" else "漫画", Modifier.align(Alignment.TopEnd).padding(badgePadding),
                compact = true, shape = MaterialTheme.shapes.extraSmall,
                containerColor = if (isNovel) colors.tertiary else colors.primary,
                contentColor = if (isNovel) colors.onTertiary else colors.onPrimary
            )
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircleOutline,
                    contentDescription = "已选择",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f), CircleShape)
                        .padding(8.dp)
                )
            }
        }
    }
}

@Preview(showBackground = true, name = "组件 - 漫画卡片（手机紧凑）", widthDp = 120)
@Composable
private fun CompactComicCardPreview() {
    CopyManga_NeoTheme {
        ComicCard(
            name = "拔出圣剑的勇者变成了女孩子",
            cover = null,
            subtitle = "福岡太郎",
            onClick = {},
            compactOverlay = true,
            modifier = Modifier.padding(4.dp)
        )
    }
}

@Preview(showBackground = true, name = "组件 - 漫画卡片", widthDp = 180)
@Composable
private fun ComicCardPreview() {
    CopyManga_NeoTheme {
        ComicCard(
            name = "星海漫游指南",
            cover = null,
            subtitle = "示例作者",
            statusText = "更新：第 42 话",
            onClick = {},
            modifier = Modifier.padding(8.dp)
        )
    }
}

@Preview(showBackground = true, name = "组件 - 漫画卡片已选中", widthDp = 180)
@Composable
private fun SelectedComicCardPreview() {
    CopyManga_NeoTheme {
        ComicCard(
            name = "雨夜侦探社",
            cover = null,
            subtitle = "已下载 18/24 章",
            isSelected = true,
            onClick = {},
            modifier = Modifier.padding(8.dp)
        )
    }
}
