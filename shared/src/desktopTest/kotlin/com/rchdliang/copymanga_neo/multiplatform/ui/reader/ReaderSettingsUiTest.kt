package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.rchdliang.copymanga_neo.domain.model.ReaderToolsSettings
import kotlin.test.*

/** 仅验证生产设置控件；不把桌面 UI 测试当成 Android GPU 验收。 */
@OptIn(ExperimentalTestApi::class)
class ReaderSettingsUiTest {
    @Composable private fun Settings(onDismiss: () -> Unit = {}) {
        var tools by remember { mutableStateOf(ReaderToolsSettings()) }
        var layout by remember { mutableStateOf("AUTO") }
        var firstPageSingle by remember { mutableStateOf(true) }
        MaterialTheme {
            ReaderSettingsDialog(ReadingDirection.RIGHT_TO_LEFT, PageScale.FIT_SCREEN,
                ScreenOrientationSetting.SYSTEM_DEFAULT, {}, {}, {}, onDismiss,
                onResetPreferences = { layout = "SINGLE" },
                leadingSettings = { ReaderSpreadOptions(tools, { tools = it(tools) }, "chapter", 2, 20, true, false, layout, { layout = it }) },
                qualitySettings = {
                    ReaderQualitySection {
                        ReaderSharpnessOptions(tools.sharpness, tools.sharpnessRestore, { tools = tools.copy(sharpness = 0f) }) {
                            tools = tools.copy(sharpness = it)
                        }
                    }
                    ReaderQualitySection { ReaderRestoreControls(tools.restoreSelection(), null, emptyList(),
                        { tools = tools.withRestoreMode(it) }, { tools = tools.withRestoreLevel(it) }) }
                },
                turnSettings = { ReaderToolsOptions(tools, { tools = it(tools) }) },
                loadingSettings = { ReaderLoadingOptions(tools, { tools = it(tools) }) },
                pairingSettings = {
                    ReaderPairingOption(tools, { tools = it(tools) }, "chapter", 2, 20,
                        { firstPageSingle }, { firstPageSingle = it })
                },
                helpSettings = { ReaderOperationHelp() })
        }
    }

    @Test fun backReturnsFromQualityBeforeClosingDialog() = runSkikoComposeUiTest(size = Size(520f, 900f)) {
        var open by mutableStateOf(true)
        setContent { if (open) Settings { open = false } }
        onNodeWithText("画质增强").performClick()
        onNodeWithTag("reader-restore-SOFT").performScrollTo().performClick().assertIsOn()
        onNodeWithText("返回").performClick()
        onNodeWithText("阅读设置").assertExists()
        onNodeWithText("完成").performClick()
        onNodeWithText("阅读设置").assertDoesNotExist()
    }

