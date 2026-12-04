package com.rchdliang.copymanga_neo.data.export.portable

import com.rchdliang.copymanga_neo.data.local.portable.DocumentStorage
import com.rchdliang.copymanga_neo.domain.model.*
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ComicExportTaskStoreTest {
    @Test
    fun checkpointRestoresOutputsAndActiveFileWithoutRewritingPagePlan() = runTest {
        val storage = MemoryDocuments()
        val tasks = ComicExportTaskStore(storage)
        val initial = task()
        tasks.save(initial)
        val savedPlan = storage.read("comic-export-task.json")
        val updated = initial.copy(
            activeUri = "incomplete.zip",
            processedBytes = 5,
            outputs = listOf(ComicExportOutput("finished", "finished.zip", "finished.zip", "application/zip"))
        )
        tasks.saveProgress(updated)

        assertEquals(savedPlan, storage.read("comic-export-task.json"))
        assertFalse(storage.read("comic-export-progress.json").orEmpty().contains("test-page.png"))
        assertEquals(updated, ComicExportTaskStore(storage).restore())
    }

    @Test
    fun staleCheckpointDoesNotReplaceLegacyOrCompletedTask() = runTest {
        val storage = MemoryDocuments()
        val tasks = ComicExportTaskStore(storage)
        val old = task()
        tasks.save(old)
        assertEquals(old, ComicExportTaskStore(storage).restore())
        tasks.saveProgress(old.copy(activeUri = "stale.zip", processedBytes = 5))

        val next = old.copy(taskId = "next", activeUri = "new.zip")
        tasks.save(next)
        assertEquals(next, ComicExportTaskStore(storage).restore())

        val completed = old.copy(status = ComicExportStatus.COMPLETED, processedBytes = old.totalBytes)
        tasks.save(completed)
        assertEquals(completed, ComicExportTaskStore(storage).restore())
    }

    private fun task(): ComicExportState {
        val page = ComicExportPage("test-page.png", 10L, "png")
        val chapter = ComicExportChapter("chapter", "第 1 章", 1, "default", listOf(page))
        val comic = ComicExportComic("comic", "测试漫画", "", listOf(chapter))
        return ComicExportState(
            taskId = "test",
            status = ComicExportStatus.RUNNING,
            plan = ComicExportPlan(listOf(comic)),
            totalBytes = page.size
        )
    }

    private class MemoryDocuments : DocumentStorage {
        private val files = mutableMapOf<String, String>()
        override suspend fun read(key: String): String? = files[key]
        override suspend fun write(key: String, value: String) { files[key] = value }
        override suspend fun remove(key: String) { files.remove(key) }
    }
}
