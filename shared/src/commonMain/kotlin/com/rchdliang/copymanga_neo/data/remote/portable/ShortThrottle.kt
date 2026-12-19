package com.rchdliang.copymanga_neo.data.remote.portable

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay

internal class ShortThrottleObserver(
    val onWait: (remainingSeconds: Long) -> Unit
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<ShortThrottleObserver>
}

private class ShortThrottle(val seconds: Long) : Exception()
private val throttleMessage = Regex(
    """Request was throttled[.]\s*Expected available in (\d+) seconds?[.]?""",
    RegexOption.IGNORE_CASE
)

// Only retry unambiguous short waits. Never infer a delay from arbitrary numbers in an error.
internal fun checkShortThrottle(status: Int, code: Int?, message: String?, retryAfter: String?) {
    if (status != 210 && status != 429 && code != 210 && code != 429) return
    val match = throttleMessage.matchEntire(message.orEmpty().trim())
    if (match == null && status != 429 && code != 429) return
    val seconds = if (retryAfter != null) retryAfter.trim().toLongOrNull()
        else match?.groupValues?.get(1)?.toLongOrNull()
    if (seconds != null && seconds in 1L..60L) throw ShortThrottle(seconds)
}

// Only used for GETs, before any image bytes have been committed. Unwind the response before waiting.
internal suspend fun <T> retryShortThrottle(fetch: suspend (canRetry: Boolean) -> T): T {
    repeat(2) {
        try {
            return fetch(true)
        } catch (wait: ShortThrottle) {
            val observer = currentCoroutineContext()[ShortThrottleObserver]
            if (observer == null) {
                delay(wait.seconds * 1000L)
            } else {
                for (remaining in wait.seconds downTo 1L) {
                    observer.onWait(remaining)
                    delay(1000L)
                }
                observer.onWait(0L)
            }
        }
    }
    return fetch(false)
}
