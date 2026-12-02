package com.rchdliang.copymanga_neo.desktop

import com.rchdliang.copymanga_neo.multiplatform.platform.DesktopTaskbarPresentation
import com.rchdliang.copymanga_neo.multiplatform.platform.DesktopTransferNotice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.awt.Taskbar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowsTransferFeedbackTest {
    @Test fun toastCenterRetriesFailedInitializationAndBalancesOverlappingWindows() {
        var attempts = 0
        var registered = 0
        var cleaned = 0
        val center = WindowsTransferToastCenter({ ++attempts > 1 }, { registered++ }, { registered-- }, { cleaned++ })
        val first = WindowsTransferToasts({}, {})
        val second = WindowsTransferToasts({}, {})
        assertFalse(center.attach(first))
        assertTrue(center.attach(first))
        assertTrue(center.attach(first))
        assertTrue(center.attach(second))
        assertEquals(2, registered)
        center.detach(first)
        assertEquals(0, cleaned)
        center.detach(second)
        assertEquals(1, cleaned)
        assertTrue(center.attach(first))
        assertEquals(3, attempts)
        center.detach(first)
        assertEquals(0, registered)
    }

    @Test fun recoveredToastIsSubmittedOnceAndStillOpensDownloads() = runBlocking {
        var attempts = 0
        val center = WindowsTransferToastCenter({ ++attempts > 1 }, {}, {}, {})
        val submitted = mutableListOf<Pair<String, String>>()
        var activations = 0
        val toasts = WindowsTransferToasts({ activations++ }, { error(it) }, center) { _, tag, group, done ->
            submitted += tag to group
            done(null)
        }
        try {
            toasts.send(DesktopTransferNotice("下载完成", "测试"))
            assertEquals(2, attempts)
            val (tag, group) = submitted.single()
            toasts.onActivated(tag, "other", "", emptyMap())
            toasts.onActivated(tag, group, "", emptyMap())
            assertEquals(1, activations)
        } finally { toasts.close() }
    }

    @Test fun taskbarRetriesTheLatestStateAfterNativeFailure() = runBlocking {
        val states = MutableStateFlow(DesktopTaskbarPresentation(Taskbar.State.NORMAL, 5))
        val firstFailure = CompletableDeferred<Unit>()
        val recovered = CompletableDeferred<Unit>()
        val applied = mutableListOf<Int>()
        var warnings = 0
        val collector = launch {
            collectTaskbarUpdates(states, { state ->
                applied += state.percent
                when (applied.size) {
                    1 -> false
                    2 -> error("native failure")
                    else -> { recovered.complete(Unit); true }
                }
            }) { warnings++; firstFailure.complete(Unit) }
        }
        try {
            withTimeout(5000) {
                firstFailure.await()
                states.value = DesktopTaskbarPresentation(Taskbar.State.NORMAL, 80)
                recovered.await()
            }
            assertEquals(listOf(5, 80, 80), applied)
            assertEquals(1, warnings)
        } finally { collector.cancel() }
    }
}
