package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class ReaderSpreadInputUiTest {
    @Test fun keyboardFollowsDirectionAndDoesNotStealEditorOrModifiedInput() =
        runSkikoComposeUiTest(size = Size(600f, 400f)) {
            val focus = FocusRequester()
            val zoom = ReaderZoomState()
            var rtl by mutableStateOf(true)
            var blocked by mutableStateOf(false)
            var page = 0
            setContent {
                val text = rememberTextFieldState()
                Box(Modifier.fillMaxSize().testTag("reader").onSizeChanged(zoom::updateViewport)
                    .focusRequester(focus)
                    .readerSpreadKeyboard(true, blocked, rtl, zoom, {}, { page++ }, { page-- }).focusable()) {
                    BasicTextField(text, Modifier.testTag("editor"))
                }
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
            onNodeWithTag("reader").performKeyInput { pressKey(Key.DirectionLeft) }
            assertEquals(1, page)
            rtl = false
            waitForIdle()
            onNodeWithTag("reader").performKeyInput { pressKey(Key.DirectionRight) }
            assertEquals(2, page)
            onNodeWithTag("reader").performKeyInput {
                keyDown(Key.CtrlLeft); pressKey(Key.DirectionRight); keyUp(Key.CtrlLeft)
                keyDown(Key.AltLeft); pressKey(Key.PageDown); keyUp(Key.AltLeft)
                pressKey(Key.Equals)
            }
            assertEquals(2, page); assertTrue(zoom.zoomed)
            onNodeWithTag("reader").performKeyInput { pressKey(Key.DirectionRight) }
            assertEquals(2, page); assertTrue(zoom.offset.x < 0f)
            onNodeWithTag("reader").performKeyInput { pressKey(Key.Zero); pressKey(Key.PageDown) }
            assertEquals(1f, zoom.scale); assertEquals(3, page)
            blocked = true; waitForIdle()
            onNodeWithTag("reader").performKeyInput { pressKey(Key.PageDown) }
            assertEquals(3, page)
            blocked = false; waitForIdle()
            onNodeWithTag("editor").performClick().performTextInput("chapter 42")
            onNodeWithTag("editor").performKeyInput { pressKey(Key.Spacebar); pressKey(Key.DirectionLeft) }
            assertEquals(3, page)
        }

    @Test fun wheelZoomKeepsFocalPointAndPagingBurstSurvivesActiveSpreadChange() =
        runSkikoComposeUiTest(size = Size(400f, 400f)) {
            var zoom by mutableStateOf(ReaderZoomState())
            var pages = 0
            setContent {
                Box(Modifier.fillMaxSize().testTag("reader").onSizeChanged(zoom::updateViewport)
                    .readerSpreadWheel(zoom, true, {}, { pages++; zoom = ReaderZoomState() }, { pages-- }))
            }
            onNodeWithTag("reader").performMultiModalInput {
                key { keyDown(Key.CtrlLeft) }
                mouse { moveTo(Offset(300f, 100f)); scroll(-2f) }
                key { keyUp(Key.CtrlLeft) }
            }
            val scene = (Offset(300f, 100f) - zoom.viewportCenter() - zoom.offset) / zoom.scale
            assertEquals(READER_MAX_SCALE, zoom.scale, .01f, "Wheel zoom must respect the maximum scale with a 3x multiplier")
            assertEquals(100f, scene.x, 0.01f); assertEquals(-100f, scene.y, 0.01f)
            val before = zoom.offset
            onNodeWithTag("reader").performMouseInput { scroll(1f) }
            assertEquals(0, pages); assertTrue(zoom.offset != before)
            runOnIdle { zoom.reset() }
            onNodeWithTag("reader").performMouseInput { scroll(1f) }
            waitForIdle(); assertEquals(1, pages)
            onNodeWithTag("reader").performMouseInput { scroll(1f) }
            waitForIdle(); assertEquals(1, pages)
            onNodeWithTag("reader").performMouseInput { advanceEventTime(400); scroll(-1f) }
            waitForIdle(); assertEquals(0, pages)
        }

    @Test fun scrollableSpreadKeyboardScrollsTallPageWithArrowsAndSpaceBeforeTurningPage() =
        runSkikoComposeUiTest(size = Size(600f, 400f)) {
            val focus = FocusRequester()
            val zoom = ReaderZoomState()
            val pageScroll = ScrollState(0)
            var page = 0
            setContent {
                Box(
                    Modifier.fillMaxSize().testTag("reader").onSizeChanged(zoom::updateViewport)
                        .focusRequester(focus)
                        .readerSpreadKeyboard(
                            enabled = true,
                            blocked = false,
                            rtl = true,
                            zoom = zoom,
                            onInteraction = {},
                            onForward = { page++ },
                            onBackward = { page-- },
                            pageScroll = pageScroll,
                            animateScroll = true,
                        )
                        .focusable()
                ) {
                    Column(Modifier.fillMaxSize().verticalScroll(pageScroll)) {
                        Box(Modifier.fillMaxWidth().height(900.dp))
                    }
                }
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
            waitForIdle()
            assertTrue(pageScroll.maxValue > 0)

            onNodeWithTag("reader").performKeyInput { pressKey(Key.DirectionDown) }
            waitForIdle()
            val afterDown = pageScroll.value
            assertTrue(afterDown > 0); assertEquals(0, page)

            onNodeWithTag("reader").performKeyInput { pressKey(Key.DirectionUp) }
            waitForIdle()
            assertTrue(pageScroll.value < afterDown); assertEquals(0, page)

            onNodeWithTag("reader").performKeyInput { pressKey(Key.Spacebar) }
            waitForIdle()
            assertTrue(pageScroll.value > 0); assertEquals(0, page)

            while (pageScroll.canScrollForward) {
                onNodeWithTag("reader").performKeyInput { pressKey(Key.PageDown) }
                waitForIdle()
            }
            assertEquals(0, page)
            onNodeWithTag("reader").performKeyInput { pressKey(Key.PageDown) }
            waitForIdle(); assertEquals(1, page)

            onNodeWithTag("reader").performKeyInput { pressKey(Key.DirectionRight) }
            waitForIdle(); assertEquals(0, page, "RTL 右方向键应直接翻回上一页")

            while (pageScroll.canScrollBackward) {
                onNodeWithTag("reader").performKeyInput {
                    keyDown(Key.ShiftLeft); pressKey(Key.Spacebar); keyUp(Key.ShiftLeft)
                }
                waitForIdle()
            }
            assertEquals(0, page)
            onNodeWithTag("reader").performKeyInput { pressKey(Key.PageUp) }
            waitForIdle(); assertEquals(-1, page)

            onNodeWithTag("reader").performKeyInput { pressKey(Key.Equals) }
            waitForIdle(); assertTrue(zoom.zoomed)
            onNodeWithTag("reader").performKeyInput { pressKey(Key.DirectionDown) }
            waitForIdle(); assertTrue(pageScroll.value > 0, "放大后上下方向键仍应滚动长图")
        }

    @Test fun spreadWheelScrollsTallPageBeforeTurningPageAtBoundary() =
        runSkikoComposeUiTest(size = Size(400f, 400f)) {
            val zoom = ReaderZoomState()
            val pageScroll = ScrollState(0)
            var pages = 0
            setContent {
                Box(
                    Modifier.fillMaxSize().testTag("reader").onSizeChanged(zoom::updateViewport)
                        .readerSpreadWheel(
                            zoom = zoom,
                            enabled = true,
                            onInteraction = {},
                            onForward = { pages++ },
                            onBackward = { pages-- },
                            canScrollVertically = { deltaY ->
                                (deltaY > 0f && pageScroll.canScrollForward) || (deltaY < 0f && pageScroll.canScrollBackward)
                            },
                        )
                ) {
                    Column(Modifier.fillMaxSize().verticalScroll(pageScroll)) {
                        Box(Modifier.fillMaxWidth().height(900.dp))
                    }
                }
            }
            waitForIdle()
            onNodeWithTag("reader").performMouseInput { repeat(4) { scroll(1f) } }
            waitForIdle()
            assertTrue(pageScroll.value > 0)
            assertEquals(0, pages, "长图尚未滚到底前滚轮不应翻页")

            while (pageScroll.canScrollForward) {
                onNodeWithTag("reader").performMouseInput { scroll(3f) }
                waitForIdle()
            }
            assertEquals(0, pages, "刚滚到底部时应留出防误触间隔")

            onNodeWithTag("reader").performMouseInput { advanceEventTime(400); scroll(1f) }
            waitForIdle(); assertEquals(1, pages, "到底停顿后继续滚轮应翻页")
        }
}
