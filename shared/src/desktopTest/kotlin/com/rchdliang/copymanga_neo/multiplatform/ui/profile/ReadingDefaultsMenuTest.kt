package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ReadingDefaultsMenuTest {
    @Test
    fun eachRowUpdatesItsOwnDefaultWithoutOpeningADialog() = runSkikoComposeUiTest(size = Size(412f, 800f)) {
        var state by mutableStateOf(SettingsUiState(isLoading = false))
        setContent {
            MaterialTheme {
                SettingsPage(
                    state, destination = SettingsDestination.READING, onNavigateBack = {},
                    onDirectionChange = { state = state.copy(readerDefaults = state.readerDefaults.copy(readingDirection = it)) },
                    onScaleChange = { state = state.copy(readerDefaults = state.readerDefaults.copy(pageScale = it)) },
                    onOrientationChange = { state = state.copy(readerDefaults = state.readerDefaults.copy(screenOrientation = it)) }
                )
            }
        }
        for ((row, option) in listOf("阅读方向" to "从左到右", "页面缩放" to "匹配宽度", "屏幕方向" to "横屏")) {
            onNodeWithText(row).performClick()
            onNode(isDialog()).assertDoesNotExist()
            onNodeWithText(option).performClick()
            onNode(hasText(row) and hasText(option)).assertExists()
            onNodeWithText(row).performClick()
            onNode(hasText(option) and isSelected()).assertExists()
            onNode(hasText(option) and isSelected()).performClick()
        }
        runOnIdle {
            assertEquals("LEFT_TO_RIGHT", state.readerDefaults.readingDirection)
            assertEquals("FIT_WIDTH", state.readerDefaults.pageScale)
            assertEquals("LANDSCAPE", state.readerDefaults.screenOrientation)
            state = state.copy(isSaving = true)
        }
        onNodeWithText("屏幕方向").assertIsNotEnabled()
    }
}
