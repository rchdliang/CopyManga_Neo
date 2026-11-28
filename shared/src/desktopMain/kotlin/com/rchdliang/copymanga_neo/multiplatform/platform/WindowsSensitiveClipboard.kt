package com.rchdliang.copymanga_neo.multiplatform.platform

import com.rchdliang.copymanga_neo.domain.platform.ClipboardAccessException
import com.rchdliang.copymanga_neo.domain.platform.ClipboardFailure
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** All handles are opaque; tests inject this boundary without loading JNA or opening a clipboard. */
internal interface WindowsClipboardApi {
    val owner: Long
    val lastError: Int
    fun registerFormat(name: String): Int
    /** Allocate, lock, fill, and unlock GMEM_MOVEABLE memory; clean up internally if this fails. */
    fun allocate(bytes: ByteArray): Long
    fun open(): Boolean
    fun empty(): Boolean
    /** Success transfers ownership to Windows; the caller must never free that handle afterward. */
    fun publish(format: Int, handle: Long): Boolean
    fun close(): Boolean
    fun wipeAndFree(handle: Long)
}

/** Retry only before taking ownership; once open, the native transaction stays on the same thread. */
internal suspend fun WindowsClipboardApi.openWithRetry() {
    repeat(6) { attempt ->
        currentCoroutineContext().ensureActive()
        if (open()) return
        val code = lastError
        if (code == 1400) throw ClipboardAccessException(ClipboardFailure.WINDOW_UNAVAILABLE, code)
        if (attempt == 5) {
            val reason = if (code == 5 || code == 0) ClipboardFailure.BUSY else ClipboardFailure.OPEN
            throw ClipboardAccessException(reason, code)
        }
        delay(40)
    }
}

internal class WindowsSensitiveClipboard(private val api: WindowsClipboardApi) {
    suspend fun copy(text: String) {
        if (api.owner == 0L) throw ClipboardAccessException(ClipboardFailure.WINDOW_UNAVAILABLE)
        val plaintext = unicodeText(text)
        val owned = linkedSetOf<Long>()
        var opened = false
        var emptied = false
        var failure: Throwable? = null
        try {
            val formats = SUPPRESSION_FORMATS.map { name ->
                api.registerFormat(name).also { if (it == 0) throw ClipboardAccessException(ClipboardFailure.PROTECTION, api.lastError) }
            }
            val payloads = listOf(byteArrayOf(1), ByteArray(4), ByteArray(4), plaintext)
            val handles = payloads.map { bytes ->
                api.allocate(bytes).also {
                    if (it == 0L) throw ClipboardAccessException(ClipboardFailure.MEMORY, api.lastError)
                    check(owned.add(it)) { "剪贴板返回了重复内存句柄" }
                }
            }
            api.openWithRetry()
            opened = true
            if (!api.empty()) throw ClipboardAccessException(ClipboardFailure.EMPTY, api.lastError)
            emptied = true
            // No plaintext is submitted until every exclusion marker has been accepted.
            (formats + CF_UNICODETEXT).zip(handles).forEach { (format, handle) ->
                if (!api.publish(format, handle)) {
                    val reason = if (format == CF_UNICODETEXT) ClipboardFailure.WRITE else ClipboardFailure.PROTECTION
                    throw ClipboardAccessException(reason, api.lastError)
                }
                owned.remove(handle)
            }
        } catch (error: Throwable) {
            failure = error
            if (opened && emptied) {
                // Still holding the clipboard lock: discard our partial metadata, never a later owner's data.
                try { if (!api.empty()) throw ClipboardAccessException(ClipboardFailure.EMPTY, api.lastError) }
                catch (cleanup: Throwable) { error.addSuppressed(cleanup) }
            }
        } finally {
            plaintext.fill(0)
            if (opened) {
                try { if (!api.close()) throw ClipboardAccessException(ClipboardFailure.CLOSE, api.lastError) }
                catch (close: Throwable) { failure?.addSuppressed(close) ?: run { failure = close } }
            }
            owned.forEach { handle ->
                try { api.wipeAndFree(handle) }
                catch (cleanup: Throwable) { failure?.addSuppressed(cleanup) ?: run { failure = cleanup } }
            }
        }
        failure?.let { throw it }
    }

    companion object {
        internal const val CF_UNICODETEXT = 13
        internal val SUPPRESSION_FORMATS = listOf(
            "ExcludeClipboardContentFromMonitorProcessing",
            "CanIncludeInClipboardHistory",
            "CanUploadToCloudClipboard"
        )
        private fun unicodeText(text: String): ByteArray {
            require(text.length <= 512 * 1024 && '\u0000' !in text) { "敏感文本过长或包含空字符，未复制" }
            // Explicit UTF-16LE preserves supplementary characters without a platform charset/BOM.
            text.forEachIndexed { index, char ->
                require(!char.isHighSurrogate() || text.getOrNull(index + 1)?.isLowSurrogate() == true) { "敏感文本含无效字符，未复制" }
                require(!char.isLowSurrogate() || text.getOrNull(index - 1)?.isHighSurrogate() == true) { "敏感文本含无效字符，未复制" }
            }
            return ByteArray((text.length + 1) * 2).also { bytes ->
                text.forEachIndexed { index, char ->
                    bytes[index * 2] = char.code.toByte()
                    bytes[index * 2 + 1] = (char.code ushr 8).toByte()
                }
            }
        }
    }
}
