package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.stopScroll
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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Velocity
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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
            else -> false
        }
        emit(allowed, hapticFeedbackType)
    }

    val watchBoundary get() = options.enabled && options.boundary
    fun boundary() = emit(options.boundary, HapticFeedbackType.GestureThresholdActivate)
    fun comicPage() = emit(options.comicPage, HapticFeedbackType.SegmentTick)
    fun novelPage() = emit(options.novelPage, HapticFeedbackType.SegmentTick)
    fun tab() = emit(options.tabs, HapticFeedbackType.SegmentTick)
    fun route() = emit(options.routes, HapticFeedbackType.SegmentTick)
    fun loading() = emit(options.loading, HapticFeedbackType.SegmentFrequentTick)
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

private class PagerTabTracker {
    var swipeFrom: Int? = null
    var dragging = false
    var clickJob: Job? = null
    var clickedPage = 0

    fun checkSwipe(page: Int, onChange: () -> Unit) {
        val from = swipeFrom ?: return
        if (page == from) return
        // 首次跨页立即反馈。回拖、再次跨线和松手后的惯性属于同一次手势。
        swipeFrom = null
        onChange()
    }
}

@Composable
private fun PagerTabSwipeHaptics(pager: PagerState, tracker: PagerTabTracker, onChange: () -> Unit) {
    val changed by rememberUpdatedState(onChange)
    LaunchedEffect(pager, tracker) {
        launch {
            snapshotFlow { pager.currentPage }.collect { tracker.checkSwipe(it, changed) }
        }
        pager.interactionSource.interactions.collectLatest { event ->
            when (event) {
                is DragInteraction.Start -> {
                    tracker.clickJob?.cancel()
                    tracker.dragging = true
                    tracker.swipeFrom = pager.settledPage
                    tracker.checkSwipe(pager.currentPage, changed)
                }
                is DragInteraction.Cancel -> {
                    tracker.dragging = false
                    tracker.swipeFrom = null
                }
                is DragInteraction.Stop -> {
                    tracker.dragging = false
                    withFrameNanos { }
                    snapshotFlow { pager.isScrollInProgress }.first { !it }
                    tracker.checkSwipe(pager.settledPage, changed)
                    tracker.swipeFrom = null
                }
            }
        }
    }
}

@Composable
internal fun rememberPagerSelection(
    pager: PagerState,
    animated: Boolean = true,
    immediate: Boolean = true,
    onChange: () -> Unit = LocalAppHaptics.current::tab
): (Int) -> Unit {
    val tracker = remember(pager, immediate) { PagerTabTracker() }
    if (immediate) PagerTabSwipeHaptics(pager, tracker, onChange)
    else ReaderSwipeHaptics(pager, onChange)
    val changed by rememberUpdatedState(onChange)
    val scope = rememberCoroutineScope()
    // 只有点击和拖动触发反馈，恢复与状态同步直接调用 pager。
    return remember(pager, animated, immediate, tracker, scope) {
        select@{ target ->
            if (pager.pageCount == 0) return@select
            val safe = target.coerceIn(0, pager.pageCount - 1)
            if (immediate) {
                // 首帧前 targetPage 可能尚未更新，拖动时它也只是预测值。
                val pending = tracker.clickJob?.isActive == true
                if (pending && safe == tracker.clickedPage) return@select
                val previous = if (pending) tracker.clickedPage else pager.currentPage
                tracker.swipeFrom = null
                tracker.clickJob?.cancel()
                tracker.clickedPage = safe
                if (safe != previous) changed()
            }
            tracker.clickJob = scope.launch {
                // 手指尚未松开时，普通优先级的程序滚动会被拖动拒绝。
                if (tracker.dragging) pager.stopScroll(MutatePriority.PreventUserInput)
                val from = pager.settledPage
                if (animated) pager.animateScrollToPage(safe) else pager.scrollToPage(safe)
                if (!immediate && from != safe && pager.settledPage == safe) changed()
            }
        }
    }
}

internal class SliderTicks(private val feedback: HapticFeedback, private val clock: TimeSource = TimeSource.Monotonic) {
    private var lastTick: TimeMark? = null
    private var lastStep: Int? = null

    fun move(previous: Int, next: Int) {
        val from = lastStep ?: previous
        lastStep = next
        if (from == next || lastTick?.let { it.elapsedNow() < 40.milliseconds } == true) return
        lastTick = clock.markNow()
        feedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }

    fun finish() {
        lastTick = null
        lastStep = null
    }
}

@Composable
internal fun rememberSliderTicks(): SliderTicks {
    val feedback = LocalHapticFeedback.current
    return remember(feedback) { SliderTicks(feedback) }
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
