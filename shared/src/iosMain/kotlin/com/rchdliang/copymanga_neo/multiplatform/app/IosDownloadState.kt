package com.rchdliang.copymanga_neo.multiplatform.app

import com.rchdliang.copymanga_neo.domain.model.BookDownloadTask
import com.rchdliang.copymanga_neo.domain.model.ChapterDownloadStatus
import com.rchdliang.copymanga_neo.domain.model.DownloadKind
import com.rchdliang.copymanga_neo.domain.model.DownloadProgressInfo
import com.rchdliang.copymanga_neo.domain.model.DownloadTaskStatus.*
import com.rchdliang.copymanga_neo.domain.model.LocalReadingSession

/** Only a previously running task with the same persistent UUID may resume after a cold launch. */
internal fun DownloadProgressInfo.canRecover(ids: Set<String>, session: LocalReadingSession?): Boolean =
    taskId.isNotBlank() && taskId in ids && status == PAUSED &&
        (kind == DownloadKind.COMIC || (session?.owner != null && owner == session.owner && mode == session.mode))

internal class IosDownloadState(
    snapshot: Collection<DownloadProgressInfo>,
    activeId: String?,
    wifiOnly: Boolean,
    tasks: List<BookDownloadTask> = emptyList()
) {
    // If the last chapter succeeded after an earlier failure the progress text can still describe
    // the last chapter. Only classify a partial failure once the worker has left this book.
    private val progress = snapshot.map { info ->
        val finished = if (info.taskId != activeId && (info.status == DOWNLOADING || info.status == REQUESTING_PAGE)) {
            tasks.firstOrNull { it.taskId == info.taskId }
        } else null
        if (finished != null && finished.errorCount > 0 && finished.items.all {
                it.status == ChapterDownloadStatus.DOWNLOADED || it.status == ChapterDownloadStatus.ERROR
            }) info.copy(status = ERROR, statusText = "${finished.errorCount} 项下载失败")
        else info
    }
    // An individual chapter can fail while the worker is still downloading the rest of the book.
    val pending = progress.filter {
        when (it.status) {
            WAITING, REQUESTING_PAGE, DOWNLOADING, WAITING_FOR_WIFI -> !wifiOnly
            ERROR -> it.taskId == activeId
            else -> false
        }
    }
    val current = pending.firstOrNull { it.taskId == activeId } ?: pending.firstOrNull()
    val results = progress.filter {
        it.status == COMPLETED || it.status == PAUSED_BY_RISK || (it.status == ERROR && it.taskId != activeId)
    }.associateBy { it.taskId }
    val percent = ((current?.overallProgress ?: 0f) * 100).toInt().coerceIn(0, 99)
    val detail: String
        get() {
            val job = current ?: return ""
            if (job.status == WAITING_FOR_WIFI) return "等待网络连接"
            val unit = if (job.kind == DownloadKind.NOVEL) "卷" else "章"
            val speed = job.speedBytesPerSecond.takeIf { it > 0 }?.let { " · ${it / 1024} KiB/s" }.orEmpty()
            val count = if (pending.size > 1) " · 另有 ${pending.size - 1} 部" else ""
            return "$percent% · ${job.completedChapters}/${job.totalChapters} $unit$speed$count"
        }
}
