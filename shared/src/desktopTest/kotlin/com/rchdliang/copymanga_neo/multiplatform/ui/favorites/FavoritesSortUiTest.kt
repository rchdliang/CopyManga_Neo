package com.rchdliang.copymanga_neo.multiplatform.ui.favorites

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import coil3.ImageLoader
import coil3.PlatformContext
import com.rchdliang.copymanga_neo.domain.model.BrowseInfo
import com.rchdliang.copymanga_neo.domain.model.FavoriteComic
import com.rchdliang.copymanga_neo.domain.model.FavoriteItem
import com.rchdliang.copymanga_neo.domain.model.FavoritesSort
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import com.rchdliang.copymanga_neo.domain.model.ShelfChapter
import com.rchdliang.copymanga_neo.domain.model.ShelfReadingKey
import com.rchdliang.copymanga_neo.domain.model.ShelfReadingRecord
import com.rchdliang.copymanga_neo.multiplatform.ui.components.*
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class FavoritesSortUiTest {
    private val verticalGrid = hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    private val platform = object : UiPlatform {
        override val backDispatcher = UiBackDispatcher()
        override suspend fun shareText(title: String, text: String) = Result.success(Unit)
        override fun formatDate(epochMilliseconds: Long) = ""
    }

    @Test fun directionToggleKeepsFieldAndFieldChangeKeepsDirection() = runSkikoComposeUiTest(size = Size(320f, 240f)) {
        var sort by mutableStateOf(FavoritesSort.ADDED)
        setContent { CopyManga_NeoTheme { FavoritesSortControl(sort, true, onSortSelected = { sort = it }) } }
        onNodeWithText("降序").performClick()
        runOnIdle { assertEquals(FavoritesSort.ADDED_ASC, sort) }
        onNodeWithContentDescription("排序方式").performClick()
        onNode(hasText("添加时间") and isSelectable()).assertIsSelected()
        onNode(hasText("更新时间") and isSelectable()).assertIsNotSelected()
        onNodeWithText("更新时间").performClick()
        runOnIdle { assertEquals(FavoritesSort.UPDATED_ASC, sort) }
        onNodeWithText("升序").performClick()
        runOnIdle { assertEquals(FavoritesSort.UPDATED, sort) }
        onNodeWithContentDescription("排序方式").performClick()
        onNodeWithText("阅读时间").performClick()
        runOnIdle { assertEquals(FavoritesSort.READ, sort) }
    }

    @Test fun compactControlsRenderInBothThemesAndDisappearWhenLoggedOut() = runSkikoComposeUiTest(size = Size(360f, 640f)) {
        var loggedIn by mutableStateOf(true)
        var dark by mutableStateOf(false)
        var sort by mutableStateOf(FavoritesSort.ADDED)
        setContent {
            CompositionLocalProvider(LocalUiPlatform provides platform, LocalInspectionMode provides true) {
                CopyManga_NeoTheme(darkTheme = dark) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        FavoritesContent(
                            uiState = FavoritesUiState(isLoggedIn = loggedIn, comicSort = sort, favorites = favorites),
                            onComicClick = {}, onNavigateToProfile = {}, onRefresh = {},
                            onExitSelectionMode = {}, onSelectAll = {}, onInvertSelection = {},
                            onToggleSelection = {}, onEnterSelectionMode = {}, onRemoveSelected = {},
                            onSortSelected = { newSort, _ -> sort = newSort }
                        )
                    }
                }
            }
        }
        val titleBounds = onNodeWithText("书架").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val comicTabBounds = onNodeWithText("漫画").fetchSemanticsNode().boundsInRoot
        assertTrue(titleBounds.right < comicTabBounds.left, "Expected title left of tabs, got title=$titleBounds, tab=$comicTabBounds")
        assertEquals(titleBounds.center.y, comicTabBounds.center.y, 4f)
        onNodeWithContentDescription("排序方式").assertIsDisplayed()
        onNodeWithText("降序").assertIsDisplayed()
        onNodeWithText("最新在前").assertDoesNotExist()
        saveRender("favorites-sort-light")
        runOnIdle { dark = true }
        onNodeWithText("降序").performClick()
        onNodeWithText("升序").assertIsDisplayed()
        saveRender("favorites-sort-dark")
        onNodeWithContentDescription("排序方式").performClick()
        onNodeWithText("阅读时间").assertIsDisplayed()
        runOnIdle { loggedIn = false }
        onNodeWithText("书架").assertIsDisplayed()
        onNodeWithContentDescription("排序方式").assertDoesNotExist()
        onNodeWithText("升序").assertDoesNotExist()
        onNodeWithText("阅读时间").assertDoesNotExist()
        saveRender("favorites-sort-logged-out")
    }

    private val favorites = List(60) { index ->
        val comic = FavoriteComic(
            uuid = "comic-$index", bDisplay = true, name = "漫画 $index", pathWord = "comic-$index",
            author = null, theme = null, cover = null, status = 0, popular = null,
            datetimeUpdated = null, lastChapterId = "", lastChapterName = "", browse = null
        )
        FavoriteItem(index, null, false, null, comic)
    }

    private fun ComposeUiTest.setShelfContent(content: @Composable () -> Unit) {
        setContent {
            val loader = remember { ImageLoader.Builder(PlatformContext.INSTANCE).build() }
            DisposableEffect(loader) { onDispose { loader.shutdown() } }
            CompositionLocalProvider(LocalUiPlatform provides platform, LocalAppImageLoader provides loader) {
                CopyManga_NeoTheme { content() }
            }
        }
    }

    @Test fun delayedShelfSelectionDoesNotInterruptReverseSwipe() = runSkikoComposeUiTest(size = Size(360f, 640f)) {
        var shelf by mutableStateOf(FavoritesUiState(isLoggedIn = true))
        val changes = mutableListOf<FavoritesKind>()
        setShelfContent {
            FavoritesContent(
                uiState = shelf, onComicClick = {}, onNavigateToProfile = {}, onRefresh = {},
                onExitSelectionMode = {}, onSelectAll = {}, onInvertSelection = {},
                onToggleSelection = {}, onEnterSelectionMode = {}, onRemoveSelected = {},
                onKindSelected = { changes += it }
            )
        }
        onRoot().performTouchInput { swipeLeft() }
        runOnIdle { assertEquals(listOf(FavoritesKind.NOVEL), changes) }
        onRoot().performTouchInput {
            down(Offset(30f, 300f))
            moveBy(Offset(120f, 0f))
            moveBy(Offset(150f, 0f))
        }
        onNodeWithText("漫画").assertIsSelected()
        // 第一次切页的状态在回滑途中才传回界面。
        runOnIdle { shelf = shelf.copy(selectedKind = changes.single()) }
        onNodeWithText("漫画").assertIsSelected()
        onRoot().performTouchInput { up() }
        onNodeWithText("漫画").assertIsSelected()
        runOnIdle { assertEquals(listOf(FavoritesKind.NOVEL, FavoritesKind.COMIC), changes) }
    }

    @Test fun swipingSwitchesShelvesAndPreservesGridPosition() = runSkikoComposeUiTest(size = Size(360f, 640f)) {
        var shelf by mutableStateOf(FavoritesUiState(isLoggedIn = true, favorites = favorites))
        val changes = mutableListOf<FavoritesKind>()
        setShelfContent {
            FavoritesContent(
                uiState = shelf, onComicClick = {}, onNavigateToProfile = {}, onRefresh = {},
                onExitSelectionMode = {}, onSelectAll = {}, onInvertSelection = {},
                onToggleSelection = {}, onEnterSelectionMode = {}, onRemoveSelected = {},
                onKindSelected = { kind ->
                    changes += kind
                    shelf = shelf.copy(selectedKind = kind)
                }
            )
        }
        val grid = onNode(verticalGrid)
        grid.performScrollToIndex(32)
        val card = onNodeWithText("漫画 32")
        val bounds = card.fetchSemanticsNode().boundsInRoot
        grid.performTouchInput { swipeLeft() }
        onNodeWithText("轻小说").assertIsSelected()
        onNodeWithText("去发现轻小说").assertIsDisplayed()

        onRoot().performTouchInput { swipeRight() }
        onNodeWithText("漫画").assertIsSelected()
        assertEquals(bounds, card.fetchSemanticsNode().boundsInRoot)
        mainClock.autoAdvance = false
        onNodeWithText("轻小说").performClick()
        mainClock.advanceTimeBy(80L)
        val moving = card.getUnclippedBoundsInRoot()
        assertTrue(moving.left.value < bounds.left && moving.left.value > bounds.left - 360f, "点击后应能观察到书架翻页的中间帧")
        mainClock.autoAdvance = true
        onNodeWithText("去发现轻小说").assertIsDisplayed()
        onRoot().performMouseInput {
            moveTo(Offset(35f, 300f))
            press()
            moveBy(Offset(140f, 0f))
            moveBy(Offset(140f, 0f))
            release()
        }
        onNodeWithText("漫画").assertIsSelected()
        runOnIdle {
            assertEquals(listOf(FavoritesKind.NOVEL, FavoritesKind.COMIC, FavoritesKind.NOVEL, FavoritesKind.COMIC), changes)
        }
    }

    @Test fun scrollingHidesSortAndReturningToTopRestoresIt() = runSkikoComposeUiTest(size = Size(360f, 640f)) {
        var refreshes = 0
        setShelfContent {
            FavoritesContent(
                uiState = FavoritesUiState(isLoggedIn = true, favorites = favorites),
                onComicClick = {}, onNavigateToProfile = {}, onRefresh = { refreshes++ },
                onExitSelectionMode = {}, onSelectAll = {}, onInvertSelection = {},
                onToggleSelection = {}, onEnterSelectionMode = {}, onRemoveSelected = {}
            )
        }
        val grid = onNode(verticalGrid)
        val sort = onNodeWithContentDescription("排序方式")
        val toTop = onNodeWithContentDescription("返回顶部")
        sort.assertIsDisplayed()
        toTop.assertDoesNotExist()
        val expandedTop = grid.fetchSemanticsNode().boundsInRoot.top
        grid.performTouchInput { swipeUp() }
        sort.assertIsNotDisplayed()
        toTop.assertDoesNotExist()
        val collapsedTop = grid.fetchSemanticsNode().boundsInRoot.top
        onRoot().performTouchInput {
            down(center)
            moveBy(Offset(0f, 26f))
        }
        val partialTop = grid.fetchSemanticsNode().boundsInRoot.top
        assertTrue(partialTop > collapsedTop && partialTop < expandedTop)
        onRoot().performTouchInput { moveBy(Offset(0f, 6f)) }
        assertEquals(partialTop + 6f, grid.fetchSemanticsNode().boundsInRoot.top, 1f)
        onRoot().performTouchInput { moveBy(Offset(0f, -4f)) }
        assertEquals(partialTop + 2f, grid.fetchSemanticsNode().boundsInRoot.top, 1f)
        onRoot().performTouchInput { advanceEventTime(200); up() }
        assertEquals(partialTop + 2f, grid.fetchSemanticsNode().boundsInRoot.top, 1f)
        grid.performTouchInput { swipe(center, center + Offset(0f, 90f), durationMillis = 500) }
        sort.assertIsDisplayed()
        assertEquals(expandedTop, grid.fetchSemanticsNode().boundsInRoot.top)
        toTop.assertIsDisplayed()
        val visibleButtonTop = toTop.fetchSemanticsNode().boundsInRoot.top
        mainClock.autoAdvance = false
        try {
            onRoot().performTouchInput {
                down(center)
                moveBy(Offset(0f, -70f))
            }
            mainClock.advanceTimeBy(112)
            assertTrue(toTop.fetchSemanticsNode().boundsInRoot.top > visibleButtonTop)
            onRoot().performTouchInput { advanceEventTime(200); up() }
        } finally {
            mainClock.autoAdvance = true
        }
        toTop.assertDoesNotExist()
        grid.performTouchInput { swipe(center, center + Offset(0f, 90f), durationMillis = 500) }
        toTop.assertIsDisplayed()
        toTop.performClick()
        onNodeWithText("漫画 0").assertIsDisplayed()
        toTop.assertDoesNotExist()
        runOnIdle { assertEquals(0, refreshes) }
        grid.performTouchInput { swipeDown() }
        runOnIdle { assertEquals(1, refreshes) }
    }

    @Test fun selectingAScrolledCardKeepsItsPositionAndShowsFixedActions() = runSkikoComposeUiTest(size = Size(360f, 640f)) {
        var shelf by mutableStateOf(FavoritesUiState(isLoggedIn = true, favorites = favorites))
        setShelfContent {
            FavoritesContent(
                uiState = shelf,
                onComicClick = {}, onNavigateToProfile = {}, onRefresh = {},
                onKindSelected = { shelf = shelf.copy(selectedKind = it) },
                onEnterSelectionMode = { shelf = shelf.copy(isSelectionMode = true, selectedIds = setOf(it)) },
                onExitSelectionMode = { shelf = shelf.copy(isSelectionMode = false, selectedIds = emptySet()) },
                onSelectAll = { shelf = shelf.copy(selectedIds = favorites.map { it.uuid }.toSet()) },
                onInvertSelection = { shelf = shelf.copy(selectedIds = favorites.map { it.uuid }.toSet() - shelf.selectedIds) },
                onToggleSelection = {}, onRemoveSelected = {}
            )
        }
        onNode(verticalGrid).performScrollToIndex(32)
        val card = onNodeWithText("漫画 32")
        val bounds = card.fetchSemanticsNode().boundsInRoot
        card.performTouchInput { longClick() }
        onNodeWithText("轻小说").assertDoesNotExist()
        onNode(verticalGrid).performTouchInput { swipeLeft() }
        runOnIdle { assertEquals(FavoritesKind.COMIC, shelf.selectedKind) }
        onNodeWithText("已选 1 部").assertIsDisplayed()
        onNodeWithText("移除 1 部").assertIsDisplayed()
        assertEquals(bounds, card.fetchSemanticsNode().boundsInRoot)
        val check = onNodeWithContentDescription("已选择", useUnmergedTree = true)
        val checkCenter = check.fetchSemanticsNode().boundsInRoot.center
        assertEquals(bounds.center.x, checkCenter.x, 1f)
        assertEquals(bounds.center.y, checkCenter.y, 1f)
        saveRender("favorites-selection")
        onNodeWithContentDescription("全选").performClick()
        onNodeWithText("已选 60 部").assertIsDisplayed()
        onNodeWithContentDescription("反选").performClick()
        onNodeWithText("移除 0 部").assertIsNotEnabled()
        onNodeWithContentDescription("取消选择").performClick()
        onNodeWithText("轻小说").assertIsDisplayed()
        check.assertDoesNotExist()
        assertEquals(bounds, card.fetchSemanticsNode().boundsInRoot)
    }

    @Test fun emptyShelvesShowOneIndicatorUntilRefreshFinishes() = runSkikoComposeUiTest(size = Size(360f, 640f)) {
        var shelf by mutableStateOf(FavoritesUiState(isLoggedIn = true, isLoading = true))
        val discoveries = mutableListOf<FavoritesKind>()
        setShelfContent {
            FavoritesContent(
                uiState = shelf, onComicClick = {}, onNavigateToProfile = {}, onRefresh = {},
                onExitSelectionMode = {}, onSelectAll = {}, onInvertSelection = {},
                onToggleSelection = {}, onEnterSelectionMode = {}, onRemoveSelected = {},
                onDiscover = { discoveries += shelf.selectedKind }
            )
        }
        val loading = SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate)
        onAllNodes(loading).assertCountEquals(1)
        onNodeWithContentDescription("排序方式").assertIsDisplayed()
        onNodeWithText("还没有收藏").assertDoesNotExist()
        runOnIdle { shelf = shelf.copy(selectedKind = FavoritesKind.NOVEL, isLoading = false, novelsLoading = true) }
        onAllNodes(loading).assertCountEquals(1)
        runOnIdle { shelf = shelf.copy(novelsLoading = false) }
        onAllNodes(loading).assertCountEquals(0)
        onNodeWithText("还没有收藏").assertIsDisplayed()
        onNodeWithContentDescription("排序方式").assertDoesNotExist()
        onNodeWithText("去发现轻小说").performClick()
        runOnIdle { shelf = shelf.copy(selectedKind = FavoritesKind.COMIC) }
        onNodeWithContentDescription("排序方式").assertDoesNotExist()
        onNodeWithText("去发现漫画").performClick()
        runOnIdle { assertEquals(listOf(FavoritesKind.NOVEL, FavoritesKind.COMIC), discoveries) }
        runOnIdle { shelf = shelf.copy(error = "书架加载失败") }
        onNodeWithContentDescription("排序方式").assertIsDisplayed()
        onNodeWithText("去发现漫画").assertDoesNotExist()
    }

    @Test fun filterChipsBadgesAndEmptyStateWork() = runSkikoComposeUiTest(size = Size(480f, 640f)) {
        val chapters = listOf(ShelfChapter("one", "第一章"), ShelfChapter("two", "第二章"))
        fun comicItem(uuid: Int, name: String, path: String, browse: BrowseInfo? = null) = FavoriteItem(
            uuid, null, null, null,
            FavoriteComic(
                "id-$uuid", true, name, path, null, null, null, 0, null, null,
                "two", "第二章", browse
            )
        )
        val unread = comicItem(1, "未读作品", "unread")
        val reading = comicItem(2, "在读作品", "reading", BrowseInfo(null, "reading", "one", "第一章"))
        val updated = comicItem(3, "更新作品", "updated", BrowseInfo(null, "updated", "one", "第一章"))
        val caughtUp = comicItem(4, "追平作品", "caught-up", BrowseInfo(null, "caught-up", "two", "第二章"))
        val updatedRecord = ShelfReadingRecord(ShelfReadingKey("owner", RequestMode.WEB, "comic", "updated"))
            .read("one", "第一章", true, 1).observeCatalog(chapters.take(1)).observeCatalog(chapters)
        val caughtUpRecord = ShelfReadingRecord(ShelfReadingKey("owner", RequestMode.WEB, "comic", "caught-up"))
            .read("two", "第二章", true, 1).observeCatalog(chapters)

        var shelf by mutableStateOf(
            FavoritesUiState(
                isLoggedIn = true,
                favorites = listOf(unread, reading, updated, caughtUp),
                comicReadingStates = mapOf("updated" to updatedRecord, "caught-up" to caughtUpRecord)
            )
        )
        setShelfContent {
            FavoritesContent(
                uiState = shelf,
                onComicClick = {}, onNavigateToProfile = {}, onRefresh = {},
                onFilterToggled = { filter, kind ->
                    shelf = if (kind == FavoritesKind.NOVEL) {
                        shelf.copy(novelFilters = toggleFavoritesFilter(shelf.novelFilters, filter))
                    } else {
                        shelf.copy(comicFilters = toggleFavoritesFilter(shelf.comicFilters, filter))
                    }
                },
                onKindSelected = { shelf = shelf.copy(selectedKind = it) },
                onExitSelectionMode = {}, onSelectAll = {}, onInvertSelection = {},
                onToggleSelection = {}, onEnterSelectionMode = {}, onRemoveSelected = {}
            )
        }

        onNodeWithText("筛选").assertIsDisplayed().performClick()
        val allMenuItem = onNode(isSelectable() and hasText("全部"))
        val updatedMenuItem = onNode(isSelectable() and hasText("更新"))
        val unreadMenuItem = onNode(isSelectable() and hasText("未读"))
        val readingMenuItem = onNode(isSelectable() and hasText("在读"))
        val caughtUpMenuItem = onNode(isSelectable() and hasText("读完"))
        allMenuItem.assertIsDisplayed()
        updatedMenuItem.assertIsDisplayed()
        unreadMenuItem.assertIsDisplayed()
        readingMenuItem.assertIsDisplayed()
        caughtUpMenuItem.assertIsDisplayed()

        unreadMenuItem.performClick()
        readingMenuItem.assertIsDisplayed().performClick()
        onNodeWithText("未读·在读").assertIsDisplayed()
        onNodeWithText("未读作品").assertIsDisplayed()
        onNodeWithText("在读作品").assertIsDisplayed()
        onNodeWithText("更新作品").assertDoesNotExist()
        onNodeWithText("追平作品").assertDoesNotExist()

        val unreadLabelLeft = onNode(hasText("未读") and hasAnyAncestor(isSelectable()), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.left
        val caughtUpLabelLeft = onNode(hasText("读完") and hasAnyAncestor(isSelectable()), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.left
        assertEquals(unreadLabelLeft, caughtUpLabelLeft, 1f)

        updatedMenuItem.performClick()
        onNodeWithText("未读完").assertIsDisplayed()

        allMenuItem.performClick()
        allMenuItem.performKeyInput {
            pressKey(androidx.compose.ui.input.key.Key.Escape)
        }
        waitForIdle()
        onNodeWithText("未读").assertIsDisplayed()
        onNodeWithText("续读：第一章").assertIsDisplayed()
        onNodeWithText("更新：第二章").assertIsDisplayed()
        onNodeWithText("读完").assertIsDisplayed()
        saveRender("favorites-filter-pills")

        runOnIdle {
            shelf = shelf.copy(
                comicFilters = setOf(FavoritesFilter.UPDATED, FavoritesFilter.UNREAD, FavoritesFilter.READING),
                favorites = listOf(caughtUp)
            )
        }
        onNodeWithText("没有未读完的漫画").assertIsDisplayed()
        runOnIdle {
            shelf = shelf.copy(
                comicFilters = setOf(FavoritesFilter.UPDATED, FavoritesFilter.UNREAD),
                favorites = listOf(reading, caughtUp)
            )
        }
        onNodeWithText("没有更新或未读的漫画").assertIsDisplayed()
        onNodeWithText("显示全部").performClick()
        onNodeWithText("在读作品").assertIsDisplayed()
        onNodeWithText("追平作品").assertIsDisplayed()

        runOnIdle {
            shelf = shelf.copy(
                comicFilters = setOf(FavoritesFilter.UNREAD),
                novels = listOf(
                    com.rchdliang.copymanga_neo.domain.model.NovelShelfEntry(
                        1,
                        com.rchdliang.copymanga_neo.domain.model.NovelBook("novel-1", "轻小说作品", "", emptyList()),
                        "two",
                        "第二卷"
                    )
                )
            )
        }
        onNodeWithText("轻小说").performClick()
        onNodeWithText("轻小说作品").assertIsDisplayed()
        onNodeWithText("筛选").assertIsDisplayed()
    }

    @Test fun wideShelfMergesCompactTabsAndSortControlsIntoSingleHeaderRow() = runSkikoComposeUiTest(size = Size(1200f, 800f)) {
        setShelfContent {
            FavoritesContent(
                uiState = FavoritesUiState(isLoggedIn = true, favorites = favorites),
                onComicClick = {}, onNavigateToProfile = {}, onRefresh = {},
                onExitSelectionMode = {}, onSelectAll = {}, onInvertSelection = {},
                onToggleSelection = {}, onEnterSelectionMode = {}, onRemoveSelected = {}
            )
        }
        val title = onNodeWithText("书架").fetchSemanticsNode().boundsInRoot
        val comicTab = onNodeWithText("漫画").fetchSemanticsNode().boundsInRoot
        val novelTab = onNodeWithText("轻小说").fetchSemanticsNode().boundsInRoot
        val sort = onNodeWithContentDescription("排序方式").fetchSemanticsNode().boundsInRoot
        val filter = onNodeWithContentDescription("筛选状态").fetchSemanticsNode().boundsInRoot
        val direction = onNodeWithText("降序").fetchSemanticsNode().boundsInRoot

        assertEquals(24f, title.left, 1f)
        assertTrue(comicTab.left > title.right, "Expected tabs right of title, got title=$title, comicTab=$comicTab")
        assertTrue(novelTab.right < 320f, "Expected compact left-aligned tabs, got novelTab=$novelTab")
        assertEquals(title.center.y, comicTab.center.y, 4f)
        assertEquals(comicTab.center.y, novelTab.center.y, 4f)
        assertEquals(comicTab.center.y, sort.center.y, 4f)
        assertEquals(sort.center.y, filter.center.y, 4f)
        assertEquals(sort.center.y, direction.center.y, 4f)
        assertTrue(sort.left > novelTab.right, "Expected sort controls to sit right of tabs")
    }

    private fun ComposeUiTest.saveRender(name: String) {
        val pixels = onRoot().captureToImage().toPixelMap()
        val image = BufferedImage(pixels.width, pixels.height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) image.setRGB(x, y, pixels[x, y].toArgb())
        val file = File("build/reports/ui-audit/$name.png")
        file.parentFile.mkdirs()
        ImageIO.write(image, "png", file)
    }
}
