package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.rchdliang.copymanga_neo.domain.model.NovelReaderPreferences
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class NovelReaderSettingsDesignTest {
    @Test fun togglingModesPreservesTheSelectedLayoutAndUsesOneSwitch() = runSkikoComposeUiTest(size = Size(412f, 860f)) {
        var settings by mutableStateOf(NovelReaderPreferences())
        val volume = previewNovelVolume()
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme { Column(Modifier.fillMaxSize()) {
                    NovelReaderSettings(settings, volume, 2) { settings = it }
                } }
            }
        }
        onNodeWithTag("sample-text").assertTextContains("清晨", substring = true)
        onNodeWithTag("slider-字号").performSemanticsAction(SemanticsActions.SetProgress) { it(22f) }
        onNodeWithText("22 sp").assertExists()
        onNodeWithText("阅读").performClick()
        val mode = onNodeWithTag("row-mode")
        val layout = onNodeWithTag("row-layout").assertIsNotEnabled()
        mode.performClick()
        onNodeWithTag("choice-mode-左右翻页").performClick()
        layout.assertIsEnabled().performClick()
        onNodeWithTag("choice-layout-双页").performClick()
        mode.performClick()
        onNodeWithTag("choice-mode-上下滚动").performClick()
        layout.assertIsNotEnabled()
        onNodeWithTag("screen-on").assertIsOn().performClick().assertIsOff()
        runOnIdle {
            assertEquals("DOUBLE", settings.columns)
            assertEquals("SCROLL", settings.mode)
            assertEquals(22f, settings.fontSize)
        }
    }
}