    @Test fun settingsSeparateGroupsAndTurningIntervalSharesTheSwitchRowLayout() = runSkikoComposeUiTest(size = Size(412f, 860f)) {
        setContent { Settings() }
        val turns = onNode(hasText("翻页设置") and hasClickAction())
        val quality = onNode(hasText("画质增强") and hasClickAction())
        assertEquals(2.dp, quality.getUnclippedBoundsInRoot().top - turns.getUnclippedBoundsInRoot().bottom)
        val loading = onNode(hasText("图片加载") and hasClickAction()).getUnclippedBoundsInRoot()
        val pairing = onNode(hasText("本章配页") and hasClickAction()).getUnclippedBoundsInRoot()
        assertEquals(10.dp, pairing.top - loading.bottom)
        turns.performClick()
        val comments = onNodeWithTag("reader-setting-章末评论区").assertIsOn().performClick().assertIsOff().getUnclippedBoundsInRoot()
        onNodeWithText("从阅读工具栏启动", substring = true).assertDoesNotExist()
        val interval = onNodeWithTag("reader-menu-自动阅读间隔")
        val intervalBounds = interval.getUnclippedBoundsInRoot()
        assertEquals(comments.bottom - comments.top, intervalBounds.bottom - intervalBounds.top)
        assertEquals(comments.left, intervalBounds.left)
        assertEquals(comments.right, intervalBounds.right)
        assertEquals(2.dp, intervalBounds.top - comments.bottom)
        val centerX = interval.fetchSemanticsNode().boundsInWindow.center.x
        interval.performClick()
        val option = onNodeWithTag("reader-option-自动阅读间隔-12 秒")
        val current = onNodeWithTag("reader-option-自动阅读间隔-8 秒")
        current.assertIsSelected().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton))
        option.assertIsNotSelected()
        assertTrue(option.fetchSemanticsNode().boundsInWindow.center.x > centerX)
        option.performClick()
        option.assertDoesNotExist()
        onNodeWithText("12 秒").assertIsDisplayed()
        interval.performClick()
        option.assertIsSelected()
        current.assertIsNotSelected()
    }

    @Test fun intervalMenuShowsASavedDurationBetweenPresets() = runSkikoComposeUiTest(size = Size(412f, 650f)) {
        var tools by mutableStateOf(ReaderToolsSettings(autoIntervalSeconds = 7))
        setContent { MaterialTheme { androidx.compose.foundation.layout.Column {
            ReaderToolsOptions(tools) { transform -> tools = transform(tools) }
        } } }
        val trigger = onNodeWithTag("reader-menu-自动阅读间隔")
        trigger.performClick()
        onNodeWithTag("reader-option-自动阅读间隔-7 秒").assertIsSelected()
        onNodeWithTag("reader-option-自动阅读间隔-8 秒").assertIsNotSelected().performClick()
        assertEquals(8, tools.autoIntervalSeconds)
        trigger.performClick()
        onNodeWithTag("reader-option-自动阅读间隔-8 秒").assertIsSelected()
        onNodeWithTag("reader-option-自动阅读间隔-7 秒").assertDoesNotExist()
    }

    @Test fun sharpnessUsesFivePercentSteps() = runSkikoComposeUiTest(size = Size(520f, 900f)) {
        setContent { Settings() }
        onNodeWithText("画质增强").performClick()
        onNodeWithTag("reader-sharpen-switch").performScrollTo().performClick()
        val slider = onNodeWithTag("reader-sharpen-strength").performScrollTo()
        assertEquals(19, slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].steps)
        slider.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(.5f)) }
        onNodeWithText("强度 50%").assertExists()
        onNodeWithText("恢复默认").performClick()
        onNodeWithTag("reader-sharpen-switch").assertIsOff()
    }

    @Test fun narrowSettingsAndPairingRejectInvalidInput() = runSkikoComposeUiTest(size = Size(390f, 760f)) {
        setContent { Settings() }
        onNodeWithText("显示设置").performClick()
        onNodeWithTag("reader-menu-页面布局").performClick()
        onNodeWithTag("reader-option-页面布局-双页").performClick()
        onNodeWithText("双页").assertExists()
        onNodeWithTag("reader-setting-每章首张单页").assertDoesNotExist()
        onNodeWithText("返回").performClick()
        onNodeWithText("本章配页").performScrollTo().performClick()
        onNodeWithTag("reader-setting-每章首张单页").assertIsOn().performClick().assertIsOff()
        onNodeWithText("当前原图", substring = true).assertDoesNotExist()
        onNodeWithText("起始页").performTextReplacement("0")
        onNodeWithText("请输入 1–19 的页码").assertDoesNotExist()
        onNode(hasSetTextAction()).assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, "请输入 1–19 的页码"))
        onNodeWithText("应用").assertIsNotEnabled()
        onNodeWithText("起始页").performTextReplacement("3")
        onNodeWithText("应用").performClick()
        onNodeWithText("本章配页").performScrollTo().performClick()
        onNodeWithText("应用").assertIsNotEnabled()
        onNodeWithText("此处已调整").assertDoesNotExist()
        onNode(hasSetTextAction()).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "此处已调整"))
        onNodeWithText("起始页").performTextReplacement("5")
        onNodeWithText("应用").performClick()
        onNodeWithText("本章配页").performScrollTo().performClick()
        onNodeWithText("移除").assertDoesNotExist()
        onNodeWithContentDescription("移除从第 3 页起的配页调整").performScrollTo().assertHasClickAction().performClick()
        onNodeWithText("本章配页").performScrollTo().performClick()
        onNodeWithText("从第 3 页起").assertDoesNotExist()
        onNodeWithText("从第 5 页起").performScrollTo().assertIsDisplayed()
    }

    @Test fun levelsAreIndependentAndOffDisablesSlider() = runSkikoComposeUiTest(size = Size(520f, 900f)) {
        setContent { Settings() }
        onNodeWithText("画质增强").performClick()
        val slider = onNodeWithTag("reader-restore-level").performScrollTo()
        slider.assertIsNotEnabled()
        onNodeWithTag("reader-restore-RESTORE").performScrollTo().performClick().assertIsOn()
        slider.performScrollTo().assertIsEnabled()
        assertEquals(3, slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].steps)
        assertEquals(1f, slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current)
        slider.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(4f)) }
        onNodeWithTag("reader-restore-SOFT").performScrollTo().performClick()
        assertEquals(1f, slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current)
        slider.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(0f)) }
        onNodeWithTag("reader-restore-RESTORE").performScrollTo().performClick()
        assertEquals(4f, slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current)
        onNodeWithTag("reader-restore-OFF").performClick()
        slider.assertIsNotEnabled()
        onNodeWithText("对比原图、锐化与修复").assertDoesNotExist()
    }
}
