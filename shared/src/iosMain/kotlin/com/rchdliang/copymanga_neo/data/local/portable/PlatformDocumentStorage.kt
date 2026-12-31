@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.multiplatform.platform.copyBytes
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.*
import platform.posix.EINTR
import platform.posix.O_APPEND
import platform.posix.O_CREAT
import platform.posix.O_WRONLY
import platform.posix.close
import platform.posix.errno
import platform.posix.open

actual fun platformDocumentStorage(directory: String): DocumentStorage = object : DocumentStorage {
    private val files = NSFileManager.defaultManager
    private fun path(key: String): String {
        require(key.matches(Regex("[A-Za-z0-9_.-]+")) && key != "." && key != "..")
        return "${directory.trimEnd('/')}/$key"
    }
    override suspend fun read(key: String): String? {
        val path = path(key)
        if (!files.fileExistsAtPath(path)) return null
        return NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)
            ?: error("无法读取本地数据：$key")
    }
    override suspend fun write(key: String, value: String) {
        check(files.createDirectoryAtPath(directory, true, null, null)) { "无法创建应用存储目录" }
        check(NSString.create(string = value).writeToFile(path(key), true, NSUTF8StringEncoding, null)) {
            "本地数据原子保存失败：$key"
        }
    }
    override suspend fun size(key: String): Long {
        val file = path(key)
        if (!files.fileExistsAtPath(file)) return 0
        return (files.attributesOfItemAtPath(file, null)?.get(NSFileSize) as? NSNumber)?.longLongValue
            ?: error("无法读取本地文件大小：$key")
    }

    override suspend fun append(key: String, value: String) {
        val file = path(key)
        check(files.createDirectoryAtPath(directory, true, null, null)) { "无法创建应用存储目录" }
        val fd = open(file, O_WRONLY or O_CREAT or O_APPEND, 0x180u)
        if (fd < 0) error("无法打开日志：$key (errno=$errno)")
        try {
            val bytes = value.encodeToByteArray()
            bytes.usePinned { pinned ->
                var offset = 0
                while (offset < bytes.size) {
                    val n = platform.posix.write(fd, pinned.addressOf(offset), (bytes.size - offset).toULong())
                    if (n < 0) {
                        val code = errno
                        if (code == EINTR) continue
                        error("追加日志失败：$key (errno=$code)")
                    }
                    check(n > 0) { "追加日志失败：$key" }
                    offset += n.toInt()
                }
            }
        } finally {
            close(fd)
        }
    }

    override suspend fun readPrefix(key: String, maxChars: Int): String? {
        require(maxChars >= 0)
        val file = path(key)
        if (!files.fileExistsAtPath(file)) return null
        val handle = NSFileHandle.fileHandleForReadingAtPath(file) ?: error("无法打开本地数据：$key")
        return try {
            val data = handle.readDataUpToLength(maxChars.toULong() * 4uL, null) ?: error("无法读取本地数据：$key")
            data.copyBytes().decodeToString().take(maxChars)
        } finally {
            handle.closeAndReturnError(null)
        }
    }

    override suspend fun remove(key: String) {
        val path = path(key)
        if (files.fileExistsAtPath(path)) {
            check(files.attributesOfItemAtPath(path, null)?.get(NSFileType) == NSFileTypeRegular) { "本地文档不是普通文件：$key" }
            check(files.removeItemAtPath(path, null)) { "本地数据删除失败：$key" }
        }
    }
}
