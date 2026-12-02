package com.rchdliang.copymanga_neo.multiplatform.platform

import com.sun.jna.IntegerType
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.win32.StdCallLibrary
import com.rchdliang.copymanga_neo.domain.platform.ClipboardAccessException
import com.rchdliang.copymanga_neo.domain.platform.ClipboardFailure
import java.awt.Component
import java.awt.Window
import javax.swing.SwingUtilities

/** Invoked only on Windows and the AWT event thread, using the already realized application window. */
internal suspend fun copyWindowsSensitiveText(owner: Component?, text: String) {
    check(SwingUtilities.isEventDispatchThread()) { "Windows 剪贴板操作需要应用事件线程" }
    val window = owner as? Window ?: owner?.let(SwingUtilities::getWindowAncestor)
    if (window == null || !window.isDisplayable) throw ClipboardAccessException(ClipboardFailure.WINDOW_UNAVAILABLE)
    copyWindowsSensitiveText(Pointer.nativeValue(Native.getWindowPointer(window)), text)
}

/** Tao 宿主在自己的 UI 线程提供真实 HWND，保护失败时绝不回退普通复制。 */
internal suspend fun copyWindowsSensitiveText(windowHandle: Long, text: String) {
    if (windowHandle == 0L) throw ClipboardAccessException(ClipboardFailure.WINDOW_UNAVAILABLE)
    try { WindowsSensitiveClipboard(JnaWindowsClipboard(windowHandle)).copy(text) }
    catch (error: LinkageError) { throw ClipboardAccessException(ClipboardFailure.COMPONENT_UNAVAILABLE, cause = error) }
}

internal class ClipboardSizeT(value: Long = 0) : IntegerType(Native.SIZE_T_SIZE, value, true) {
    override fun toByte(): Byte = toLong().toByte()
    override fun toShort(): Short = toLong().toShort()
}
internal interface ClipboardUser32 : StdCallLibrary {
    fun RegisterClipboardFormatW(name: WString): Int
    fun OpenClipboard(owner: Pointer): Boolean
    fun EmptyClipboard(): Boolean
    fun SetClipboardData(format: Int, memory: Pointer): Pointer?
    fun IsClipboardFormatAvailable(format: Int): Boolean
    fun GetClipboardSequenceNumber(): Int
    fun GetClipboardData(format: Int): Pointer?
    fun CloseClipboard(): Boolean
}
internal interface ClipboardKernel32 : StdCallLibrary {
    fun GlobalAlloc(flags: Int, size: ClipboardSizeT): Pointer?
    fun GlobalLock(memory: Pointer): Pointer?
    fun GlobalUnlock(memory: Pointer): Boolean
    fun GlobalSize(memory: Pointer): ClipboardSizeT
    fun GlobalFree(memory: Pointer): Pointer?
}

internal val clipboardUser: ClipboardUser32 by lazy { Native.load("user32", ClipboardUser32::class.java) }

internal class JnaWindowsClipboard(override val owner: Long) : WindowsClipboardApi {
    val user: ClipboardUser32 = clipboardUser
    val kernel: ClipboardKernel32 = Native.load("kernel32", ClipboardKernel32::class.java)
    private val allocations = mutableMapOf<Long, Int>()
    override var lastError = 0
        private set

    private fun captureFailure(success: Boolean): Boolean {
        if (!success) lastError = Native.getLastError()
        return success
    }

    override fun registerFormat(name: String) = user.RegisterClipboardFormatW(WString(name)).also { captureFailure(it != 0) }
    override fun open() = captureFailure(user.OpenClipboard(Pointer(owner)))
    override fun empty() = captureFailure(user.EmptyClipboard())
    override fun close() = captureFailure(user.CloseClipboard())

    fun unlock(memory: Pointer) {
        // A nonzero result leaves another lock. Zero with last-error zero releases the final lock.
        Native.setLastError(0)
        val remainsLocked = kernel.GlobalUnlock(memory)
        val code = Native.getLastError()
        if (!remainsLocked && code != 0) throw ClipboardAccessException(ClipboardFailure.MEMORY, code)
    }
    override fun allocate(bytes: ByteArray): Long {
        val memory = kernel.GlobalAlloc(0x0002, ClipboardSizeT(bytes.size.toLong()))
            ?: throw ClipboardAccessException(ClipboardFailure.MEMORY, Native.getLastError())
        val handle = Pointer.nativeValue(memory)
        allocations[handle] = bytes.size
        try {
            val pointer = kernel.GlobalLock(memory) ?: throw ClipboardAccessException(ClipboardFailure.MEMORY, Native.getLastError())
            try { pointer.write(0, bytes, 0, bytes.size) } finally { unlock(memory) }
            return handle
        } catch (error: Throwable) {
            try { wipeAndFree(handle) } catch (cleanup: Throwable) { error.addSuppressed(cleanup) }
            throw error
        }
    }
    override fun publish(format: Int, handle: Long): Boolean {
        val result = user.SetClipboardData(format, Pointer(handle))
        if (!captureFailure(result != null)) return false
        allocations.remove(handle)
        return true
    }
    override fun wipeAndFree(handle: Long) {
        val size = allocations.remove(handle) ?: error("不能释放已转交 Windows 的剪贴板内存")
        val memory = Pointer(handle)
        var failure: Throwable? = null
        try {
            val pointer = kernel.GlobalLock(memory) ?: throw ClipboardAccessException(ClipboardFailure.MEMORY, Native.getLastError())
            try { pointer.clear(size.toLong()) } finally { unlock(memory) }
        } catch (error: Throwable) { failure = error }
        try { if (kernel.GlobalFree(memory) != null) throw ClipboardAccessException(ClipboardFailure.MEMORY, Native.getLastError()) }
        catch (error: Throwable) { if (failure == null) failure = error else failure.addSuppressed(error) }
        failure?.let { throw it }
    }
}
