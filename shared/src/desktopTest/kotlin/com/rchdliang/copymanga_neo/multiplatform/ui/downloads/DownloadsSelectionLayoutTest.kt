package com.rchdliang.copymanga_neo.multiplatform.ui.downloads

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import com.rchdliang.copymanga_neo.domain.model.DownloadedComicInfo
import com.rchdliang.copymanga_neo.domain.model.NovelBook
import com.rchdliang.copymanga_neo.domain.model.NovelCachedVolume
import com.rchdliang.copymanga_neo.domain.model.NovelVolume
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import com.rchdliang.copymanga_neo.domain.repository.DownloadRepository
import com.rchdliang.copymanga_neo.domain.repository.NovelRepository
import com.rchdliang.copymanga_neo.domain.repository.ReadingSessionRepository
import com.rchdliang.copymanga_neo.multiplatform.app.MainNavigationShell
import com.rchdliang.copymanga_neo.multiplatform.app.MainTab
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DownloadsSelectionLayoutTest {
    @Test fun downloadedBooksFitThreeColumnsAndAlignHeaderOnPhones() = runSkikoComposeUiTest(size = Size(402f, 874f)) {
        val books = List(4) { index ->
            DownloadedBookItem.Comic(DownloadedComicInfo("book-$index", "漫画 $index", null, "", "", null, null, null, 1, 1, 0))
        }
        var width by mutableStateOf(375.dp)
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme {
                    Box(Modifier.width(width)) {
                        DownloadsContent(
                            uiState = DownloadsUiState(isLoading = false, downloadedBooks = books),
                            onComicClick = {}, onExitSelectionMode = {}, onSelectAll = {},
                            onInvertSelection = {}, onPause = {}, onResume = {}, onCancel = {},
                            onToggleSelection = {}, onEnterSelectionMode = {}, onDeleteSelected = {}
                        )
                    }
                }
            }
        }
        fun assertColumnsAndHeaderAlignment(count: Int) {
            val bounds = (0..count).map { onNodeWithText("漫画 $it").getBoundsInRoot() }
            assertTrue(bounds.take(count).all { it.top in (bounds.first().top - 2.dp)..(bounds.first().top + 2.dp) })
            assertTrue(bounds.last().top > bounds.first().top)
            assertEquals(bounds.first().left, bounds.last().left)
            val headerBounds = onNodeWithText("已下载").getBoundsInRoot()
            val filterBounds = onNodeWithContentDescription("下载类型筛选").getBoundsInRoot()
            assertTrue(kotlin.math.abs((headerBounds.left - bounds.first().left).value) <= 1f, "header=${headerBounds.left}, card=${bounds.first().left}")
            val headerCenterY = (headerBounds.top.value + headerBounds.bottom.value) / 2f
            val filterCenterY = (filterBounds.top.value + filterBounds.bottom.value) / 2f
            assertEquals(headerCenterY, filterCenterY, 4f)
        }
        assertColumnsAndHeaderAlignment(3)
        runOnIdle { width = 402.dp }
        assertColumnsAndHeaderAlignment(3)
    }

    @Test fun kindFilterChipsFilterBooksAndResetFromEmptyState() = runSkikoComposeUiTest(size = Size(1200f, 800f)) {
        val comic = DownloadedBookItem.Comic(DownloadedComicInfo("c-1", "测试漫画作品", null, "", "", null, null, null, 1, 1, 0))
        val novel = DownloadedBookItem.Novel(
            DownloadedNovelInfo(
                book = NovelBook("n-1", "测试小说作品", "", emptyList()),
                volumes = listOf(
                    NovelCachedVolume(
                        mode = RequestMode.WEB,
                        owner = "guest",
                        book = NovelBook("n-1", "测试小说作品", "", emptyList()),
                        volume = NovelVolume("v-1", "第一卷", 0, null, null),
                        cachedImages = 0,
                        totalImages = 0,
                        lastAccessedAt = 1L,
                        downloadRequested = true
                    )
                )
            )
        )
        var state by mutableStateOf(DownloadsUiState(isLoading = false, downloadedBooks = listOf(comic, novel)))
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme {
                    DownloadsContent(
                        uiState = state,
                        onKindFilterSelected = { state = state.copy(kindFilter = it) },
                        onComicClick = {}, onExitSelectionMode = {}, onSelectAll = {},
                        onInvertSelection = {}, onPause = {}, onResume = {}, onCancel = {},
                        onToggleSelection = {}, onEnterSelectionMode = {}, onDeleteSelected = {}
                    )
                }
            }
        }
        onNodeWithText("2 部").assertIsDisplayed()
        onNodeWithText("全部").assertIsDisplayed()
        onNodeWithText("测试漫画作品").assertIsDisplayed()
        onNodeWithText("测试小说作品").assertIsDisplayed()

        onNodeWithContentDescription("下载类型筛选").performClick()
        onNode(isSelectable() and hasText("全部")).assertIsDisplayed()
        onNode(isSelectable() and hasText("漫画")).assertIsDisplayed()
        onNode(isSelectable() and hasText("轻小说")).assertIsDisplayed()
        onNode(isSelectable() and hasText("漫画")).performClick()
        onNodeWithText("1 部").assertIsDisplayed()
        onNodeWithText("测试漫画作品").assertIsDisplayed()
        onNodeWithText("测试小说作品").assertDoesNotExist()

        onNodeWithContentDescription("下载类型筛选").performClick()
        onNode(isSelectable() and hasText("轻小说")).performClick()
        onNodeWithText("测试小说作品").assertIsDisplayed()
        onNodeWithText("测试漫画作品").assertDoesNotExist()

        runOnIdle { state = DownloadsUiState(isLoading = false, downloadedBooks = listOf(comic), kindFilter = DownloadsKindFilter.NOVEL) }
        onNodeWithText("没有已下载的轻小说").assertIsDisplayed()
        onNodeWithText("查看全部下载").performClick()
        onNodeWithText("测试漫画作品").assertIsDisplayed()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun selectAllAndInvertRespectActiveKindFilter() = runTest {
        val comic = DownloadedComicInfo("c-1", "测试漫画", null, "", "", null, null, null, 1, 1, 10L)
        val novelBook = NovelBook("n-1", "测试小说", "", emptyList())
        val novelVolume = NovelCachedVolume(
            mode = RequestMode.WEB,
            owner = "guest",
            book = novelBook,
            volume = NovelVolume("v-1", "第一卷", 0, null, null),
            cachedImages = 0,
            totalImages = 0,
            lastAccessedAt = 20L,
            downloadRequested = true
        )
        val downloadRepo = Proxy.newProxyInstance(
            DownloadRepository::class.java.classLoader,
            arrayOf(DownloadRepository::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "awaitReady" -> Result.success(Unit)
                "getDownloadProgress" -> MutableStateFlow(emptyMap<String, Any>())
                "getAllDownloadedComics" -> flowOf(listOf(comic))
                else -> error("Unexpected call: ${method.name}")
            }
        } as DownloadRepository
        val novelRepo = Proxy.newProxyInstance(
            NovelRepository::class.java.classLoader,
            arrayOf(NovelRepository::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "awaitCachedVolumes", "refreshCachedVolumes" -> Result.success(Unit)
                "getCachedVolumes" -> MutableStateFlow(listOf(novelVolume))
                else -> error("Unexpected call: ${method.name}")
            }
        } as NovelRepository
        val sessionRepo = Proxy.newProxyInstance(
            ReadingSessionRepository::class.java.classLoader,
            arrayOf(ReadingSessionRepository::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "getCacheReadyFlow" -> flowOf(true)
                "getSessionChanges" -> flowOf(0L)
                "getReadingSessionSync" -> null
                else -> error("Unexpected call: ${method.name}")
            }
        } as ReadingSessionRepository

        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val vm = DownloadsViewModel(downloadRepo, novelRepo, sessionRepo)
            store.put("downloads", vm)
            advanceUntilIdle()
            assertEquals(2, vm.uiState.value.downloadedBooks.size)

            vm.selectKindFilter(DownloadsKindFilter.COMIC)
            val comicKey = vm.uiState.value.filteredDownloadedBooks.single().key
            vm.enterSelectionMode(comicKey)
            vm.selectAll()
            assertEquals(setOf(comicKey), vm.uiState.value.selectedKeys)

            vm.invertSelection()
            assertEquals(emptySet(), vm.uiState.value.selectedKeys)

            vm.focusBook("n-1")
            assertEquals(DownloadsKindFilter.ALL, vm.uiState.value.kindFilter)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    @Test fun loadingAndReadErrorsHaveDistinctPageStates() = runSkikoComposeUiTest(size = Size(402f, 874f)) {
        var state by mutableStateOf(DownloadsUiState())
        var retries = 0
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme {
                    DownloadsContent(
                        uiState = state, onComicClick = {}, onExitSelectionMode = {}, onSelectAll = {},
                        onInvertSelection = {}, onPause = {}, onResume = {}, onCancel = {},
                        onToggleSelection = {}, onEnterSelectionMode = {}, onDeleteSelected = {},
                        onReload = { retries++; state = DownloadsUiState() }
                    )
                }
            }
        }
        val loading = SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate)
        onNode(loading).assertIsDisplayed()
        onNodeWithText("还没有下载的作品").assertDoesNotExist()

        val book = DownloadedComicInfo("book", "已下载的漫画", null, "", "", null, null, null, 1, 1, 0)
        runOnIdle { state = state.copy(downloadedBooks = listOf(DownloadedBookItem.Comic(book))) }
        onNodeWithText(book.name).assertIsDisplayed()
        onNode(loading).assertIsDisplayed()

        runOnIdle { state = state.copy(loadError = "无法读取本地目录") }
        onNodeWithText("下载记录读取失败").assertIsDisplayed()
        onNodeWithText("无法读取本地目录").assertIsDisplayed()
        onNodeWithText(book.name).assertDoesNotExist()
        onNode(loading).assertDoesNotExist()
        onNodeWithText("重新读取").performClick()
        onNode(loading).assertIsDisplayed()
        runOnIdle { assertEquals(1, retries); state = state.copy(isLoading = false) }
        onNodeWithText("还没有下载的作品").assertIsDisplayed()
        onNode(loading).assertDoesNotExist()
    }

    @Test fun selectionControlsStayVisibleWithAScrolledGridAndBottomSafeArea() =
        runSkikoComposeUiTest(size = Size(402f, 874f)) {
            val books = List(40) { index ->
                DownloadedBookItem.Comic(DownloadedComicInfo(
                    pathWord = "comic-$index", name = "漫画 $index", cover = null,
                    authorNames = "", statusDisplay = "", lastUpdate = null, lastChapterName = null,
                    brief = null, totalChapters = 1, downloadedChapters = 1, downloadAt = 0
                ))
            }
            var shelf by mutableStateOf(DownloadsUiState(isLoading = false, downloadedBooks = books))
            var bottom by mutableStateOf(0.dp)
            setContent {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    MaterialTheme {
                        val insets = WindowInsets(bottom = bottom)
                        MainNavigationShell(MainTab.DOWNLOADS, {}, false, null, 0, insets) {
                            Box(Modifier.fillMaxSize().windowInsetsPadding(insets)) {
                                DownloadsContent(
                                    uiState = shelf, onComicClick = {}, onExitSelectionMode = {},
                                    onSelectAll = {}, onInvertSelection = {}, onPause = {}, onResume = {},
                                    onCancel = {}, onToggleSelection = {}, onDeleteSelected = {},
                                    onEnterSelectionMode = { shelf = shelf.copy(isSelectionMode = true, selectedKeys = setOf(it)) }
                                )
                            }
                        }
                    }
                }
            }
            val grid = onNode(hasScrollToIndexAction())
            grid.performScrollToIndex(21)
            onNodeWithText("漫画 21").performTouchInput { longClick() }
            val selectAll = onNodeWithContentDescription("全选")
            selectAll.assertIsDisplayed()
            grid.performScrollToIndex(35)
            assertEquals(selectAll.getUnclippedBoundsInRoot(), selectAll.getBoundsInRoot())
            val delete = onNodeWithText("删除 1 部")
            val initialBottom = delete.getBoundsInRoot().bottom
            runOnIdle { bottom = 34.dp }
            assertEquals(initialBottom - 34.dp, delete.getBoundsInRoot().bottom)
        }
}
