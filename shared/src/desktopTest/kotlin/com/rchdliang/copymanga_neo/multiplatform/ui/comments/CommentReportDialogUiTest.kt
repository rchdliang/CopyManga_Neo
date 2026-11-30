package com.rchdliang.copymanga_neo.multiplatform.ui.comments

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.rchdliang.copymanga_neo.domain.model.*
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class CommentReportDialogUiTest {
    @Test fun quoteAndServerChoicesKeepTheDraftAfterARejectedSubmission() = runSkikoComposeUiTest(size = Size(390f, 620f)) {
        val source = MangaComment("c", "读者", null, "需要核对的原文", "2026-11-30")
        var state by mutableStateOf(CommentsUiState(target = CommentTarget(CommentKind.COMIC, "book"), reportTarget = source,
            reportConfig = CommentReportConfig(listOf(CommentReportType(7, "垃圾广告"), CommentReportType(12, "其他问题")), "")))
        val submissions = mutableListOf<Pair<Int, String>>()
        setContent { MaterialTheme { CommentReportDialog(state, {}, {}, { type, reason ->
            submissions += type to reason
            state = state.copy(reportError = "提交失败")
        }) } }
        onNodeWithText(source.content).assertIsDisplayed()
        onNodeWithText("被举报的评论").assertDoesNotExist()
        onNodeWithText("提交举报").assertIsNotEnabled()
        onNodeWithText("其他问题").performClick().assertIsSelected()
        onNode(hasSetTextAction()).performTextInput("简短说明")
        onNodeWithText("提交举报").performClick()
        onNodeWithText("提交失败").assertExists()
        onNodeWithText("其他问题").assertIsSelected()
        onNode(hasSetTextAction()).assertTextContains("简短说明")
        runOnIdle { assertEquals(listOf(12 to "简短说明"), submissions) }
    }
}
