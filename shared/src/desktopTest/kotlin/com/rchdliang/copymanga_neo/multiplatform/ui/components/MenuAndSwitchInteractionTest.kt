package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.rchdliang.copymanga_neo.domain.reading.NovelSearchScope
import com.rchdliang.copymanga_neo.domain.model.MangaComment
import com.rchdliang.copymanga_neo.multiplatform.ui.comments.CommentCard
import com.rchdliang.copymanga_neo.multiplatform.ui.comments.CommentMoment
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.NovelReaderSearchPanel
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.NovelReaderSearchUiState
import com.rchdliang.copymanga_neo.multiplatform.ui.profile.AboutPage
import com.rchdliang.copymanga_neo.multiplatform.ui.profile.AboutUiState
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class MenuAndSwitchInteractionTest {
    @Test fun longPressUsesTheExactCommentOrReplyAndItsDeletePermission() =
        runSkikoComposeUiTest(size = Size(412f, 740f)) {
            val parent = MangaComment("p", "甲", null, "作品评论", "")
            val reply = MangaComment("r", "乙", null, "独立回复", "")
            val reports = mutableListOf<String>()
            val deletes = mutableListOf<String>()
            val now = CommentMoment.now()
            setContent {
                MaterialTheme { CommentCard(parent, now, previews = listOf(reply), onShowReplies = {},
                    canDelete = { it.id == reply.id }, onDelete = { deletes += it.id }, onReport = { reports += it.id }) }
            }
            val longClick = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
            onNode(hasText("作品评论") and longClick).performSemanticsAction(SemanticsActions.OnLongClick)
            onNodeWithText("删除").assertDoesNotExist()
            onNodeWithText("举报").performClick()
            onNode(hasText("独立回复", substring = true) and longClick).performSemanticsAction(SemanticsActions.OnLongClick)
            onNodeWithText("删除").performClick()
            runOnIdle { assertEquals(listOf(parent.id), reports); assertEquals(listOf(reply.id), deletes) }
        }

    @Test fun wholeBookScopeChecksTheCacheBeforeRequestingConfirmation() = runSkikoComposeUiTest(size = Size(400f, 700f)) {
        val calls = mutableListOf<NovelSearchScope>()
        var complete = false
        var state by mutableStateOf(NovelReaderSearchUiState(query = "正文"))
        setContent {
            MaterialTheme {
                NovelReaderSearchPanel(state, { query, scope ->
                    calls += scope
                    state = state.copy(query = query, scope = scope)
                }, {}, {}, {}, isBookTextCached = { complete })
            }
        }
        fun chooseBook() {
            onNodeWithText("本卷").performClick()
            onNode(hasText("全书") and isSelectable()).performClick()
        }
        chooseBook()
        onNodeWithText("将把全书的文本下载到本地，是否继续？").assertExists()
        onNodeWithText("取消").performClick()
        runOnIdle { assertEquals(emptyList(), calls) }
        chooseBook()
        onNodeWithText("下载").performClick()
        onNodeWithText("全书").performClick()
        onNode(hasText("本卷") and isSelectable()).performClick()
        runOnIdle { complete = true }
        chooseBook()
        onNodeWithText("将把全书的文本下载到本地，是否继续？").assertDoesNotExist()
        runOnIdle { assertEquals(listOf(NovelSearchScope.BOOK, NovelSearchScope.VOLUME, NovelSearchScope.BOOK), calls) }
    }

    @Test fun novelSearchDebouncesEditsAndCapsTheCountPill() = runSkikoComposeUiTest(size = Size(400f, 700f)) {
        val calls = mutableListOf<String>()
        var state by mutableStateOf(NovelReaderSearchUiState())
        setContent {
            MaterialTheme {
                NovelReaderSearchPanel(state, { query, scope ->
                    calls += query
                    state = state.copy(query = query, scope = scope,
                        progress = state.progress.copy(totalHits = 500, complete = true))
                }, {}, {}, {})
            }
        }
        mainClock.autoAdvance = false
        onNode(hasSetTextAction()).performTextReplacement("八")
        mainClock.advanceTimeBy(200)
        onNode(hasSetTextAction()).performTextReplacement("八奈见")
        mainClock.advanceTimeBy(200)
        runOnIdle { assertEquals(emptyList(), calls) }
        mainClock.advanceTimeBy(400)
        runOnIdle { assertEquals(listOf("八奈见"), calls) }
        onNodeWithText("500").assertExists()
        runOnIdle { state = state.copy(progress = state.progress.copy(totalHits = 501)) }
        mainClock.advanceTimeByFrame()
        onNodeWithText("500+").assertExists()
    }

    @Test fun autoUpdateHasOneSwitchAndOneCallbackEvenWhenClickingItsTrailingEdge() =
        runSkikoComposeUiTest(size = Size(412f, 860f)) {
            var checked by mutableStateOf(true)
            var enabled by mutableStateOf(true)
            var checking by mutableStateOf(false)
            var checks = 0
            val calls = mutableListOf<Boolean>()
            setContent {
                MaterialTheme { AboutPage(state = AboutUiState(checking = checking),
                    onCheckUpdate = { checking = true; checks++ }, autoCheckUpdates = checked, autoCheckEnabled = enabled,
                    onAutoCheckUpdatesChange = { checked = it; calls += it }) }
            }
            val switch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch) and hasClickAction()
            onAllNodes(switch, useUnmergedTree = true).assertCountEquals(1)
            val row = onNode(hasText("自动检查更新") and switch).assertIsOn()
            row.performTouchInput { click(percentOffset(.9f, .5f)) }
            val refresh = onNodeWithContentDescription("检查更新")
            refresh.performTouchInput { click() }
            refresh.assertIsNotEnabled()
            row.assertIsOff().performClick().assertIsOn()
            runOnIdle {
                assertEquals(1, checks)
                assertEquals(listOf(false, true), calls)
                enabled = false
                checking = false
            }
            row.assertIsNotEnabled()
            refresh.assertIsEnabled()
        }

    @Test fun batchCommandsKeepRangeEligibilityAndSupportKeyboardAcrossGroups() =
        runSkikoComposeUiTest(size = Size(412f, 760f)) {
            var between by mutableStateOf(false)
            val calls = mutableListOf<String>()
            setContent { MaterialTheme {
                DownloadSelectionTopBar(selectedCount = if (between) 2 else 1, canSelectBetween = between,
                    onExit = {}, onSelectAll = {}, onInvertSelection = {}, onSelectToLatest = {},
                    onUnselectToLatest = { calls += "取消到最新" }, onSelectToFirst = {},
                    onUnselectToFirst = {}, onSelectBetween = { calls += "区间" }, onUnselectBetween = {},
                    onClearSelection = {}, unitLabel = "卷")
            } }
            onNodeWithContentDescription("更多").performClick()
            onNodeWithText("选择两端之间").assertIsNotEnabled()
            onNodeWithText("取消区间选择").assertIsNotEnabled()
            onNodeWithText("选中本卷到最新").performKeyInput {
                pressKey(Key.DirectionDown)
                pressKey(Key.DirectionDown)
                pressKey(Key.Enter)
            }
            onNodeWithText("取消选中本卷到最新").assertDoesNotExist()
            runOnIdle { assertEquals(listOf("取消到最新"), calls); between = true }
            onNodeWithContentDescription("更多").performClick()
            onNodeWithText("选择两端之间").assertIsEnabled().performClick()
            runOnIdle { assertEquals(listOf("取消到最新", "区间"), calls) }
        }
}
