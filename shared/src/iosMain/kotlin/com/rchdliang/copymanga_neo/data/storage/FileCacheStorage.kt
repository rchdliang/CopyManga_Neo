@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
package com.rchdliang.copymanga_neo.data.storage

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import platform.posix.EINTR
import platform.posix.O_CREAT
import platform.posix.O_EXCL
import platform.posix.O_WRONLY
import platform.posix.close
import platform.posix.errno
import platform.posix.fsync
import platform.posix.memcpy
import platform.posix.open
import platform.posix.rename
import platform.posix.unlink

/** Foundation atomic replacement in the app sandbox; no image bytes leave the device. */
class FileCacheStorage(directory: String, appDataDirectory: String = directory) : CacheStorage {
    private val files = NSFileManager.defaultManager
    private val appDataRoot = NSString.create(string = appDataDirectory).stringByResolvingSymlinksInPath.trimEnd('/')
    private val root = NSString.create(string = directory).stringByResolvingSymlinksInPath.trimEnd('/')
    init { require(root.isNotEmpty()) { "Cache must use a dedicated app directory" } }
    private fun path(relative: String, allowEmpty: Boolean = false): String {
        validateCachePath(relative, allowEmpty)
        val candidate = if (relative.isEmpty()) root else "$root/$relative"
        val resolved = NSString.create(string = candidate).stringByResolvingSymlinksInPath
        require(resolved == root || resolved.startsWith("$root/")) { "Cache path escapes root" }
        return resolved
    }
    private fun attributes(path: String): Map<Any?, *> = files.attributesOfItemAtPath(path, null)
        ?: error("Cannot inspect cache file")
    override suspend fun read(path: String, limit: Int): ByteArray? {
        require(limit >= 0)
        val target = path(path)
        if (!files.fileExistsAtPath(target)) return null
        val size = (attributes(target)[NSFileSize] as? NSNumber)?.longLongValue ?: error("Invalid cache file size")
        require(size in 0..limit.toLong()) { "Cache file exceeds limit" }
        val data = NSData.dataWithContentsOfFile(target) ?: error("Cannot read cache file")
        require(data.length <= limit.toULong()) { "Cache file exceeds limit" }
        return ByteArray(data.length.toInt()).also { bytes ->
            if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        }
    }
    override suspend fun write(path: String, bytes: ByteArray) {
        val target = path(path)
        val parent = target.substringBeforeLast('/')
        check(files.createDirectoryAtPath(parent, true, null, null)) { "Cannot create cache directory" }
        val data = if (bytes.isEmpty()) NSData.create(bytes = null, length = 0uL)
        else bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        check(data.writeToFile(target, true)) { "Atomic cache write failed" }
    }
    override suspend fun writeStream(
        path: String, publish: (suspend (suspend () -> Unit) -> Unit)?,
        produce: suspend (suspend (ByteArray) -> Unit) -> Unit
    ): Unit = withContext(Dispatchers.IO) {
        val target = path(path)
        val parent = target.substringBeforeLast('/')
        check(files.createDirectoryAtPath(parent, true, null, null)) { "Cannot create cache directory" }
        val temporary = "$parent/.write-${NSUUID().UUIDString}.tmp"
        val fd = open(temporary, O_WRONLY or O_CREAT or O_EXCL, 0x180u)
        check(fd >= 0) { "Cannot create temporary cache file" }
        try {
            try {
                produce { chunk ->
                    currentCoroutineContext().ensureActive()
                    chunk.usePinned { pinned ->
                        var offset = 0
                        while (offset < chunk.size) {
                            val count = platform.posix.write(fd, pinned.addressOf(offset), (chunk.size - offset).toULong())
                            if (count < 0 && errno == EINTR) continue
                            check(count > 0) { "Cannot write temporary cache file" }
                            offset += count.toInt()
                        }
                    }
                }
                check(fsync(fd) == 0) { "Cannot flush temporary cache file" }
            } finally {
                check(close(fd) == 0) { "Cannot close temporary cache file" }
            }
            val commit: suspend () -> Unit = {
                currentCoroutineContext().ensureActive()
                check(rename(temporary, target) == 0) { "Atomic cache publication failed" }
            }
            if (publish == null) commit() else publish(commit)
        } finally {
            unlink(temporary)
        }
    }

    override suspend fun list(prefix: String): List<String> {
        val directory = path(prefix, allowEmpty = true)
        if (!files.fileExistsAtPath(directory)) return emptyList()
        if (attributes(directory)[NSFileType] == NSFileTypeRegular) return listOf(prefix)
        val iterator = files.enumeratorAtPath(directory) ?: error("Cannot enumerate cache directory")
        return buildList {
            while (true) {
                val entry = iterator.nextObject() as? String ?: break
                val absolute = "$directory/$entry"
                val type = attributes(absolute)[NSFileType]
                if (type == NSFileTypeSymbolicLink) iterator.skipDescendants()
                else if (type == NSFileTypeRegular) add(if (prefix.isEmpty()) entry else "$prefix/$entry")
            }
        }
    }
    override suspend fun childDirectories(prefix: String): List<String> = withContext(Dispatchers.IO) {
        val directory = path(prefix, allowEmpty = true)
        if (!files.fileExistsAtPath(directory)) return@withContext emptyList()
        val names = files.contentsOfDirectoryAtPath(directory, null) ?: error("Cannot enumerate cache directory")
        names.filterIsInstance<String>().mapNotNull { name ->
            if (attributes("$directory/$name")[NSFileType] != NSFileTypeDirectory) null
            else if (prefix.isEmpty()) name else "$prefix/$name"
        }
    }

    override suspend fun remove(path: String) {
        val target = path(path, allowEmpty = true)
        if (files.fileExistsAtPath(target)) check(files.removeItemAtPath(target, null)) { "Cache deletion failed" }
    }
    override suspend fun size(path: String): Long =
        (attributes(path(path))[NSFileSize] as? NSNumber)?.longLongValue ?: error("Invalid cache file size")
    override suspend fun sizeOrNull(path: String): Long? = if (files.fileExistsAtPath(path(path))) size(path) else null
    override suspend fun availableBytes(): Long = volumeSpace().availableBytes

    private fun volumeSpace(): StorageSpace {
        check(files.createDirectoryAtPath(root, true, null, null)) { "Cannot create cache directory" }
        val volume = files.attributesOfFileSystemForPath(root, null) ?: error("Cannot inspect device storage")
        val available = (volume[NSFileSystemFreeSize] as? NSNumber)?.longLongValue
            ?: error("Available device storage is unknown")
        return StorageSpace(available, (volume[NSFileSystemSize] as? NSNumber)?.longLongValue)
    }
    override suspend fun space(): StorageSpace = withContext(Dispatchers.Default) {
        val volume = volumeSpace()
        val entries = files.enumeratorAtPath(appDataRoot) ?: return@withContext volume
        var bytes = 0L
        while (true) {
            val entry = entries.nextObject() as? String ?: break
            val attributes = files.attributesOfItemAtPath("$appDataRoot/$entry", null) ?: return@withContext volume
            when (attributes[NSFileType]) {
                NSFileTypeSymbolicLink -> entries.skipDescendants()
                NSFileTypeRegular -> bytes += (attributes[NSFileSize] as? NSNumber)?.longLongValue ?: return@withContext volume
            }
        }
        volume.copy(appUsedBytes = bytes)
    }
    override suspend fun imageLocation(path: String): String = requireNotNull(NSURL.fileURLWithPath(path(path)).absoluteString)
}

actual fun platformCacheStorage(directory: String, appDataDirectory: String): CacheStorage = FileCacheStorage(directory, appDataDirectory)
