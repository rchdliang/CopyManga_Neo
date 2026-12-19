package com.rchdliang.copymanga_neo.data.storage

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest

private fun File.digest(): ByteArray {
    val hash = MessageDigest.getInstance("SHA-256")
    inputStream().buffered().use { input ->
        val bytes = ByteArray(65536)
        while (true) {
            val count = input.read(bytes)
            if (count < 0) break
            hash.update(bytes, 0, count)
        }
    }
    return hash.digest()
}

/** 允许重试进程中断前已校验的文件，禁止覆盖不同内容。 */
internal fun copyVerified(source: File, destination: File, created: MutableList<File>, copied: () -> Unit = {}) {
    require(source.canonicalFile == source && destination.canonicalFile == destination) { "目录中存在链接" }
    if (Files.isDirectory(source.toPath(), NOFOLLOW_LINKS)) {
        if (!destination.exists()) {
            Files.createDirectories(destination.toPath())
            created += destination
        }
        val files = checkNotNull(source.listFiles()) { "无法读取 $source" }
        val names = files.mapTo(hashSetOf()) { it.name }
        require(destination.list()?.all { it in names } == true) { "目标已有其他数据：$destination" }
        files.forEach { copyVerified(it, destination.resolve(it.name), created, copied) }
        return
    }
    require(Files.isRegularFile(source.toPath(), NOFOLLOW_LINKS)) { "无法读取 $source" }
    if (!destination.exists()) {
        val temp = File.createTempFile("migrate-", ".tmp", destination.parentFile)
        try {
            source.inputStream().use { input ->
                temp.outputStream().use { output -> input.copyTo(output, 65536); output.fd.sync() }
            }
            check(temp.digest().contentEquals(source.digest())) { "迁移校验失败：$source" }
            Files.move(temp.toPath(), destination.toPath())
            created += destination
        } finally {
            temp.delete()
        }
    } else check(destination.isFile && source.digest().contentEquals(destination.digest())) {
        "目标已存在不同内容：$destination"
    }
    copied()
}

internal fun removeTree(root: File): Boolean {
    if (Files.isDirectory(root.toPath(), NOFOLLOW_LINKS)) {
        val files = root.listFiles() ?: return false
        for (file in files) if (!removeTree(file)) return false
    }
    return root.delete()
}

internal fun countRegularFiles(source: File): Int {
    if (Files.isDirectory(source.toPath(), NOFOLLOW_LINKS)) {
        val files = source.listFiles() ?: return 0
        var total = 0
        for (file in files) total += countRegularFiles(file)
        return total
    }
    return if (Files.isRegularFile(source.toPath(), NOFOLLOW_LINKS)) 1 else 0
}
