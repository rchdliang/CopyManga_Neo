package com.rchdliang.copymanga_neo.data.storage

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** 只遍历应用自己的数据目录，符号链接不计入占用。读取失败时保留磁盘容量信息。 */
internal suspend fun File.appDataBytes(): Long? {
    val context = currentCoroutineContext()
    val root = toPath()
    if (Files.notExists(root)) return 0
    var total = 0L
    return try {
        Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                context.ensureActive()
                if (attrs.isRegularFile) total += attrs.size()
                return FileVisitResult.CONTINUE
            }

            override fun visitFileFailed(file: Path, error: IOException): FileVisitResult {
                if (error is NoSuchFileException) return FileVisitResult.CONTINUE
                throw error
            }
        })
        total
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}
