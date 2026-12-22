package com.rchdliang.copymanga_neo.data.text

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppToastHost
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalToastHost
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MetadataTextHost
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.text.TraditionalChineseConverter
import com.rchdliang.copymanga_neo.domain.reading.NovelDisplayDocument
import com.rchdliang.copymanga_neo.domain.reading.NovelTextDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class ChineseDictionaryTest {
    private fun fixtures(folder: String, names: List<String>) = names.associateWith { name ->
        requireNotNull(javaClass.getResourceAsStream("/opencc/$folder$name")).use {
            it.readBytes().toString(Charsets.UTF_8).replace("\r\n", "\n")
        }
    }
    private val files = fixtures("latest/", ChineseDictionaryStore.allowedFiles)
    private val legacy = fixtures("", TraditionalChineseConverter.dictionaryFiles)
    private fun release(version: String = "1.4.2", revision: String = "025f371dc76b598d77384fbdab90c937471844d8") =
        DictionaryRelease(version, revision, files.mapValues { (_, text) ->
            val bytes = text.toByteArray()
            DictionaryFile(ChineseDictionaryStore.gitBlobHash(bytes), bytes.size)
        })
    private fun bundle() = files + mapOf("@version" to "1.4.2", "@revision" to release().revision) +
        files.mapKeys { "@hash:${it.key}" }.mapValues { ChineseDictionaryStore.sha256(it.value.toByteArray()) }
    private fun store(
        read: suspend () -> Map<String, String>? = { null },
        write: suspend (Map<String, String>) -> Unit = {},
        fetch: suspend (String) -> ByteArray = { files.getValue(it.substringAfterLast('/')).toByteArray() },
        latest: suspend () -> DictionaryRelease = { release() }
    ) = ChineseDictionaryStore(read, write, fetch, latest)

    @Test fun blobHashMatchesOfficialGitObjectId() {
        assertEquals("fbe8912067fda73c3d3a491d5cc8bc3698125291",
            ChineseDictionaryStore.gitBlobHash(files.getValue("TSCharacters.txt").toByteArray()))
    }

    @Test fun latestDictionariesConvertTaiwanVariantsAndProtectPhrases() {
        val converter = TraditionalChineseConverter.fromDictionaries(files)
        assertEquals("异世界冒险与校园恋爱", converter.convert("異世界冒險與校園戀愛"))
        assertEquals("里面的头发干了，名著与著作。", converter.convert("裡面的頭髮乾了，名著與著作。"))
        assertEquals("乾隆与乾坤", converter.convert("乾隆與乾坤"))
        assertEquals("岂", converter.convert("\uF900"))
        assertEquals("ABC 123 👩‍🚀\nかな", converter.convert("ABC 123 👩‍🚀\nかな"))
    }
    @OptIn(ExperimentalTestApi::class)
    @Test fun snackbarFollowsDisplayConversionAndKeepsOriginalAction() = runSkikoComposeUiTest {
        val dictionary = store(read = { bundle() })
        runBlocking { dictionary.load().getOrThrow() }
        val enabled = mutableStateOf(false)
        val tag = Theme("戀愛", "love")
        var action: Theme? = null
        setContent {
            MetadataTextHost(enabled.value, dictionary) {
                AppToastHost {
                    val toast = LocalToastHost.current
                    LaunchedEffect(Unit) {
                        toast.showSnackbar("已屏蔽「${tag.name}」", "撤銷") { action = tag }
                    }
                }
            }
        }
        onNodeWithText("已屏蔽「戀愛」").assertExists()
        runOnIdle { enabled.value = true }
        onNodeWithText("已屏蔽「恋爱」").assertExists()
        onNodeWithText("撤销").performClick()
        runOnIdle { assertSame(tag, action) }
    }

    @Test fun displayConversionDoesNotChangeBlacklistIdentity() {
        val theme = Theme("戀愛", "love")
        val fallback = Theme("戀愛", null)
        assertEquals("恋爱", TraditionalChineseConverter.fromDictionaries(files).convert(theme.name))
        assertEquals("戀愛", theme.name)
        assertTrue(theme.matches(Theme("恋爱", "love")))
        assertTrue(fallback.matches(Theme("戀愛", null)))
        assertFalse(fallback.matches(Theme("恋爱", null)))
    }

    @Test fun fullLineConversionKeepsPhraseContextAndRawBoundaries() {
        val converter = TraditionalChineseConverter.fromDictionaries(files)
        val raw = "甲二噁英乙冒險\n乾隆與冒險\n"
        val source = NovelTextDocument.decode(raw.encodeToByteArray(), "UTF-8")
        val display = NovelDisplayDocument(source, converter)
        assertEquals(source.lines.map(converter::convert), display.displayed.lines)
        assertEquals("甲二𫫇英乙冒险", display.displayed.lines.first())
        val glyph = NovelTextRange(0, 2, 0, 3)
        assertEquals(NovelTextRange(0, 2, 0, 4), display.displayRange(glyph))
        assertEquals(glyph, display.sourceRange(display.displayRange(glyph)))
        assertEquals("𫫇", display.quote(glyph, "噁"))
        assertNull(display.quote(glyph, "恶"))
        assertEquals(2, display.sourceOffset(0, 3))
        assertEquals(3, display.sourceOffset(0, 3, end = true))
        val following = display.findMatches("乙").matches.single()
        assertEquals(NovelTextRange(0, 4, 0, 5), following.range)
        assertEquals("乙", following.excerpt.substring(following.matchStart, following.matchEnd))
        assertTrue(display.matches(following, "乙"))
        assertEquals(display.findMatches("冒險"), display.findMatches("冒险"))
        val across = display.findMatches("冒险\n乾隆").matches.single()
        assertTrue(display.matches(across, "冒險\n乾隆"))
        assertEquals(raw, source.lines.joinToString("\n"))
        assertSame(source, NovelDisplayDocument(source).displayed)
    }

    @Test fun offsetsComposeAcrossNormalizationVariantsAndFinalPhraseSegmentation() {
        val converter = TraditionalChineseConverter.fromDictionaries(mapOf(
            "CJK_Compatibility_Ideographs.txt" to "甲\t𠀀",
            "TWVariantsRevPhrases.txt" to "𠀀\t天地",
            "TWVariants.txt" to "",
            "TSPhrases.txt" to "天地\t玄黃宇\n乙丙\t乙𫫇",
            "TSCharacters.txt" to ""
        ))
        val line = converter.convertWithOffsets("始甲乙丙終")
        assertEquals("始玄黃宇乙𫫇終", line.text)
        assertEquals(listOf(0, 1, 4, 5, 7, 8), (0..5).map { line.displayOffset(it) })
        assertEquals(1, line.sourceOffset(2))
        assertEquals(2, line.sourceOffset(2, end = true))
        assertEquals(4, line.sourceOffset(7))
    }

    @Test fun ambiguousReplacementKeepsIdenticalPrefixAndSuffixSelectable() {
        val converter = TraditionalChineseConverter.fromDictionaries(
            TraditionalChineseConverter.dictionaryFiles.associateWith {
                if (it == "TSPhrases.txt") "𠀀甲乙\t𠀀天天乙" else ""
            }
        )
        val display = NovelDisplayDocument(NovelTextDocument.decode("𠀀甲乙".encodeToByteArray(), "UTF-8"), converter)
        val hits = display.findMatches("天").matches
        assertEquals(listOf(2, 3), hits.map { it.displayRange.startCharacter })
        assertTrue(hits.all { it.range == NovelTextRange(0, 2, 0, 3) && display.matches(it, "天") })
        assertEquals("𠀀", display.quote(NovelTextRange(0, 0, 0, 2), "𠀀"))
        assertEquals("乙", display.quote(NovelTextRange(0, 3, 0, 4), "乙"))
    }
    @Test fun localLoadNeverConnectsToNetwork() = runBlocking {
        var calls = 0
        val dictionary = store(fetch = { calls++; error("unexpected") }, latest = { calls++; error("unexpected") })
        assertTrue(dictionary.load().isFailure)
        assertEquals(0, calls)
    }
    @Test fun firstInstallSavesLatestAndRestoresOffline() = runBlocking {
        var saved: Map<String, String>? = null
        var requests = 0
        val dictionary = store(read = { saved }, write = { saved = it },
            fetch = { requests++; files.getValue(it.substringAfterLast('/')).toByteArray() })
        assertTrue(dictionary.install().isSuccess)
        assertEquals(files.size, requests)
        assertEquals("1.4.2", dictionary.version.value)
        val restored = store(read = { saved }, fetch = { error("offline") }, latest = { error("offline") })
        assertTrue(restored.load().isSuccess)
        assertEquals("1.4.2", restored.version.value)
        assertEquals("里面", restored.converter.value!!.convert("裡面"))
    }
    @Test fun updateDistinguishesNewAndAlreadyLatestWithoutRedownloading() = runBlocking {
        var saved = bundle()
        var latest = release("1.4.3", "1".repeat(40))
        var downloads = 0
        val dictionary = store(read = { saved }, write = { saved = it }, latest = { latest },
            fetch = { downloads++; files.getValue(it.substringAfterLast('/')).toByteArray() })
        val changed = dictionary.update().getOrThrow()
        assertTrue(changed.updated)
        assertEquals("1.4.3", changed.version)
        assertEquals(files.size, downloads)
        assertFalse(dictionary.update().getOrThrow().updated)
        assertEquals(files.size, downloads)
        assertFalse(dictionary.isWorking.value)
    }
    @Test fun failedUpdatePreservesPreviousUsableVersion() = runBlocking {
        var saved = bundle()
        val original = saved
        val dictionary = store(read = { saved }, write = { saved = it },
            latest = { release("1.4.3", "2".repeat(40)) }, fetch = { "<html>error</html>".toByteArray() })
        assertTrue(dictionary.load().isSuccess)
        val converter = dictionary.converter.value
        assertTrue(dictionary.update().isFailure)
        assertEquals(original, saved)
        assertEquals("1.4.2", dictionary.version.value)
        assertSame(converter, dictionary.converter.value)
        assertFalse(dictionary.isWorking.value)
    }
    @Test fun cancellationDoesNotPersistPartialDictionary() = runBlocking {
        var writes = 0
        val dictionary = store(write = { writes++ }, fetch = { throw CancellationException("cancelled") })
        try { dictionary.install(); fail("Cancellation must propagate") }
        catch (_: CancellationException) {
            assertEquals(0, writes)
            assertNull(dictionary.converter.value)
            assertFalse(dictionary.isWorking.value)
        }
    }
    @Test fun legacyDictionaryRemainsReadableAndCanUpgrade() = runBlocking {
        var saved = legacy
        val dictionary = store(read = { saved }, write = { saved = it })
        assertTrue(dictionary.load().isSuccess)
        assertEquals("1.1.9", dictionary.version.value)
        assertTrue(dictionary.update().getOrThrow().updated)
        assertEquals("1.4.2", dictionary.version.value)
    }
    @Test fun corruptCachedDictionaryIsRejectedAndReplaced() = runBlocking {
        var saved = bundle() + ("TSCharacters.txt" to "corrupt")
        val dictionary = store(read = { saved }, write = { saved = it })
        assertTrue(dictionary.load().isFailure)
        assertTrue(dictionary.install().isSuccess)
        assertEquals("1.4.2", dictionary.version.value)
    }
    @Test fun languageDefaultsRecognizeSimplifiedAndTraditionalScripts() {
        listOf("zh-CN", "zh-Hans", "zh-Hans-SG", "zh_SG", "zh").forEach { assertTrue(ChineseLanguageDefault.enabled(it)) }
        listOf("en-US", "ja-JP", "zh-TW", "zh-HK", "zh-MO", "zh-Hant-CN").forEach { assertFalse(ChineseLanguageDefault.enabled(it)) }
    }
}
