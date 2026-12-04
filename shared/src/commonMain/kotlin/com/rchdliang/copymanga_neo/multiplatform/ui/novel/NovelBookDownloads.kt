package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import com.rchdliang.copymanga_neo.domain.model.NovelCachedVolume
import com.rchdliang.copymanga_neo.domain.model.NovelDownloadTask
import com.rchdliang.copymanga_neo.domain.repository.DownloadRepository
import com.rchdliang.copymanga_neo.domain.repository.NovelRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal data class NovelBookDownloads(
    val cached: List<NovelCachedVolume>,
    val task: NovelDownloadTask?
)

internal fun novelBookDownloads(
    path: String, novels: NovelRepository, downloads: DownloadRepository
): Flow<NovelBookDownloads> = combine(
    novels.cachedVolumes.map { volumes -> volumes.filter { it.book.path == path } }.distinctUntilChanged(),
    downloads.getTasks().map { tasks -> tasks.filterIsInstance<NovelDownloadTask>().firstOrNull { it.pathWord == path } }.distinctUntilChanged(),
    ::NovelBookDownloads
)
