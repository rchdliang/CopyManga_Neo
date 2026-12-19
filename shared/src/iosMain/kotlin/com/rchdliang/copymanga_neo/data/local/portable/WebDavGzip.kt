@file:OptIn(ExperimentalForeignApi::class)

package com.rchdliang.copymanga_neo.data.local.portable

import kotlinx.cinterop.*
import platform.zlib.*

internal actual fun gzipCompress(data: ByteArray): ByteArray = memScoped {
    val stream = alloc<z_stream>()
    check(deflateInit2(stream.ptr, Z_DEFAULT_COMPRESSION, Z_DEFLATED, MAX_WBITS + 16, 8, Z_DEFAULT_STRATEGY) == Z_OK) {
        "gzip deflateInit2 failed"
    }
    try {
        val chunks = mutableListOf<ByteArray>()
        var total = 0
        val outBuf = ByteArray(8192)
        val input = if (data.isEmpty()) ByteArray(1) else data
        input.usePinned { src ->
            outBuf.usePinned { dst ->
                stream.next_in = if (data.isEmpty()) null else src.addressOf(0).reinterpret()
                stream.avail_in = data.size.toUInt()
                while (true) {
                    stream.next_out = dst.addressOf(0).reinterpret()
                    stream.avail_out = outBuf.size.toUInt()
                    val status = deflate(stream.ptr, Z_FINISH)
                    val produced = outBuf.size - stream.avail_out.toInt()
                    if (produced > 0) {
                        chunks += outBuf.copyOf(produced)
                        total += produced
                    }
                    when (status) {
                        Z_STREAM_END -> break
                        Z_OK, Z_BUF_ERROR -> if (produced == 0) error("gzip deflate stalled")
                        else -> error("gzip deflate failed: $status")
                    }
                }
            }
        }
        ByteArray(total).also { result ->
            var offset = 0
            for (chunk in chunks) {
                chunk.copyInto(result, offset)
                offset += chunk.size
            }
        }
    } finally {
        deflateEnd(stream.ptr)
    }
}

internal actual fun gzipDecompress(data: ByteArray, maxBytes: Int): ByteArray = memScoped {
    require(data.isNotEmpty()) { "empty gzip stream" }
    val stream = alloc<z_stream>()
    check(inflateInit2(stream.ptr, MAX_WBITS + 16) == Z_OK) {
        "gzip inflateInit2 failed"
    }
    try {
        val chunks = mutableListOf<ByteArray>()
        var total = 0
        val outBuf = ByteArray(8192)
        data.usePinned { src ->
            outBuf.usePinned { dst ->
                stream.next_in = src.addressOf(0).reinterpret()
                stream.avail_in = data.size.toUInt()
                while (true) {
                    stream.next_out = dst.addressOf(0).reinterpret()
                    stream.avail_out = outBuf.size.toUInt()
                    val status = inflate(stream.ptr, Z_NO_FLUSH)
                    val produced = outBuf.size - stream.avail_out.toInt()
                    if (produced > 0) {
                        total += produced
                        if (total > maxBytes) {
                            throw WebDavFailure("WebDAV 数据超过单文件 48 MiB 上限，请清理部分阅读数据后重试", "decompressed_too_large")
                        }
                        chunks += outBuf.copyOf(produced)
                    }
                    when (status) {
                        Z_STREAM_END -> break
                        Z_OK -> if (produced == 0 && stream.avail_in == 0u) error("truncated gzip stream")
                        else -> error("gzip inflate failed: $status")
                    }
                }
            }
        }
        ByteArray(total).also { result ->
            var offset = 0
            for (chunk in chunks) {
                chunk.copyInto(result, offset)
                offset += chunk.size
            }
        }
    } finally {
        inflateEnd(stream.ptr)
    }
}
