package com.rchdliang.copymanga_neo.multiplatform.ui.components

import com.rchdliang.copymanga_neo.domain.model.UserActionCancelled
import com.rchdliang.copymanga_neo.domain.model.nativeShareResult
import kotlinx.coroutines.CancellationException
import kotlin.test.*

class ShareOutcomeTest {
    @Test fun dismissedShareIsTypedAndQuietButNotSuccessful() {
        val cancelled = assertIs<UserActionCancelled>(nativeShareResult(false, null).exceptionOrNull())
        assertNull(shareFailureMessage(cancelled))
        assertTrue(nativeShareResult(true, null).isSuccess)
    }

    @Test fun failuresRemainVisibleAndCoroutineCancellationPropagates() {
        assertEquals("native failure", shareFailureMessage(nativeShareResult(false, "native failure").exceptionOrNull()!!))
        assertTrue(nativeShareResult(true, "native failure").isFailure)
        val cancelled = CancellationException("disposed")
        assertSame(cancelled, assertFailsWith<CancellationException> { shareFailureMessage(cancelled) })
    }
}
