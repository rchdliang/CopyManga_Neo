package com.rchdliang.copymanga_neo.multiplatform.app

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.rchdliang.copymanga_neo.data.local.portable.UnknownDocumentFields
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class StartupSurfaceTest {
    @Test fun unknownFieldsRequireConfirmationAndRetryAfterCleanup() = runSkikoComposeUiTest(size = Size(400f, 720f)) {
        var clears = 0
        var retries = 0
        val issue = UnknownDocumentFields("app-settings.json", listOf("$.app.old")) { clears++ }
        setContent { StartupSurface("启动失败", issue) { retries++ } }
        onNodeWithText("app-settings.json", substring = true).assertIsDisplayed()
        onNodeWithText("$.app.old").assertIsDisplayed()
        onNodeWithText("清除未知字段").performClick()
        onNodeWithText("取消").performClick()
        runOnIdle { assertEquals(0, clears); assertEquals(0, retries) }
        onNodeWithText("清除未知字段").performClick()
        onNodeWithText("确认清除并重试").performClick()
        waitUntil(timeoutMillis = 5_000) { retries == 1 }
        runOnIdle { assertEquals(1, clears) }
    }
}
