package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import com.rchdliang.copymanga_neo.domain.model.NovelAnnotation
import com.rchdliang.copymanga_neo.domain.model.NovelReaderPreferences
import com.rchdliang.copymanga_neo.domain.model.NovelTextRange
import com.rchdliang.copymanga_neo.domain.reading.NovelBookSearchProgress
import com.rchdliang.copymanga_neo.domain.reading.NovelSearchScope
import com.rchdliang.copymanga_neo.domain.reading.NovelTextDocument
import com.rchdliang.copymanga_neo.domain.text.TraditionalChineseConverter
import com.rchdliang.copymanga_neo.multiplatform.platform.DesktopPlatformHost
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalNovelTextConverter
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalUiPlatform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class NovelFullTextReaderUiTest {
    @Test
    fun bookmarkActionMatchesSavedCoordinatesAfterScrollingAwayAndBack() = runSkikoComposeUiTest(size = Size(412f, 580f)) {
        val raw = (0..200).joinToString("\n") { "第${it}行正文" }
        val volume = previewNovelVolume().copy(document = NovelTextDocument.decode(raw.encodeToByteArray(), "UTF-8"), sections = emptyList())
        val saved = LocalReadingRecord("owner", "novel", volume.book.path, volume.volume.id, volume.volume.name, fraction = .65)
        val reports = mutableListOf<NovelReaderLocation>()
        val host = DesktopPlatformHost()
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalUiPlatform provides host, LocalNovelReaderPlatform provides host) {
                    NovelReaderContent(
                        NovelReaderState(reader = volume), NovelReaderPreferences(mode = "SCROLL", keepScreenOn = false),
                        bookmarks = listOf(saved), initialPosition = saved.copy(fraction = 0.0), initiallyShowControls = true,
                        actions = NovelReaderActions(position = { reports += it })
                    )
                }
            }
        }
        onNode(hasContentDescription("移除当前位置书签")).assertExists()
        val paragraphs = onNode(hasScrollToIndexAction())
        paragraphs.performScrollToIndex(120)
        waitUntil { reports.lastOrNull()?.line == 120 }
        paragraphs.performScrollToIndex(0)
        waitUntil { reports.lastOrNull()?.line == 0 }
    }

    @Test
    fun emptyBookSearchShowsSkippedVolumes() = runSkikoComposeUiTest {
        val state = NovelReaderSearchUiState(
            query = "关键词", scope = NovelSearchScope.BOOK,
            progress = NovelBookSearchProgress(completedVolumes = 1, totalVolumes = 2,
                complete = true, skippedVolumes = listOf("第二卷"))
        )
        setContent {
            MaterialTheme { NovelReaderSearchPanel(state, { _, _ -> }, {}, {}, {}) }
        }
        onNode(hasText("游客无法读取，已跳过 1 卷：第二卷")).assertExists()
        onNode(hasText("已搜索的卷中没有匹配的文字")).assertExists()
    }

    @Test
    fun rawBookmarkAndAnnotationSurviveDictionaryAndColumnChanges() = runSkikoComposeUiTest(size = Size(1000f, 420f)) {
        val prefix = "二噁英".repeat(320)
        val raw = prefix + "標" + "正文".repeat(400)
        val source = NovelTextDocument.decode(raw.encodeToByteArray(), "UTF-8")
        val volume = previewNovelVolume().copy(document = source, sections = emptyList())
        val record = LocalReadingRecord("owner", "novel", volume.book.path, volume.volume.id,
            volume.volume.name, character = prefix.length)
        val annotation = NovelAnnotation("mark", record.owner, record.group, record.path, record.chapter,
            record.name, "標", NovelTextRange(0, prefix.length, 0, prefix.length + 1))
        val dictionary = TraditionalChineseConverter.fromDictionaries(TraditionalChineseConverter.dictionaryFiles.associateWith {
            when (it) {
                "TSPhrases.txt" -> "二噁英\t二𫫇英"
                "TSCharacters.txt" -> "標\t标"
                else -> ""
            }
        })
        val converter = mutableStateOf<TraditionalChineseConverter?>(null)
        val preferences = mutableStateOf(NovelReaderPreferences(mode = "SCROLL", columns = "SINGLE", keepScreenOn = false))
        val reports = mutableListOf<NovelReaderLocation>()
        val host = DesktopPlatformHost()
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalNovelTextConverter provides converter.value,
                    LocalUiPlatform provides host, LocalNovelReaderPlatform provides host) {
                    NovelReaderContent(NovelReaderState(reader = volume),
                        preferences.value, initialPosition = record, annotations = listOf(annotation),
                        actions = NovelReaderActions(position = { reports += it }))
                }
            }
        }
        fun checkAnchor(glyph: String) {
            val matcher = hasText(glyph, substring = true)
            waitUntil(timeoutMillis = 10_000) { reports.isNotEmpty() && onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
            val text = onNode(matcher).fetchSemanticsNode().config[SemanticsProperties.Text].single()
            val at = text.text.indexOf(glyph)
            assertTrue(text.spanStyles.any { it.start == at && it.end == at + 1 }, "Highlight must cover only the saved character")
            assertEquals(prefix.length, reports.last().character)
        }
        checkAnchor("標")
        runOnIdle { reports.clear(); converter.value = dictionary }
        checkAnchor("标")
        runOnIdle { reports.clear(); preferences.value = preferences.value.copy(mode = "PAGED") }
        checkAnchor("标")
        runOnIdle { reports.clear(); preferences.value = preferences.value.copy(columns = "DOUBLE", fontSize = 22f) }
        checkAnchor("标")
        runOnIdle { reports.clear(); converter.value = null }
        checkAnchor("標")
        runOnIdle { reports.clear(); preferences.value = preferences.value.copy(mode = "SCROLL") }
        checkAnchor("標")
    }
}
