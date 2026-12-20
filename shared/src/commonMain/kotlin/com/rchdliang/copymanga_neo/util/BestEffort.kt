package com.rchdliang.copymanga_neo.util

/** For optional work whose failure must not interrupt the caller, including cleanup after failure. */
internal inline fun bestEffort(action: () -> Unit) {
    try {
        action()
    } catch (_: Throwable) {
        // Preserve the primary operation's result or exception.
    }
}
