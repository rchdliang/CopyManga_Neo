package com.rchdliang.copymanga_neo.multiplatform.ui.downloads


import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.DownloadProgressInfo
import com.rchdliang.copymanga_neo.domain.model.DownloadTaskStatus
import com.rchdliang.copymanga_neo.multiplatform.ui.preview.PreviewAwareAsyncImage
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme
import com.rchdliang.copymanga_neo.multiplatform.ui.profile.fixedDecimal

@Composable
fun DownloadingCard(
    name: String,
    cover: String?,
    progressInfo: DownloadProgressInfo,
    isPaused: Boolean,
    onPauseResume: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    unitLabel: String = "章"
) {
    val comicPath = if (progressInfo.kind == com.rchdliang.copymanga_neo.domain.model.DownloadKind.NOVEL)
        com.rchdliang.copymanga_neo.multiplatform.ui.components.novelTransitionPath(progressInfo.comicPathWord)
    else progressInfo.comicPathWord
    // 标签未就绪时只遮住封面，离线也必须能够暂停、取消和重试下载。
    val animatedOverallProgress by animateFloatAsState(
        targetValue = progressInfo.overallProgress.coerceIn(0f, 1f),
        animationSpec = ProgressIndicatorDefaults.ProgressAnimationSpec
    )

    val statusColor = when (progressInfo.status) {
        DownloadTaskStatus.ERROR -> MaterialTheme.colorScheme.error
        DownloadTaskStatus.PAUSED_BY_RISK -> MaterialTheme.colorScheme.error
        DownloadTaskStatus.PAUSED -> MaterialTheme.colorScheme.outline
        DownloadTaskStatus.COMPLETED -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.primary
    }

    val stateText = when (progressInfo.status) {
        DownloadTaskStatus.IDLE -> "尚未开始"
        DownloadTaskStatus.WAITING -> "等待下载"
        DownloadTaskStatus.WAITING_FOR_WIFI -> "等待 Wi-Fi"
        DownloadTaskStatus.REQUESTING_PAGE -> "准备下载"
        DownloadTaskStatus.DOWNLOADING -> "下载中"
        DownloadTaskStatus.PAUSED -> "已暂停"
        DownloadTaskStatus.PAUSED_BY_RISK -> "风控暂停"
        DownloadTaskStatus.COMPLETED -> "已完成"
        DownloadTaskStatus.ERROR -> "下载失败"
    }

    val currentUnit = if (progressInfo.currentChapterIndex > 0 && progressInfo.totalChapters > 0 &&
        progressInfo.status != DownloadTaskStatus.COMPLETED
    ) "第 ${progressInfo.currentChapterIndex}/${progressInfo.totalChapters} $unitLabel" else null

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicCoverImage(
                    path = comicPath, model = cover,
                    contentDescription = name,
                    modifier = Modifier
                        .width(80.dp)
                        .height(112.dp)
                        .clip(MaterialTheme.shapes.large),
                    contentScale = ContentScale.Crop
                )

                Spacer(Modifier.width(16.dp))

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = metadataText(name),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        DownloadStatusChip(text = stateText, status = progressInfo.status)
                    }

                    if (currentUnit != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(currentUnit, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(4.dp))

                    Text(
                        text = progressInfo.errorMessage?.takeIf { it.isNotBlank() }
                            ?: progressInfo.statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (progressInfo.errorMessage.isNullOrBlank()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            statusColor
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (progressInfo.status != DownloadTaskStatus.COMPLETED) {
                Spacer(Modifier.height(12.dp))

                if (
                    progressInfo.status == DownloadTaskStatus.PAUSED ||
                    progressInfo.status == DownloadTaskStatus.PAUSED_BY_RISK ||
                    progressInfo.status == DownloadTaskStatus.ERROR
                ) {
                    LinearProgressIndicator(
                        progress = { progressInfo.overallProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(MaterialTheme.shapes.small),
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        color = statusColor
                    )
                } else {
                    LinearWavyProgressIndicator(
                        progress = { animatedOverallProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(MaterialTheme.shapes.small),
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        color = statusColor
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (progressInfo.status != DownloadTaskStatus.COMPLETED) {
                    Text(
                        text = "${(progressInfo.overallProgress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (progressInfo.status == DownloadTaskStatus.DOWNLOADING) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = formatDownloadSpeed(progressInfo.speedBytesPerSecond),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.weight(1f))

                when (progressInfo.status) {
                    DownloadTaskStatus.ERROR -> {
                        if (onRetry != null) {
                            IconButton(onClick = onRetry) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "重试",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }

                    DownloadTaskStatus.COMPLETED -> Unit
                    DownloadTaskStatus.PAUSED,
                    DownloadTaskStatus.PAUSED_BY_RISK -> {
                        IconButton(onClick = onPauseResume) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "继续",
                                tint = if (progressInfo.status == DownloadTaskStatus.PAUSED_BY_RISK) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                    }

                    else -> {
                        IconButton(onClick = onPauseResume) {
                            Icon(
                                imageVector = if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                contentDescription = if (isPaused) "继续" else "暂停",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                IconButton(onClick = onCancel) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "取消下载",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadStatusChip(
    text: String,
    status: DownloadTaskStatus,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val (containerColor, contentColor) = when (status) {
        DownloadTaskStatus.REQUESTING_PAGE, DownloadTaskStatus.DOWNLOADING ->
            colors.primaryContainer to colors.onPrimaryContainer
        DownloadTaskStatus.IDLE, DownloadTaskStatus.WAITING, DownloadTaskStatus.WAITING_FOR_WIFI, DownloadTaskStatus.PAUSED ->
            colors.surfaceContainerHighest to colors.onSurfaceVariant
        DownloadTaskStatus.ERROR, DownloadTaskStatus.PAUSED_BY_RISK ->
            colors.errorContainer to colors.onErrorContainer
        DownloadTaskStatus.COMPLETED -> colors.primary.copy(alpha = 0.12f) to colors.primary
    }
    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = contentColor,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

private fun formatDownloadSpeed(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0L) return "0 KB/s"

    val kb = bytesPerSecond / 1024.0
    val mb = kb / 1024.0

    return if (mb >= 1.0) {
        "${fixedDecimal(mb, 2)} MB/s"
    } else {
        "${fixedDecimal(kb, 0)} KB/s"
    }
}

@Preview(showBackground = true, name = "下载中", widthDp = 1000)
@Composable
private fun DownloadingCardPreview() {
    CopyManga_NeoTheme {
        val previewInfo = DownloadProgressInfo(
            comicPathWord = "test",
            name = "小手指君别碰我",
            cover = null,
            completedChapters = 2,
            totalChapters = 12,
            overallProgress = 0.38f,
            currentChapterIndex = 3,
            currentChapterName = "第3话",
            currentChapterProgress = 0.5f,
            status = DownloadTaskStatus.DOWNLOADING,
            statusText = "正在下载图片 14/32",
            downloadedImages = 14,
            totalImages = 32,
            speedBytesPerSecond = 603 * 1024
        )
        DownloadingCard(
            name = previewInfo.name,
            cover = previewInfo.cover,
            progressInfo = previewInfo,
            isPaused = false,
            onPauseResume = {},
            onCancel = {}
        )
    }
}

@Preview(showBackground = true, name = "风控暂停", widthDp = 1000)
@Composable
private fun DownloadingCardPausedByRiskPreview() {
    CopyManga_NeoTheme {
        val previewInfo = DownloadProgressInfo(
            comicPathWord = "test",
            name = "小手指君别碰我",
            cover = null,
            completedChapters = 1,
            totalChapters = 12,
            overallProgress = 0.45f,
            currentChapterIndex = 2,
            currentChapterName = "第2话",
            currentChapterProgress = 0.6f,
            status = DownloadTaskStatus.PAUSED_BY_RISK,
            statusText = "触发风控，已暂停下载",
            errorMessage = "服务器返回 429\n请稍后重试或检查登录状态",
            downloadedImages = 12,
            totalImages = 30,
            speedBytesPerSecond = 0L
        )
        DownloadingCard(
            name = previewInfo.name,
            cover = previewInfo.cover,
            progressInfo = previewInfo,
            isPaused = true,
            onPauseResume = {},
            onCancel = {}
        )
    }
}

@Preview(showBackground = true, name = "出错", widthDp = 1000)
@Composable
private fun DownloadingCardErrorPreview() {
    CopyManga_NeoTheme {
        val previewInfo = DownloadProgressInfo(
            comicPathWord = "test",
            name = "测试漫画",
            cover = null,
            completedChapters = 0,
            totalChapters = 5,
            overallProgress = 0f,
            currentChapterIndex = 1,
            currentChapterName = "第1话",
            currentChapterProgress = 0f,
            status = DownloadTaskStatus.ERROR,
            statusText = "章节下载失败",
            errorMessage = "网络连接失败：timeout",
            downloadedImages = 0,
            totalImages = 0,
            speedBytesPerSecond = 0L
        )
        DownloadingCard(
            name = previewInfo.name,
            cover = previewInfo.cover,
            progressInfo = previewInfo,
            isPaused = false,
            onPauseResume = {},
            onCancel = {},
            onRetry = {}
        )
    }
}

@Preview(showBackground = true, name = "已完成", widthDp = 1000)
@Composable
private fun DownloadingCardCompletedPreview() {
    CopyManga_NeoTheme {
        val previewInfo = DownloadProgressInfo(
            comicPathWord = "test",
            name = "已完成的漫画",
            cover = null,
            completedChapters = 12,
            totalChapters = 12,
            overallProgress = 1f,
            currentChapterIndex = 12,
            currentChapterName = null,
            currentChapterProgress = 1f,
            status = DownloadTaskStatus.COMPLETED,
            statusText = "下载完成",
            downloadedImages = 0,
            totalImages = 0,
            speedBytesPerSecond = 0L
        )
        DownloadingCard(
            name = previewInfo.name,
            cover = previewInfo.cover,
            progressInfo = previewInfo,
            isPaused = false,
            onPauseResume = {},
            onCancel = {}
        )
    }
}

@Preview(showBackground = true, name = "请求网页", widthDp = 1000)
@Composable
private fun DownloadingCardRequestingPagePreview() {
    CopyManga_NeoTheme {
        val previewInfo = DownloadProgressInfo(
            comicPathWord = "test",
            name = "正在请求的漫画",
            cover = null,
            completedChapters = 1,
            totalChapters = 12,
            overallProgress = 0.1f,
            currentChapterIndex = 2,
            currentChapterName = "第2话",
            currentChapterProgress = 0f,
            status = DownloadTaskStatus.REQUESTING_PAGE,
            statusText = "正在请求网页",
            downloadedImages = 0,
            totalImages = 0,
            speedBytesPerSecond = 0L
        )
        DownloadingCard(
            name = previewInfo.name,
            cover = previewInfo.cover,
            progressInfo = previewInfo,
            isPaused = false,
            onPauseResume = {},
            onCancel = {}
        )
    }
}

@Preview(showBackground = true, name = "下载卡片全部状态", widthDp = 420, heightDp = 2120)
@Composable
private fun DownloadingCardAllStatesPreview() {
    CopyManga_NeoTheme {
        val samples = listOf(
            DownloadProgressInfo(
                comicPathWord = "demo-1",
                name = "药屋少女的呢喃",
                cover = null,
                completedChapters = 15,
                totalChapters = 30,
                overallProgress = 0.53f,
                currentChapterIndex = 16,
                currentChapterName = "第16话",
                currentChapterProgress = 0.45f,
                status = DownloadTaskStatus.DOWNLOADING,
                statusText = "正在下载图片 14/32",
                downloadedImages = 14,
                totalImages = 32,
                speedBytesPerSecond = 1480 * 1024
            ) to false,
            DownloadProgressInfo(
                comicPathWord = "demo-2",
                name = "药屋少女的呢喃（限流自动重试示例）",
                cover = null,
                completedChapters = 15,
                totalChapters = 30,
                overallProgress = 0.50f,
                currentChapterIndex = 16,
                currentChapterName = "第16话",
                currentChapterProgress = 0f,
                status = DownloadTaskStatus.REQUESTING_PAGE,
                statusText = "触发限流，22 秒后自动重试",
                downloadedImages = 0,
                totalImages = 0,
                speedBytesPerSecond = 0L
            ) to false,
            DownloadProgressInfo(
                comicPathWord = "demo-3",
                name = "葬送的芙莉莲",
                cover = null,
                completedChapters = 1,
                totalChapters = 12,
                overallProgress = 0.10f,
                currentChapterIndex = 2,
                currentChapterName = "第2话",
                currentChapterProgress = 0f,
                status = DownloadTaskStatus.REQUESTING_PAGE,
                statusText = "正在请求网页",
                downloadedImages = 0,
                totalImages = 0,
                speedBytesPerSecond = 0L
            ) to false,
            DownloadProgressInfo(
                comicPathWord = "demo-4",
                name = "迷宫饭",
                cover = null,
                completedChapters = 0,
                totalChapters = 20,
                overallProgress = 0f,
                currentChapterIndex = 0,
                currentChapterName = null,
                currentChapterProgress = 0f,
                status = DownloadTaskStatus.WAITING,
                statusText = "排队等待中",
                downloadedImages = 0,
                totalImages = 0,
                speedBytesPerSecond = 0L
            ) to false,
            DownloadProgressInfo(
                comicPathWord = "demo-5",
                name = "坂本日常",
                cover = null,
                completedChapters = 4,
                totalChapters = 18,
                overallProgress = 0.22f,
                currentChapterIndex = 5,
                currentChapterName = "第5话",
                currentChapterProgress = 0f,
                status = DownloadTaskStatus.WAITING_FOR_WIFI,
                statusText = "当前为移动网络，等待连接 Wi-Fi",
                downloadedImages = 0,
                totalImages = 0,
                speedBytesPerSecond = 0L
            ) to false,
            DownloadProgressInfo(
                comicPathWord = "demo-6",
                name = "胆大党",
                cover = null,
                completedChapters = 6,
                totalChapters = 15,
                overallProgress = 0.40f,
                currentChapterIndex = 7,
                currentChapterName = "第7话",
                currentChapterProgress = 0f,
                status = DownloadTaskStatus.PAUSED,
                statusText = "已暂停",
                downloadedImages = 0,
                totalImages = 0,
                speedBytesPerSecond = 0L
            ) to true,
            DownloadProgressInfo(
                comicPathWord = "demo-7",
                name = "小手指君别碰我",
                cover = null,
                completedChapters = 1,
                totalChapters = 12,
                overallProgress = 0.45f,
                currentChapterIndex = 2,
                currentChapterName = "第2话",
                currentChapterProgress = 0.6f,
                status = DownloadTaskStatus.PAUSED_BY_RISK,
                statusText = "触发风控，已暂停下载",
                errorMessage = "服务器返回 429，请稍后重试或检查登录状态",
                downloadedImages = 12,
                totalImages = 30,
                speedBytesPerSecond = 0L
            ) to true,
            DownloadProgressInfo(
                comicPathWord = "demo-8",
                name = "测试漫画",
                cover = null,
                completedChapters = 2,
                totalChapters = 8,
                overallProgress = 0.25f,
                currentChapterIndex = 3,
                currentChapterName = "第3话",
                currentChapterProgress = 0f,
                status = DownloadTaskStatus.ERROR,
                statusText = "章节下载失败",
                errorMessage = "图片传输失败：连接超时，请稍后重试",
                downloadedImages = 0,
                totalImages = 0,
                speedBytesPerSecond = 0L
            ) to false,
            DownloadProgressInfo(
                comicPathWord = "demo-9",
                name = "已完成的漫画",
                cover = null,
                completedChapters = 12,
                totalChapters = 12,
                overallProgress = 1f,
                currentChapterIndex = 12,
                currentChapterName = null,
                currentChapterProgress = 1f,
                status = DownloadTaskStatus.COMPLETED,
                statusText = "下载完成",
                downloadedImages = 0,
                totalImages = 0,
                speedBytesPerSecond = 0L
            ) to false
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            samples.forEach { (info, paused) ->
                DownloadingCard(
                    name = info.name,
                    cover = info.cover,
                    progressInfo = info,
                    isPaused = paused,
                    onPauseResume = {},
                    onCancel = {},
                    onRetry = if (info.status == DownloadTaskStatus.ERROR) ({}) else null
                )
            }
        }
    }
}
