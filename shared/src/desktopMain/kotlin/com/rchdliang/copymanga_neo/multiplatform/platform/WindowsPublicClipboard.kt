package com.rchdliang.copymanga_neo.multiplatform.platform

import java.awt.image.BufferedImage
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val CF_UNICODETEXT = 13
private const val CF_DIBV5 = 17
private const val BITMAPV5HEADER_BYTES = 124
private const val MAX_TEXT_CHARS = 512 * 1024

internal suspend fun copyWindowsText(windowHandle: Long, text: String) {
    require('\u0000' !in text) { "文本含有空字符，无法复制" }
    // CF_UNICODETEXT uses CRLF line endings and a trailing UTF-16 NUL.
    val lines = text.replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\r\n")
    putWindowsClipboardData(windowHandle, CF_UNICODETEXT, (lines + '\u0000').toByteArray(Charsets.UTF_16LE))
}

internal suspend fun clearWindowsClipboard(windowHandle: Long) = withWindowsClipboard(windowHandle) { api ->
    check(api.empty()) { "无法清空 Windows 剪贴板" }
}

internal fun windowsClipboardHasText(): Boolean = try {
    clipboardUser.IsClipboardFormatAvailable(CF_UNICODETEXT)
} catch (_: LinkageError) { false }

internal fun windowsClipboardSequence(): Int = try {
    clipboardUser.GetClipboardSequenceNumber()
} catch (_: LinkageError) { 0 }

internal suspend fun copyWindowsImage(windowHandle: Long, dib: ByteArray) {
    putWindowsClipboardData(windowHandle, CF_DIBV5, dib)
}

private suspend fun putWindowsClipboardData(windowHandle: Long, format: Int, bytes: ByteArray) {
    withWindowsClipboard(windowHandle) { api ->
        val handle = api.allocate(bytes)
        var transferred = false
        try {
            check(api.empty()) { "无法清空 Windows 剪贴板" }
            check(api.publish(format, handle)) { "无法写入 Windows 剪贴板" }
            transferred = true
        } finally {
            if (!transferred) api.wipeAndFree(handle)
        }
    }
}

internal suspend fun readWindowsText(windowHandle: Long): String? = withWindowsClipboard(windowHandle) { api ->
    if (!api.user.IsClipboardFormatAvailable(CF_UNICODETEXT)) return@withWindowsClipboard null
    val memory = checkNotNull(api.user.GetClipboardData(CF_UNICODETEXT)) { "无法读取 Windows 剪贴板文本" }
    val size = api.kernel.GlobalSize(memory).toLong()
    check(size >= 2) { "Windows 剪贴板文本不完整" }
    val pointer = checkNotNull(api.kernel.GlobalLock(memory)) { "无法读取 Windows 剪贴板内存" }
    try {
        // GlobalSize bounds the allocation, not the string. Scan only a bounded prefix and
        // stop at the first aligned terminator, even if the allocation has trailing padding.
        val bytes = pointer.getByteArray(0, minOf(size, (MAX_TEXT_CHARS + 1L) * 2).toInt())
        try {
            decodeWindowsClipboardText(bytes)
        } finally {
            bytes.fill(0)
        }
    } finally {
        api.unlock(memory)
    }
}

internal fun decodeWindowsClipboardText(bytes: ByteArray): String {
    for (index in 0 until bytes.lastIndex step 2) {
        if (bytes[index] == 0.toByte() && bytes[index + 1] == 0.toByte()) {
            return String(bytes, 0, index, Charsets.UTF_16LE)
        }
    }
    error("Windows 剪贴板文本过长或不完整")
}

private suspend inline fun <T> withWindowsClipboard(windowHandle: Long, block: (JnaWindowsClipboard) -> T): T {
    check(windowHandle != 0L) { "应用窗口尚未就绪，无法访问剪贴板" }
    try {
        val api = JnaWindowsClipboard(windowHandle)
        api.openWithRetry()
        return Closeable { check(api.close()) { "无法关闭 Windows 剪贴板" } }.use { block(api) }
    } catch (error: LinkageError) {
        throw IllegalStateException("Windows 剪贴板组件不可用", error)
    }
}

/** Packs the upright reader raster as a top-down sRGB DIB, retaining all four ARGB channels. */
internal fun windowsClipboardDib(image: BufferedImage): ByteArray {
    val width = image.width
    val height = image.height
    validateClipboardDimensions(width, height)
    val pixelBytes = width * height * Int.SIZE_BYTES
    val dib = ByteBuffer.allocate(BITMAPV5HEADER_BYTES + pixelBytes).order(ByteOrder.LITTLE_ENDIAN)
    dib.putInt(0, BITMAPV5HEADER_BYTES)
    dib.putInt(4, width)
    dib.putInt(8, -height)
    dib.putShort(12, 1) // bV5Planes
    dib.putShort(14, 32)
    dib.putInt(16, 3) // BI_BITFIELDS
    dib.putInt(20, pixelBytes)
    dib.putInt(40, 0x00FF0000)
    dib.putInt(44, 0x0000FF00)
    dib.putInt(48, 0x000000FF)
    dib.putInt(52, 0xFF000000.toInt())
    dib.putInt(56, 0x73524742) // LCS_sRGB
    dib.putInt(108, 4) // LCS_GM_IMAGES
    dib.position(BITMAPV5HEADER_BYTES)
    val pixels = dib.asIntBuffer()
    val row = IntArray(width)
    for (y in 0 until height) {
        image.getRGB(0, y, width, 1, row, 0, width)
        pixels.put(row)
    }
    return dib.array()
}
