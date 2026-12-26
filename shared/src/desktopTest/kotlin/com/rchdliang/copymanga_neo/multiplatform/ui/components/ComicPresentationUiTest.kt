package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.multiplatform.ui.downloads.DownloadingCard
import com.rchdliang.copymanga_neo.domain.repository.ComicLoadingSettings
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class ComicPresentationUiTest {
    @Test fun previousRowWaitsForMetadataAndScrollWithoutReRequestingFallback() = runSkikoComposeUiTest {
        fun books(ids: String) = ids.map { ComicSummary(it.toString(), it.toString(), null, null, null, null, null, null, null) }
        fun state(known: String, blocked: Set<String> = emptySet()) = ComicPresentationUiState(
            ready = true, hideBlocked = true, blocked = listOf(Theme("标签", "tag")), blockedComics = blocked,
            metadata = known.associate { it.toString() to ComicCardMetadata(it.toString(), emptyList(), null, null, null, 0) }
        )
        val presentation = mutableStateOf(state("ABC"))
        val requests = mutableListOf<String>()
        val context = ComicPresentationContext(presentation, { paths, _ -> requests.addAll(paths) }, {}, {}, null, {})
        var ids by mutableStateOf("ABC")
        var revision by mutableIntStateOf(0)
        var scrolling by mutableStateOf(false)
        setContent {
            CompositionLocalProvider(LocalComicPresentation provides context) {
                val window = comicWindow(books(ids), revision, 3) { scrolling }
                ComicPreloadEffect(ids.map { it.toString() }, revision)
                CompositionLocalProvider(LocalFallbackCards provides window.fallbackKeys) {
                    window.fallbackKeys.forEach { comicVisibility(it) }
                }
                Text(window.items.joinToString("") { it.pathWord })
            }
        }
        onNodeWithText("ABC").assertExists()
        runOnIdle { revision++; ids = "DEF" }
        onNodeWithText("ABC").assertExists()
        runOnIdle { presentation.value = state("ABCD") }
        onNodeWithText("DAB").assertExists()
        runOnIdle { scrolling = true; presentation.value = state("ABCDEF") }
        onNodeWithText("DAB").assertExists()
        runOnIdle { presentation.value = state("ABCDEF", setOf("B")) }
        onNodeWithText("DA").assertExists()
        runOnIdle { scrolling = false }
        onNodeWithText("DEF").assertExists()
        runOnIdle { ids = "DEFA" }
        onNodeWithText("DEFA").assertExists()
        runOnIdle { assertEquals("ABCDEFA", requests.joinToString("")) }
    }

    @Test fun briefUsesRemainingHeightWithoutMovingFooter() = runSkikoComposeUiTest {
        val brief = "一段很长的作品简介。".repeat(80)
        var title by mutableStateOf("标题")
        var height by mutableStateOf(220.dp)
        setContent {
            MaterialTheme {
                BookCardInformation(Modifier.size(220.dp, height), listOf("冒险"), brief,
                    popular = 123, updated = null, title = title, subtitle = "作者")
            }
        }
        fun lines(): Int {
            val results = mutableListOf<TextLayoutResult>()
            onNodeWithText(brief).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(results)) }
            val layout = results.single()
            assertTrue(layout.isLineEllipsized(layout.lineCount - 1))
            return layout.lineCount
        }
        val single = lines()
        assertTrue(single > 5, "高卡片只显示了 $single 行")
        val footer = onNodeWithText("123").getUnclippedBoundsInRoot()
        runOnIdle { title = "第一行\n第二行" }
        val double = lines()
        assertTrue(double < single)
        assertEquals(footer, onNodeWithText("123").getUnclippedBoundsInRoot())
        runOnIdle { height = 156.dp }
        assertTrue(lines() in 1 until double)
    }

    @Test fun offUsesSimpleCardEvenWithCachedMetadata() = runSkikoComposeUiTest {
        val tag = Theme("冒险", "adventure")
        val state = mutableStateOf(ComicPresentationUiState(
            ready = true, blocked = listOf(tag),
            metadata = mapOf("book" to ComicCardMetadata("book", listOf(tag), "简介", null, null, 1)),
            loading = ComicLoadingSettings(ComicLoadingMode.OFF, ComicRefreshInterval.WEEKLY)
        ))
        val context = ComicPresentationContext(state, { _, _ -> fail("unexpected preload") }, {}, {}, null, {},
            loadCard = { fail("unexpected card load") })
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalComicPresentation provides context) {
                HorizontalComicCard(ComicSummary("漫画", "book", null, listOf(Author("作者", null)), 10,
                    null, null, listOf(tag), null, null), "book", {})
            }
        }
        mainClock.advanceTimeBy(300)
        onNodeWithText("漫画").assertExists()
        onNodeWithText("作者").assertExists()
        onNodeWithText("冒险").assertDoesNotExist()
        onNodeWithText("简介").assertDoesNotExist()
        onNodeWithContentDescription("已模糊黑名单封面").assertDoesNotExist()
    }

    @Test fun onDemandOnlyFiltersAndLoadsDetailedCards() = runSkikoComposeUiTest {
        val tag = Theme("Blocked", "blocked")
        val requests = mutableListOf<String>()
        val settings = ComicLoadingSettings(ComicLoadingMode.ON_DEMAND, ComicRefreshInterval.WEEKLY)
        fun snapshot(info: Map<String, ComicCardMetadata>) = ComicPresentationUiState(
            metadata = info, ready = true, blocked = listOf(tag), loading = settings, blockedComics = setOf("manual")
        )
        val state = mutableStateOf(snapshot(emptyMap()))
        val context = ComicPresentationContext(state, { paths, _ -> requests.addAll(paths) }, {}, {}, null, {},
            loadCard = { requests.add(it) })
        setContent {
            CompositionLocalProvider(LocalComicPresentation provides context) {
                ComicPreloadEffect(listOf("home", "wide"))
                Text("home=" + comicVisibility("home"))
                Text("wide=" + comicVisibility("wide", detailed = true))
                Text("manual=" + comicVisibility("manual"))
            }
        }
        onNodeWithText("wide=VISIBLE").assertExists()
        mainClock.advanceTimeBy(300)
        runOnIdle {
            assertEquals(listOf("wide"), requests)
            state.value = snapshot(listOf("home", "wide").associateWith {
                ComicCardMetadata(it, listOf(tag), null, null, null, 1)
            })
        }
        onNodeWithText("home=VISIBLE").assertExists()
        onNodeWithText("wide=BLURRED").assertExists()
        onNodeWithText("manual=BLURRED").assertExists()
    }

    @Test fun unrelatedMetadataDoesNotRecomposeVisibleCover() = runSkikoComposeUiTest {
        val blocked = listOf(Theme("Blocked", "blocked"))
        val state = mutableStateOf(ComicPresentationUiState(ready = true, blocked = blocked))
        val context = ComicPresentationContext(state, { _, _ -> }, {}, {}, null, {})
        var commits = 0
        @Composable fun Cover() {
            val visibility = comicVisibility("book")
            SideEffect { commits++ }
            Text(visibility.name)
        }
        setContent { CompositionLocalProvider(LocalComicPresentation provides context) { Cover() } }
        onNodeWithText("PENDING").assertExists()
        val initial = commits
        fun resolve(path: String) {
            state.value = ComicPresentationUiState(
                metadata = mapOf(path to ComicCardMetadata(path, emptyList(), null, null, null, 1)),
                ready = true, blocked = blocked
            )
        }
        runOnIdle { resolve("other") }
        runOnIdle {
            assertEquals(initial, commits)
            resolve("book")
        }
        onNodeWithText("VISIBLE").assertExists()
    }

    private val pending = ComicPresentationContext(
        mutableStateOf(ComicPresentationUiState(ready = true, blocked = listOf(Theme("Blocked", "blocked")))),
        { _, _ -> }, {}, {}, null, {})

    @Test fun pendingMetadataKeepsLocalCardAndRecordClickable() = runSkikoComposeUiTest {
        var comicClicks = 0
        var recordClicks = 0
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalComicPresentation provides pending) {
                    Column(Modifier.width(360.dp)) {
                        ComicCard("本地漫画", null, { comicClicks++ }, Modifier.width(120.dp),
                            comicPathWord = "local", allowPendingContent = true)
                        ReadingHistoryRow("本地记录", null, "", { recordClicks++ },
                            comicPathWord = "record", allowPendingContent = true) {
                            Text("阅读进度", color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
        onNodeWithText("本地漫画").performClick()
        onNodeWithText("本地记录").performClick()
        assertEquals(1, comicClicks)
        assertEquals(1, recordClicks)
    }

    @Test fun pendingMetadataDoesNotHideDownloadControls() = runSkikoComposeUiTest {
        var paused = false
        var cancelled = false
        val progress = DownloadProgressInfo("local", "下载漫画", null, 0, 1, 0f, 1, null, 0f, DownloadTaskStatus.DOWNLOADING)
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalComicPresentation provides pending) {
                    DownloadingCard("下载漫画", null, progress, false, { paused = true }, { cancelled = true },
                        Modifier.width(400.dp))
                }
            }
        }
        onNodeWithContentDescription("暂停").performClick()
        onNodeWithContentDescription("取消下载").performClick()
        assertTrue(paused)
        assertTrue(cancelled)
    }
}
