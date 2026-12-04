package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** 云端浏览记录、本地历史及书签共用同一横向封面行。 */
@Composable
fun ReadingHistoryRow(
    title: String,
    cover: String?,
    authors: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    comicPathWord: String? = null,
    allowPendingContent: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    trailingContent: @Composable () -> Unit = {},
    supportingContent: @Composable ColumnScope.() -> Unit
) {
    if (!allowPendingContent && comicVisibility(comicPathWord) == com.rchdliang.copymanga_neo.domain.model.ComicCoverVisibility.PENDING) {
        ComicPending(comicPathWord, modifier
            .fillMaxWidth()
            .height(132.dp))
        return
    }
    Surface(
        onClick = onClick, enabled = enabled, shape = MaterialTheme.shapes.large,
        color = containerColor, modifier = modifier.fillMaxWidth()
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(80.dp).fillMaxHeight()) {
                Spacer(Modifier.height(108.dp))
                ReadingHistoryCover(title, cover, comicPathWord, Modifier.matchParentSize())
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Text(
                    metadataText(title),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        authors.ifBlank { "作者信息暂缺" },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    supportingContent()
                }
            }
            trailingContent()
        }
    }
}

@Composable
private fun ReadingHistoryCover(title: String, cover: String?, comicPathWord: String?, modifier: Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Box(
            Modifier.fillMaxSize(),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            if (cover.isNullOrBlank()) {
                Text(
                    "暂无封面", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else ComicCoverImage(
                path = comicPathWord,
                model = cover, contentDescription = title,
                contentScale = ContentScale.Crop,
                error = rememberVectorPainter(Icons.Outlined.BrokenImage),
                modifier = Modifier
                    .fillMaxSize()
                    .clip(MaterialTheme.shapes.small)
            )
        }
    }
}
