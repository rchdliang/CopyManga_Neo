package com.rchdliang.copymanga_neo.multiplatform.platform

import kotlinx.coroutines.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WindowsFileDialogCancellationTest {
    @Test fun cancellationBeforeTheWindowAppearsRetriesAndJoinsTheCloser() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val closed = CountDownLatch(1)
        val attempts = AtomicInteger()
        val picker = launch(Dispatchers.IO) {
            runCancellableWindowsDialog({
                if (attempts.incrementAndGet() == 2) closed.countDown()
            }) {
                entered.complete(Unit)
                check(closed.await(5, TimeUnit.SECONDS))
            }
        }
        withTimeout(5000) { entered.await(); picker.cancelAndJoin() }
        assertTrue(picker.isCancelled)
        assertTrue(attempts.get() >= 2)
        assertEquals("next", runCancellableWindowsDialog({ error("Unexpected cancellation") }) { "next" })
    }
}
