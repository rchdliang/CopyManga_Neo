package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Only the reader focus target owns shortcuts; descendant editors and modal controls do not. */
internal fun Modifier.readerSpreadKeyboard(
    enabled: Boolean, blocked: Boolean, rtl: Boolean, zoom: ReaderZoomState?,
    onInteraction: () -> Unit, onForward: () -> Unit, onBackward: () -> Unit,
    pageScroll: ScrollState? = null,
    animateScroll: Boolean = true
): Modifier = composed {
    var ownsFocus by remember { mutableStateOf(false) }
    val pressed = remember { mutableSetOf<Key>() }
    val currentPageScroll by rememberUpdatedState(pageScroll)
    val currentAnimateScroll by rememberUpdatedState(animateScroll)
    val scope = rememberCoroutineScope()
    val smallStepPx = with(LocalDensity.current) { 48.dp.toPx() }
    var viewportHeight by remember { mutableIntStateOf(0) }
    var scrollJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(enabled, blocked, pageScroll) {
        if (!enabled || blocked) pressed.clear()
        scrollJob?.cancel()
        scrollJob = null
    }
    fun scrollPage(forward: Boolean, fullPage: Boolean) {
        val scroll = currentPageScroll ?: return
        if (scrollJob?.isActive == true) return
        val distance = if (fullPage) {
            viewportHeight.takeIf { it > 0 }?.times(0.9f) ?: (smallStepPx * 8f)
        } else {
            smallStepPx
        }
        val delta = if (forward) distance else -distance
        scrollJob = scope.launch {
            if (currentAnimateScroll) scroll.animateScrollBy(delta) else scroll.scrollBy(delta)
        }
    }
    onFocusChanged { ownsFocus = it.isFocused; if (!ownsFocus) pressed.clear() }
        .onSizeChanged { viewportHeight = it.height }
        .onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyUp) return@onPreviewKeyEvent pressed.remove(event.key)
            if (!enabled || blocked || !ownsFocus || event.isAltPressed || event.isMetaPressed) return@onPreviewKeyEvent false
            val zoomKey = event.key in listOf(Key.Equals, Key.Plus, Key.Minus, Key.Zero)
            if (event.isCtrlPressed && !zoomKey) return@onPreviewKeyEvent false
            if (event.isShiftPressed && event.key !in listOf(Key.Equals, Key.Plus, Key.Spacebar)) return@onPreviewKeyEvent false
            val scrollablePage = currentPageScroll?.let { it.maxValue > 0 } == true
            val recognized = zoomKey || event.key in listOf(Key.DirectionLeft, Key.DirectionRight,
                Key.PageUp, Key.PageDown, Key.Spacebar) ||
                ((zoom?.zoomed == true || scrollablePage) && event.key in listOf(Key.DirectionUp, Key.DirectionDown))
            if (!recognized) return@onPreviewKeyEvent false
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            if (!pressed.add(event.key)) return@onPreviewKeyEvent true
            onInteraction()
            when (event.key) {
                Key.Zero -> zoom?.reset()
                Key.Equals, Key.Plus, Key.Minus -> zoom?.let {
                    it.stopFling(); it.transform(if (event.key == Key.Minus) 0.8f else 1.25f, it.viewportCenter(), Offset.Zero, 5f)
                }
                Key.PageDown -> if (scrollablePage && currentPageScroll?.canScrollForward == true) {
                    scrollPage(forward = true, fullPage = true)
                } else onForward()
                Key.PageUp -> if (scrollablePage && currentPageScroll?.canScrollBackward == true) {
                    scrollPage(forward = false, fullPage = true)
                } else onBackward()
                Key.Spacebar -> if (event.isShiftPressed) {
                    if (scrollablePage && currentPageScroll?.canScrollBackward == true) scrollPage(forward = false, fullPage = true) else onBackward()
                } else {
                    if (scrollablePage && currentPageScroll?.canScrollForward == true) scrollPage(forward = true, fullPage = true) else onForward()
                }
                Key.DirectionUp, Key.DirectionDown -> if (scrollablePage) {
                    scrollPage(forward = event.key == Key.DirectionDown, fullPage = false)
                } else if (zoom?.zoomed == true) {
                    zoom.stopFling()
                    zoom.pan(Offset(0f, if (event.key == Key.DirectionUp) 64f else -64f))
                }
                else -> if (zoom?.zoomed == true) {
                    zoom.stopFling()
                    zoom.pan(when (event.key) {
                        Key.DirectionLeft -> Offset(64f, 0f)
                        Key.DirectionRight -> Offset(-64f, 0f)
                        Key.DirectionUp -> Offset(0f, 64f)
                        else -> Offset(0f, -64f)
                    })
                } else when (event.key) {
                    Key.DirectionLeft -> if (rtl) onForward() else onBackward()
                    Key.DirectionRight -> if (rtl) onBackward() else onForward()
                    else -> return@onPreviewKeyEvent false
                }
            }
            true
        }
}

/** Accumulate small trackpad deltas; one page per deliberate wheel burst. */
internal fun Modifier.readerSpreadWheel(
    zoom: ReaderZoomState, enabled: Boolean, onInteraction: () -> Unit,
    onForward: () -> Unit, onBackward: () -> Unit, rtl: Boolean = false,
    canScrollVertically: (Float) -> Boolean = { false }
): Modifier = composed {
    val currentZoom by rememberUpdatedState(zoom)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentRtl by rememberUpdatedState(rtl)
    val interaction by rememberUpdatedState(onInteraction)
    val forward by rememberUpdatedState(onForward)
    val backward by rememberUpdatedState(onBackward)
    val canScroll by rememberUpdatedState(canScrollVertically)
    pointerInput(Unit) {
        var accumulated = 0f
        var lastEvent = 0L
        var lastPage: Long? = null
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (!currentEnabled || event.type != PointerEventType.Scroll || event.keyboardModifiers.isAltPressed || event.keyboardModifiers.isMetaPressed) continue
                val change = event.changes.firstOrNull { !it.isConsumed && it.scrollDelta != Offset.Zero } ?: continue
                val delta = change.scrollDelta
                if (!delta.x.isFinite() || !delta.y.isFinite()) continue
                val zoom = currentZoom
                interaction(); zoom.stopFling()
                if (event.keyboardModifiers.isCtrlPressed) {
                    zoom.transform(readerWheelZoomFactor(delta.y), change.position, Offset.Zero, READER_MAX_SCALE)
                } else if (abs(delta.y) >= abs(delta.x) && canScroll(delta.y)) {
                    accumulated = 0f
                    lastEvent = change.uptimeMillis
                    lastPage = change.uptimeMillis
                    continue
                } else if (zoom.zoomed) {
                    zoom.pan(Offset(-delta.x * 40f, -delta.y * 40f))
                } else {
                    if (change.uptimeMillis - lastEvent > 180) accumulated = 0f
                    accumulated += if (abs(delta.y) >= abs(delta.x)) delta.y else if (currentRtl) -delta.x else delta.x
                    if (abs(accumulated) >= 1f && (lastPage?.let { change.uptimeMillis - it >= 350 } ?: true)) {
                        if (accumulated > 0) forward() else backward()
                        accumulated = 0f; lastPage = change.uptimeMillis
                    }
                    lastEvent = change.uptimeMillis
                }
                event.changes.forEach { it.consume() }
            }
        }
    }
}
