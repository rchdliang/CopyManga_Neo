package com.rchdliang.copymanga_neo.domain.reading

import com.rchdliang.copymanga_neo.domain.model.NovelBook
import com.rchdliang.copymanga_neo.domain.model.NovelReadingVolume
import com.rchdliang.copymanga_neo.domain.model.NovelSection
import com.rchdliang.copymanga_neo.domain.model.NovelVolume
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test
import com.rchdliang.copymanga_neo.domain.platform.PlatformIOException
import com.rchdliang.copymanga_neo.domain.text.TraditionalChineseConverter

class NovelBookSearchTest {
    private fun volume(id: String, text: String): NovelReadingVolume {
        val document = NovelTextDocument.decode(text.encodeToByteArray(), "UTF-8")
        return NovelReadingVolume(
            NovelBook("book", "示例", "", emptyList()),
            NovelVolume(id, "第" + id + "卷", id.toInt(), null, null),
            listOf(NovelSection("chapter", "章节", 1, 0, document.lines.size, null)),
            document,
            emptyMap(),
            true
        )
    }

    @Test
    fun currentVolumeIsImmediateAndOtherVolumesAreLoadedOnceWithResultsInBookOrder() = runTest {
        val current = volume("2", "风风\n风")
        val volumes =
            listOf(volume("1", "风"), current, volume("3", "风")).associateBy { it.volume.id }
        val loaded = mutableListOf<String>()
        val updates = mutableListOf<NovelBookSearchProgress>()
        val result = searchNovelVolumes(
            "风",
            current,
            volumes.values.map { it.volume },
            load = { loaded += it.id; Result.success(volumes.getValue(it.id)) },
            onProgress = { updates += it })
        assertEquals(listOf("1", "3"), loaded)
        assertEquals(listOf("1", "2", "2", "2", "3"), result.matches.map { it.volumeId })
        assertEquals(5, result.totalHits)
        assertEquals(4, result.paragraphs)
        assertTrue(result.complete)
        assertEquals("2", updates.first { it.completedVolumes == 1 }.matches.first().volumeId)
        assertEquals(3, result.completedVolumes)
    }

    @Test
    fun unreadableVolumeIsSkippedAndLaterMatchesAreIncluded() = runTest {
        val current = volume("2", "目标")
        val loaded = mutableListOf<String>()
        val result = searchNovelVolumes(
            "目标", current,
            listOf(
                volume("1", "").volume,
                current.volume,
                volume("3", "目标").volume
            ),
            load = {
                loaded += it.id
                if (it.id == "1") Result.failure(PlatformIOException("无法读取")) else Result.success(volume(it.id, "目标"))
            }, onProgress = {})
        assertEquals(listOf("1", "3"), loaded)
        assertEquals(listOf("第1卷"), result.skippedVolumes)
        assertEquals(listOf("2", "3"), result.matches.map { it.volumeId })
        assertEquals(2, result.totalHits)
        assertEquals(2, result.completedVolumes)
        assertTrue(result.complete)
        assertEquals(null, result.error)
    }

    @Test
    fun convertedSearchAndCrossVolumeValidationUseWholeLines() = runTest {
        val converter = TraditionalChineseConverter.fromDictionaries(
            TraditionalChineseConverter.dictionaryFiles.associateWith {
                if (it == "TSPhrases.txt") "甲乙\t𫫇风" else ""
            }
        )
        val first = volume("1", "甲乙")
        val second = volume("2", "甲乙甲乙")
        val result = searchNovelVolumes("风", first, listOf(first.volume, second.volume),
            load = { Result.success(second) }, onProgress = {}, currentDisplay = NovelDisplayDocument(first.document, converter))
        assertEquals(3, result.totalHits)
        assertEquals(listOf(1, 1, 3), result.matches.map { it.match.range.startCharacter })
        val hit = result.matches.last().match
        assertTrue(NovelDisplayDocument(second.document, converter).matches(hit, "风"))
        assertFalse(NovelDisplayDocument(volume("2", "甲乙他乙").document, converter).matches(hit, "风"))
    }

    @Test
    fun cancellingSearchPreventsLoadingNextVolume() = runTest {
        val current = volume("1", "目标")
        val loaded = mutableListOf<String>()
        val worker = launch {
            searchNovelVolumes(
                "目标", current, listOf(current.volume, current.volume.copy(id = "2", index = 2)),
                load = { loaded += it.id; Result.success(volume(it.id, "目标")) },
                onProgress = { if (it.completedVolumes == 1) cancel() })
        }
        worker.join()
        assertTrue(worker.isCancelled)
        assertTrue(loaded.isEmpty())
    }
}
