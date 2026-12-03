package com.rchdliang.copymanga_neo.data.export.portable

import com.rchdliang.copymanga_neo.domain.model.ComicExportChapter
import com.rchdliang.copymanga_neo.domain.model.ComicExportComic
import com.rchdliang.copymanga_neo.domain.model.ComicExportPage
import com.rchdliang.copymanga_neo.domain.text.TraditionalChineseConverter
import kotlinx.serialization.json.Json
import com.rchdliang.copymanga_neo.domain.model.ComicExportDraft
import com.rchdliang.copymanga_neo.domain.model.ComicExportFailure
import com.rchdliang.copymanga_neo.domain.model.ComicExportFormat
import com.rchdliang.copymanga_neo.domain.model.ComicExportOutput
import com.rchdliang.copymanga_neo.domain.model.ComicExportPlan
import com.rchdliang.copymanga_neo.domain.model.ComicExportState
import com.rchdliang.copymanga_neo.domain.model.ComicExportStatus
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class ComicExportResultTest {
    private val output = ComicExportOutput(
        "chapter-1",
        "content://test/comic",
        "comic.cbz",
        ComicExportFormat.CBZ.mimeType
    )

    @Test
    fun cancelledExportReportsCompletedFilesAndCleanupWarning() {
        val state = ComicExportState(
            status = ComicExportStatus.CANCELLED,
            outputs = listOf(output),
            cleanupWarning = "cleanup failed"
        )
        val message = state.resultMessage()
        assertTrue(message.contains("已取消"))
        assertTrue(message.contains("成功 1 项"))
        assertTrue(message.contains("保存位置检查"))
    }

    @Test
    fun failedExportShowsReasonRatherThanSuccessfulCompletion() {
        val message = ComicExportState(
            status = ComicExportStatus.COMPLETED,
            failures = listOf(ComicExportFailure("chapter-1", "comic.cbz", "保存空间不足"))
        ).resultMessage()
        assertTrue(message.startsWith("导出失败"))
        assertTrue(message.contains("失败 1 项"))
        assertTrue(message.contains("保存空间不足"))
    }

    @Test
    fun archiveNameFollowsDisplayPreferenceWhileEntriesAndManifestKeepSourceNames() {
        val dictionary = TraditionalChineseConverter.fromDictionaries(
            TraditionalChineseConverter.dictionaryFiles.associateWith { if (it == "TSCharacters.txt") "書\t书\n話\t话" else "" }
        )
        val page = ComicExportPage("page", 1, "png")
        val chapter = ComicExportChapter("id", "第一話", 1, "番外篇", listOf(page))
        val comic = ComicExportComic("book", "書名", "作者", listOf(chapter))
        val plan = ComicExportPlan(listOf(comic))
        for (format in listOf(ComicExportFormat.ZIP, ComicExportFormat.CHAPTER_ZIP, ComicExportFormat.CBZ)) {
            val original = exportUnits(plan, format).single()
            val simplified = exportUnits(plan, format, dictionary).single()
            assertTrue(original.name.startsWith("書名_"))
            assertTrue(simplified.name.startsWith("书名_"))
            if (format != ComicExportFormat.ZIP) assertTrue("第一话" in simplified.name)
            assertTrue(simplified.name.endsWith("." + format.extension))
            assertEquals(original.id, simplified.id)
            assertEquals(exportManifest(original), exportManifest(simplified))
            assertTrue("第一話" in exportManifest(simplified))
            if (format == ComicExportFormat.ZIP) {
                assertTrue("第一話" in exportArchivePageName(simplified.comic, simplified.chapters.single(), 0, page, format))
            }
        }
    }

    @Test
    fun retryDraftRestoresItsOwnCompletedFiles() {
        val draft = ComicExportDraft(ComicExportPlan(emptyList()), listOf(output))
        val restored = Json.decodeFromString(ComicExportDraft.serializer(), Json.encodeToString(ComicExportDraft.serializer(), draft))
        assertEquals(listOf(output), restored.outputs)
    }
}
