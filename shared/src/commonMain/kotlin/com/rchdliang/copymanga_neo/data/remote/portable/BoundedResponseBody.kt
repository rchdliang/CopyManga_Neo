package com.rchdliang.copymanga_neo.data.remote.portable

import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.utils.io.*
import kotlinx.io.Buffer
import kotlinx.io.readByteArray

internal suspend fun readBounded(response: HttpResponse, maximum: Int): ByteArray {
    val channel = response.bodyAsChannel()
    val buffer = Buffer()
    val chunk = ByteArray(8192)
    fun tooLarge(): Nothing {
        channel.cancel()
        error("响应超过大小限制")
    }
    if ((response.contentLength() ?: 0L) > maximum) tooLarge()
    while (true) {
        val count = channel.readAvailable(chunk)
        if (count < 0) break
        if (buffer.size + count > maximum) tooLarge()
        buffer.write(chunk, 0, count)
    }
    return buffer.readByteArray()
}
