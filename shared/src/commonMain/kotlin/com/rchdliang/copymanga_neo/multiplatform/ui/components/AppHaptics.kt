package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import com.rchdliang.copymanga_neo.domain.model.HapticSettings
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

internal val LocalAppHaptics = staticCompositionLocalOf { AppHaptics(null, HapticSettings(enabled = false)) }

internal class AppHaptics(private val device: HapticFeedback?, private val options: HapticSettings) : HapticFeedback {
    private fun emit(enabled: Boolean, type: HapticFeedbackType) {
        if (options.enabled && enabled) device?.performHapticFeedback(type)
    }

    // combinedClickable 自带长按反馈，统一过滤，避免再发一次。
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        val allowed = when (hapticFeedbackType) {
            HapticFeedbackType.LongPress -> options.longPress
            HapticFeedbackType.SegmentFrequentTick -> options.slider
            HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOff -> options.buttons
            else -> true
        }
        emit(allowed, hapticFeedbackType)
    }

    val watchBoundary get() = options.enabled && options.boundary
    fun boundary() = emit(options.boundary, HapticFeedbackType.GestureThresholdActivate)
    fun comicPage() = emit(options.comicPage, HapticFeedbackType.SegmentTick)
    fun novelPage() = emit(options.novelPage, HapticFeedbackType.SegmentTick)
    fun tab() = emit(options.tabs, HapticFeedbackType.SegmentTick)
    fun route() = emit(options.routes, HapticFeedbackType.GestureEnd)
    fun loading() = emit(options.loading, HapticFeedbackType.GestureEnd)
    fun button() = emit(options.buttons, HapticFeedbackType.VirtualKey)
    fun toggle(checked: Boolean) = emit(options.buttons, if (checked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
}

@Composable
internal fun buttonAction(action: () -> Unit): () -> Unit {
    val feedback = LocalAppHaptics.current
    return { feedback.button(); action() }
}

@Composable
internal fun loadingAction(action: () -> Unit): () -> Unit {
    val feedback = LocalAppHaptics.current
    return { feedback.loading(); action() }
}

// 只观察实际滚动增量，不消费事件。惯性滚动延续本次手势，初始布局和恢复位置不触发。
@Composable
internal fun Modifier.bottomHaptics(state: ScrollableState, reverse: Boolean): Modifier {
    val feedback = LocalAppHaptics.current
    if (!feedback.watchBoundary) return this
    return nestedScroll(remember(state, reverse, feedback) {
        object : NestedScrollConnection {
            var touched = false
            var reported = false

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val delta = if (reverse) consumed.y + available.y else -(consumed.y + available.y)
                if (delta == 0f) return Offset.Zero
                if (source == NestedScrollSource.UserInput) touched = true
                if (state.canScrollForward) reported = false
                else if (touched && !reported && delta > 0f && state.canScrollBackward && state.isScrollInProgress) {
                    feedback.boundary()
                    reported = true
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                touched = false
                reported = false
                return Velocity.Zero
            }
        }
    })
}

// 漫画和正文的程序定位（恢复、排版、进度条、自动阅读）不产生手动翻页反馈。
@Composable
internal fun ReaderSwipeHaptics(pager: PagerState, onTurn: () -> Unit) {
    val turn by rememberUpdatedState(onTurn)
    val feedback = LocalAppHaptics.current
    LaunchedEffect(pager, feedback) {
        var start: Int? = null
        pager.interactionSource.interactions.collectLatest { event ->
            when (event) {
                is DragInteraction.Start -> start = pager.settledPage
                is DragInteraction.Cancel -> start = null
                is DragInteraction.Stop -> {
                    val from = start ?: return@collectLatest
                    start = null
                    withFrameNanos { }
                    snapshotFlow { pager.isScrollInProgress }.first { !it }
                    if (pager.settledPage != from) turn()
                }
            }
        }
    }
}

@Composable
internal fun PagerChangeHaptics(pager: PagerState, onChange: () -> Unit = LocalAppHaptics.current::tab) {
    val changed by rememberUpdatedState(onChange)
    LaunchedEffect(pager) {
        var previous = pager.settledPage
        snapshotFlow { pager.settledPage }.collect {
            if (it != previous) changed()
            previous = it
        }
    }
}

@Composable
internal fun NavigationHaptics(entry: String?, tab: Any? = null) {
    val feedback = LocalAppHaptics.current
    var previousEntry by remember { mutableStateOf<String?>(null) }
    var previousTab by remember { mutableStateOf<Any?>(null) }
    SideEffect {
        if (entry != null && previousEntry != null) {
            if (previousEntry != entry) feedback.route()
            else if (previousTab != tab) feedback.tab()
        }
        previousEntry = entry
        previousTab = tab
    }
}
