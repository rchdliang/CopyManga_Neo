package com.rchdliang.copymanga_neo.multiplatform.platform

import com.rchdliang.copymanga_neo.domain.platform.ClipboardAccessException
import com.rchdliang.copymanga_neo.domain.platform.ClipboardFailure
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class WindowsSensitiveClipboardTest {
    private class Fake(
        val failAt: String? = null,
        override val owner: Long = 77,
        val extraFailures: Set<String> = emptySet(),
        var busyOpens: Int = 0,
        val failureCode: Int = 5,
    ) : WindowsClipboardApi {
        val events = mutableListOf<String>()
        val allocated = linkedMapOf<Long, ByteArray>()
        val sourceArrays = mutableListOf<ByteArray>()
        val transferred = mutableSetOf<Long>()
        val freed = mutableListOf<Long>()
        var publishedText = false
        override var lastError: Int = 0
            private set
        private var registers = 0
        private var empties = 0
        private fun success(event: String): Boolean {
            events += event
            val success = event != failAt && event !in extraFailures
            lastError = if (success) 0 else failureCode
            return success
        }
        override fun registerFormat(name: String): Int {
            val index = registers++
            assertEquals(WindowsSensitiveClipboard.SUPPRESSION_FORMATS[index], name)
            return if (success("register:$index")) 100 + index else 0
        }
        override fun allocate(bytes: ByteArray): Long {
            val handle = allocated.size.toLong() + 1
            check(success("allocate:$handle")) { "allocation failed" }
            sourceArrays += bytes
            allocated[handle] = bytes.copyOf()
            return handle
        }
        override fun open(): Boolean {
            val opened = success("open")
            if (busyOpens == 0) return opened
            busyOpens--
            lastError = 5
            return false
        }
        override fun empty() = success("empty:${empties++}")
        override fun publish(format: Int, handle: Long): Boolean {
            if (!success("publish:$format")) return false
            assertTrue(transferred.add(handle))
            if (format == WindowsSensitiveClipboard.CF_UNICODETEXT) publishedText = true
            return true
        }
        override fun close() = success("close")
        override fun wipeAndFree(handle: Long) {
            check(handle !in transferred) { "freed system-owned memory" }
            check(handle !in freed) { "double free" }
            success("free:$handle")
            allocated.getValue(handle).fill(0)
            freed += handle
        }
        fun assertOwnershipComplete() {
            assertEquals(allocated.keys, transferred + freed)
            assertTrue(freed.none { it in transferred })
        }
    }

    @Test fun suppressionPrecedesTextAndAllAllocationPrecedesEmpty() = runTest {
        val api = Fake()
        WindowsSensitiveClipboard(api).copy("中文😀")
        assertEquals(listOf("register:0", "register:1", "register:2", "allocate:1", "allocate:2", "allocate:3", "allocate:4",
            "open", "empty:0", "publish:100", "publish:101", "publish:102", "publish:13", "close"), api.events)
        assertContentEquals(byteArrayOf(1), api.allocated[1])
        assertContentEquals(ByteArray(4), api.allocated[2])
        assertContentEquals(ByteArray(4), api.allocated[3])
        assertContentEquals("中文😀".toByteArray(Charsets.UTF_16LE) + byteArrayOf(0, 0), api.allocated[4])
        assertTrue(api.sourceArrays.last().all { it == 0.toByte() })
        assertTrue(api.freed.isEmpty())
        api.assertOwnershipComplete()
    }

    @Test fun everyMarkerFailurePreventsPlaintextAndReleasesOnlyUntransferredMemory() = runTest {
        for (format in 100..102) {
            val api = Fake("publish:$format")
            assertFailsWith<IllegalStateException> { WindowsSensitiveClipboard(api).copy("synthetic secret") }
            assertFalse(api.publishedText)
            assertFalse("publish:13" in api.events)
            assertTrue("empty:1" in api.events)
            assertEquals(1, api.events.count { it == "close" })
            assertTrue(api.sourceArrays.last().all { it == 0.toByte() })
            api.assertOwnershipComplete()
        }
    }

    @Test fun registrationFailuresLeaveOldClipboardUntouched() = runTest {
        for (index in 0..2) {
            val api = Fake("register:$index")
            assertFailsWith<IllegalStateException> { WindowsSensitiveClipboard(api).copy("synthetic") }
            assertFalse("open" in api.events)
            assertTrue(api.allocated.isEmpty())
        }
    }

    @Test fun allocationFailuresLeaveClipboardUntouchedAndFreeEarlierAllocations() = runTest {
        for (handle in 1..4) {
            val api = Fake("allocate:$handle")
            assertFailsWith<IllegalStateException> { WindowsSensitiveClipboard(api).copy("synthetic") }
            assertFalse("open" in api.events)
            assertFalse(api.publishedText)
            api.assertOwnershipComplete()
        }
    }

    @Test fun busyClipboardIsNotEmptiedAndIsNotClosedByNonOwner() = runTest {
        val api = Fake("open")
        val failure = assertFailsWith<ClipboardAccessException> { WindowsSensitiveClipboard(api).copy("synthetic") }
        assertEquals(ClipboardFailure.BUSY, failure.failure)
        assertEquals(5, failure.windowsError)
        assertEquals(6, api.events.count { it == "open" })
        assertEquals(200L, testScheduler.currentTime)
        assertFalse(api.events.any { it.startsWith("empty:") || it == "close" || it.startsWith("publish:") })
        api.assertOwnershipComplete()
    }

    @Test fun failedEmptyClosesClipboardAndPublishesNothing() = runTest {
        val api = Fake("empty:0")
        val failure = assertFailsWith<ClipboardAccessException> { WindowsSensitiveClipboard(api).copy("synthetic") }
        assertEquals(ClipboardFailure.EMPTY, failure.failure)
        assertEquals(5, failure.windowsError)
        assertEquals(0, api.lastError, "successful cleanup must not replace the captured error code")
        assertFalse(api.events.any { it.startsWith("publish:") })
        assertEquals(1, api.events.count { it == "close" })
        api.assertOwnershipComplete()
    }

    @Test fun textFailureClearsMarkersAndFreesUntransferredText() = runTest {
        val api = Fake("publish:13")
        assertFailsWith<IllegalStateException> { WindowsSensitiveClipboard(api).copy("synthetic") }
        assertFalse(api.publishedText)
        assertEquals(listOf(4L), api.freed)
        assertTrue("empty:1" in api.events)
        assertEquals(1, api.events.count { it == "close" })
        api.assertOwnershipComplete()
    }

    @Test fun closeFailureDoesNotFreeAlreadyTransferredDataOrRetryAsPlainText() = runTest {
        val api = Fake("close")
        assertFailsWith<IllegalStateException> { WindowsSensitiveClipboard(api).copy("synthetic") }
        assertTrue(api.publishedText)
        assertEquals(1, api.events.count { it == "publish:13" })
        assertTrue(api.freed.isEmpty())
        assertTrue(api.sourceArrays.last().all { it == 0.toByte() })
        api.assertOwnershipComplete()
    }

    @Test fun rollbackFailureStillClosesAndReleasesLocalMemoryWithoutPublishingText() = runTest {
        val api = Fake("publish:101", extraFailures = setOf("empty:1"))
        val failure = assertFailsWith<IllegalStateException> { WindowsSensitiveClipboard(api).copy("synthetic") }
        assertTrue(failure.suppressed.isNotEmpty())
        assertFalse(api.publishedText)
        assertEquals(1, api.events.count { it == "close" })
        api.assertOwnershipComplete()
    }

    @Test fun nullOwnerAndMalformedTextAreRejectedBeforeAnyNativeWrite() = runTest {
        val owner = Fake(owner = 0)
        assertEquals(ClipboardFailure.WINDOW_UNAVAILABLE,
            assertFailsWith<ClipboardAccessException> { WindowsSensitiveClipboard(owner).copy("synthetic") }.failure)
        assertTrue(owner.events.isEmpty())
        for (text in listOf("a\u0000b", "\uD800", "\uDC00", "x".repeat(512 * 1024 + 1))) {
            val api = Fake()
            assertFailsWith<IllegalArgumentException> { WindowsSensitiveClipboard(api).copy(text) }
            assertTrue(api.events.isEmpty())
        }
    }

    @Test fun fifthRetryPublishesOnceAfterAllPreviousOpensWereBusy() = runTest {
        val api = Fake(busyOpens = 5)
        WindowsSensitiveClipboard(api).copy("synthetic")
        assertEquals(200L, testScheduler.currentTime)
        assertEquals(6, api.events.count { it == "open" })
        assertEquals(1, api.events.count { it == "empty:0" })
        assertEquals(1, api.events.count { it == "publish:13" })
        assertEquals(1, api.events.count { it == "close" })
        api.assertOwnershipComplete()
    }

    @Test fun cancellingDuringOpenRetryWipesWithoutOpeningOrPublishing() = runTest {
        val api = Fake(busyOpens = 1)
        val job = launch { WindowsSensitiveClipboard(api).copy("synthetic") }
        runCurrent()
        assertEquals(1, api.events.count { it == "open" })
        job.cancelAndJoin()
        assertEquals(1, api.events.count { it == "open" })
        assertFalse(api.events.any { it.startsWith("empty:") || it.startsWith("publish:") || it == "close" })
        assertTrue(api.sourceArrays.last().all { it == 0.toByte() })
        api.assertOwnershipComplete()
    }
}
