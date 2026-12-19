package com.rchdliang.copymanga_neo.data.local.portable

internal expect fun gzipCompress(data: ByteArray): ByteArray

internal expect fun gzipDecompress(data: ByteArray, maxBytes: Int): ByteArray
