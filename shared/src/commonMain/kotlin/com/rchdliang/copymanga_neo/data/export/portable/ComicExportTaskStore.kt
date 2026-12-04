package com.rchdliang.copymanga_neo.data.export.portable

import com.rchdliang.copymanga_neo.data.local.portable.DocumentStorage
import com.rchdliang.copymanga_neo.data.local.portable.DocumentStore
import com.rchdliang.copymanga_neo.domain.model.ComicExportState

/** Save the immutable page plan once at start and keep writes during export small. */
internal class ComicExportTaskStore(storage: DocumentStorage) {
    private val task = DocumentStore(
        storage, "comic-export-task.json", ComicExportState.serializer(), ComicExportState()
    )
    private val progress = DocumentStore(
        storage, "comic-export-progress.json", ComicExportState.serializer(), ComicExportState()
    )

    suspend fun restore(): ComicExportState {
        task.load().getOrThrow()
        val saved = task.state.value
        if (!saved.running || saved.taskId == null) return saved

        progress.load().getOrThrow()
        val latest = progress.state.value
        // Previous versions saved every change in the task itself. A stale progress record
        // from another task must never replace it or supply a file for recovery to delete.
        return if (latest.taskId == saved.taskId) latest.copy(plan = saved.plan) else saved
    }

    suspend fun prepareNewTask() {
        progress.ensureLoaded().getOrThrow()
    }

    suspend fun save(state: ComicExportState) {
        task.update { state }.getOrThrow()
    }

    suspend fun saveProgress(state: ComicExportState) {
        progress.update { state.copy(plan = null) }.getOrThrow()
    }
}
