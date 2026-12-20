package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class DownloadSettingsUiTest {
    @Test
    fun presetsApplyImmediatelyWithoutChangingConcurrency() = runSkikoComposeUiTest(size = Size(360f, 800f)) {
        var state by mutableStateOf(SettingsUiState(isLoading = false))
        val limits = mutableListOf<Int>()
        setContent {
            MaterialTheme {
                SettingsPage(
                    state, destination = SettingsDestination.DOWNLOADS, onNavigateBack = {},
                    onImageConcurrencyChange = { state = state.copy(settings = state.settings.copy(comicImageConcurrency = it)) },
                    onDownloadLimitChange = {
                        limits.add(it)
                        state = state.copy(settings = state.settings.copy(comicDownloadLimitKiB = it))
                    }
                )
            }
        }
        onNodeWithContentDescription("图片并发数").performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(7f)) }
        val row = onNodeWithText("漫画下载总限速")
        for (label in listOf("0.5 MiB/s", "1 MiB/s", "5 MiB/s", "10 MiB/s", "不限速")) {
            row.performClick()
            onNodeWithText(label).performClick()
            onNode(isDialog()).assertDoesNotExist()
            row.assertTextContains(label)
        }
        runOnIdle {
            assertEquals(listOf(512, 1024, 5120, 10240, 0), limits)
            assertEquals(7, state.settings.comicImageConcurrency)
        }
    }

    @Test
    fun customLimitReopensWithSavedValueAndOnlyAppliesOnConfirmation() = runSkikoComposeUiTest(size = Size(360f, 800f)) {
        var state by mutableStateOf(SettingsUiState(isLoading = false))
        state = state.copy(settings = state.settings.copy(comicDownloadLimitKiB = 1025))
        val limits = mutableListOf<Int>()
        setContent {
            MaterialTheme {
                SettingsPage(state, destination = SettingsDestination.DOWNLOADS, onNavigateBack = {},
                    onDownloadLimitChange = {
                        limits.add(it)
                        state = state.copy(settings = state.settings.copy(comicDownloadLimitKiB = it))
                    })
            }
        }
        val row = onNodeWithText("漫画下载总限速")
        val input = onNode(hasSetTextAction())
        fun openCustom() {
            row.performClick()
            onNode(hasText("自定义") and isSelected()).performClick()
        }
        row.assertTextContains("1.001 MiB/s")
        openCustom()
        input.assertTextContains("1.001")
        input.performTextReplacement("2.25")
        onNodeWithText("取消").performClick()
        row.assertTextContains("1.001 MiB/s")
        openCustom()
        input.assertTextContains("1.001")
        input.performTextReplacement("0")
        onNodeWithText("保存").assertIsNotEnabled()
        input.performTextReplacement("2.25")
        onNodeWithText("保存").performClick()
        row.assertTextContains("2.25 MiB/s")
        openCustom()
        input.performTextClearance()
        input.performImeAction()
        row.assertTextContains("不限速")
        runOnIdle { assertEquals(listOf(2304, 0), limits) }
    }
}
