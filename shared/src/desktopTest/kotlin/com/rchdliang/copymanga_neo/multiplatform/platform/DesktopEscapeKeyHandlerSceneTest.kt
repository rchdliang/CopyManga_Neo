package com.rchdliang.copymanga_neo.multiplatform.platform

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppAlertDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppDropdownMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ProvideWindowsWindowInput
import com.rchdliang.copymanga_neo.multiplatform.ui.components.WindowsTextClipboard
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import java.awt.event.MouseEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiBackDispatcher
import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiBackEvent
import kotlin.test.*

/** 覆盖窗口先观察、子控件处理、窗口兜底的真实 Compose 按键分发顺序。 */
@OptIn(ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class DesktopEscapeKeyHandlerSceneTest {
    @Test fun mouseBackDismissesOnlyTheUppermostInputOwner() {
        var dialog by mutableStateOf(true)
        var menu by mutableStateOf(false)
        var pageBacks = 0
        var confirmations = 0
        var menuPosition = Offset.Unspecified
        val scene = ImageComposeScene(640, 480) {
            val inherited = LocalClipboard.current
            val clipboard = remember { WindowsTextClipboard(inherited, { Result.success(null) }, {}, { 0 }, { false }, {}) }
            ProvideWindowsWindowInput(clipboard) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize().desktopMouseNavigation { pageBacks++ }, contentAlignment = Alignment.Center) {
                        if (dialog) AppAlertDialog(onDismissRequest = { dialog = false },
                            text = {
                                Box(Modifier.size(150.dp)) {
                                    AppDropdownMenu(menu, { menu = false }) {
                                        Text("菜单项", Modifier.onGloballyPositioned { menuPosition = it.boundsInWindow().center })
                                    }
                                }
                            }, confirmButton = { Text("确认", Modifier.clickable { confirmations++ }) })
                    }
                }
            }
        }
        var time = 0L
        fun settleLayers() {
            repeat(30) { time += 16_000_000; scene.render(time).close() }
        }
        fun click(button: PointerButton, position: Offset) {
            scene.sendPointerEvent(PointerEventType.Press, position, button = button)
            scene.sendPointerEvent(PointerEventType.Release, position, button = button)
            settleLayers()
        }
        try {
            settleLayers()
            menu = true
            settleLayers()
            assertTrue(menuPosition.isValid())
            click(PointerButton.Forward, menuPosition)
            assertTrue(menu)
            click(PointerButton.Back, menuPosition)
            assertFalse(menu)
            assertTrue(dialog)
            click(PointerButton.Back, Offset(320f, 240f))
            assertFalse(dialog)
            assertEquals(0, pageBacks)
            click(PointerButton.Back, Offset(320f, 240f))
            assertEquals(1, pageBacks)
            assertEquals(0, confirmations)
        } finally { scene.close() }
    }

    @Test fun sideButtonsOverClickableUseWindowBackAndNeverActivateTheChild() {
        val keys = DesktopEscapeKeyHandler()
        val back = UiBackDispatcher()
        var clicks = 0
        var pageBacks = 0
        var transient = true
        back.register { pageBacks++; true }
        back.register(enabled = { transient }, isTransient = { true }) { transient = false; true }
        val scene = ImageComposeScene(320, 480) {
            keys.WindowNavigationEffect()
            Box(Modifier.fillMaxSize().desktopMouseNavigation {
                keys.navigateBack(back::dispatchBack, back::dispatchTransientBack)
            }) {
                Box(Modifier.fillMaxSize().clickable { clicks++ })
            }
        }
        fun click(button: PointerButton) {
            val position = Offset(100f, 100f)
            scene.sendPointerEvent(PointerEventType.Press, position, button = button)
            scene.sendPointerEvent(PointerEventType.Release, position, button = button)
        }
        try {
            scene.settle()
            click(PointerButton.Primary)
            assertEquals(1, clicks)
            click(PointerButton.Forward)
            assertTrue(transient)
            click(PointerButton.Back)
            assertFalse(transient)
            assertEquals(0, pageBacks)
            click(PointerButton.Back)
            assertEquals(1, pageBacks)
            assertEquals(1, clicks)
        } finally { scene.close() }
    }

    @Test fun x11SideButtonsNavigateWithoutTreatingHorizontalWheelAsBack() {
        var backs = 0
        val listener = X11MouseNavigation { backs++ }
        val source = java.awt.Canvas()
        fun click(number: Int, consumed: Boolean) {
            for (id in listOf(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED)) {
                val event = object : MouseEvent(source, id, 0L, 0, 0, 0, 1, false) {
                    override fun getButton(): Int = number
                }
                if (id == MouseEvent.MOUSE_PRESSED) listener.mousePressed(event) else listener.mouseReleased(event)
                assertEquals(consumed, event.isConsumed)
            }
        }
        click(1, false)
        click(4, false)
        click(5, false)
        click(7, true)
        assertEquals(0, backs)
        click(6, true)
        assertEquals(1, backs)
    }

    @Test fun escapeClosesPopupThenTemporaryUiThenFullscreenThenNavigates() {
        val keys = DesktopEscapeKeyHandler()
        val back = UiBackDispatcher()
        var fullscreen = true
        var transient = true
        var canNavigate = true
        var backs = 0
        var exits = 0
        back.register(enabled = { canNavigate }) { backs++; true }
        back.register(enabled = { transient }, isTransient = { true }) { transient = false; true }
        var popup by mutableStateOf(true)
        val scene = ImageComposeScene(320, 480) {
            keys.WindowNavigationEffect()
            Box(Modifier.fillMaxSize()) {
                if (popup) Popup(onDismissRequest = { popup = false }, properties = PopupProperties(focusable = true)) {
                    Box(Modifier.fillMaxSize())
                }
            }
        }
        val exit = { if (fullscreen) { fullscreen = false; exits++; true } else false }
        try {
            scene.settle()
            scene.escape(keys, back, exit)
            scene.settle()
            assertFalse(popup); assertTrue(transient); assertTrue(fullscreen); assertEquals(0, backs)
            scene.escape(keys, back, exit)
            assertFalse(transient); assertTrue(fullscreen); assertEquals(0, backs)
            // 按住 Esc 只退出一次全屏，重复 KeyDown 和松开不能继续返回页面。
            repeat(4) {
                val event = KeyEvent(Key.Escape, KeyEventType.KeyDown)
                keys.observe(event)
                if (!scene.sendKeyEvent(event)) keys.handle(event, back::dispatchBack, back::dispatchTransientBack, exit)
            }
            assertFalse(fullscreen); assertEquals(1, exits); assertEquals(0, backs)
            val up = KeyEvent(Key.Escape, KeyEventType.KeyUp)
            keys.observe(up); if (!scene.sendKeyEvent(up)) keys.handle(up, back::dispatchBack, back::dispatchTransientBack, exit)
            scene.escape(keys, back, exit)
            assertEquals(1, backs)
            canNavigate = false
            scene.escape(keys, back, exit)
            assertEquals(1, backs); assertEquals(1, exits)
        } finally { scene.close() }
    }

    @Test fun escapeWorksWithoutFocusAndAfterFocusedContentIsRemoved() {
        val keys = DesktopEscapeKeyHandler()
        val back = UiBackDispatcher()
        var backs = 0
        back.register { backs++; true }
        var showFocusedChild by mutableStateOf(false)
        var clearFocus: () -> Unit = {}
        val scene = ImageComposeScene(320, 480) {
            val focusManager = LocalFocusManager.current
            SideEffect { clearFocus = { focusManager.clearFocus(force = true) } }
            Box(Modifier.fillMaxSize()) {
                if (showFocusedChild) {
                    val focus = remember { FocusRequester() }
                    Box(Modifier.fillMaxSize().focusRequester(focus).focusable())
                    LaunchedEffect(Unit) { focus.requestFocus() }
                }
            }
        }
        try {
            scene.settle()
            scene.escape(keys, back)
            assertEquals(1, backs, "没有焦点的页面也应响应 Esc")
            showFocusedChild = true
            scene.settle()
            scene.escape(keys, back)
            assertEquals(2, backs)
            clearFocus()
            scene.escape(keys, back)
            assertEquals(3, backs, "主动清除焦点不应禁用返回")
            showFocusedChild = false
            scene.settle()
            scene.escape(keys, back)
            assertEquals(4, backs, "上一页面的焦点节点移除后仍应返回")
        } finally {
            scene.close()
        }
    }

    @Test fun popupClosesBeforeNestedPageAndPageUsesTheSameHandlerAsGesture() {
        val keys = DesktopEscapeKeyHandler()
        val back = UiBackDispatcher()
        var parentBacks = 0
        var nestedBacks = 0
        var nested = true
        back.register { parentBacks++; true }
        back.register(enabled = { nested }) { nestedBacks++; nested = false; true }
        var popup by mutableStateOf(true)
        val scene = ImageComposeScene(320, 480) {
            keys.WindowNavigationEffect()
            Box(Modifier.fillMaxSize()) {
                if (popup) Popup(
                    onDismissRequest = { popup = false },
                    properties = PopupProperties(focusable = true)
                ) { Box(Modifier.fillMaxSize()) }
            }
        }
        try {
            scene.settle()
            scene.escape(keys, back)
            scene.settle()
            assertFalse(popup)
            assertEquals(0, nestedBacks, "关闭弹窗的 Esc 不应穿透到子页面")
            assertEquals(0, parentBacks)
            scene.escape(keys, back)
            assertEquals(1, nestedBacks)
            assertEquals(0, parentBacks)
            nested = true
            back.startGesture(UiBackEvent(0f, true))
            back.progressGesture(UiBackEvent(0.8f, true))
            back.commitGesture()
            assertEquals(2, nestedBacks, "Esc 和返回手势应选择同一个嵌套处理器")
            scene.escape(keys, back)
            assertEquals(1, parentBacks)
        } finally {
            scene.close()
        }
    }

    private fun ImageComposeScene.escape(keys: DesktopEscapeKeyHandler, back: UiBackDispatcher, exitFullscreen: () -> Boolean = { false }) {
        for (type in listOf(KeyEventType.KeyDown, KeyEventType.KeyUp)) {
            val event = KeyEvent(Key.Escape, type)
            keys.observe(event)
            if (!sendKeyEvent(event)) keys.handle(event, back::dispatchBack, back::dispatchTransientBack, exitFullscreen)
        }
    }

    private fun ImageComposeScene.settle() {
        repeat(8) { render(it * 16_000_000L).close() }
    }
}
