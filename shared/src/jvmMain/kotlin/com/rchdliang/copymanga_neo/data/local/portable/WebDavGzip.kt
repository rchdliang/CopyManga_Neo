package com.rchdliang.copymanga_neo.data.local.portable

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal actual fun gzipCompress(data: ByteArray): ByteArray {
    val output = ByteArrayOutputStream(maxOf(64, data.size / 4))
    GZIPOutputStream(output).use { it.write(data) }
    return output.toByteArray()
}

internal actual fun gzipDecompress(data: ByteArray, maxBytes: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    GZIPInputStream(ByteArrayInputStream(data)).use { input ->
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > maxBytes) {
                throw WebDavFailure("WebDAV 数据超过单文件 48 MiB 上限，请清理部分阅读数据后重试", "decompressed_too_large")
            }
            output.write(buffer, 0, count)
        }
    }
    return output.toByteArray()
}
