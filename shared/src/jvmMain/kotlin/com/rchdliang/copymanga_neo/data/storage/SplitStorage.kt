package com.rchdliang.copymanga_neo.data.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.File
import java.nio.file.Files

internal const val VOLUMES = "novel/shared-volumes"
private fun isDownload(bytes: ByteArray) =
    Json.parseToJsonElement(bytes.decodeToString()).jsonObject["download_requested"]?.jsonPrimitive?.boolean == true

internal fun isDownload(file: File): Boolean {
    require(file.canonicalFile == file && file.length() <= 2 * 1024 * 1024) { "小说清单无效" }
    return isDownload(file.readBytes())
}

/** 保持索引、备份和阅读器中的逻辑路径不变。备份暂存区始终在本机。 */
internal class SplitStorage(
    private val local: File,
    private val cache: File,
    private val downloads: File,
    private val appData: String,
    private val owner: String
) : CacheStorage {
    private val stores = listOf(local, cache, downloads).distinct().associateWith { FileCacheStorage(it.path, appData) }

    private fun store(root: File): CacheStorage {
        if (root != local) verifyRoot(root, owner)
        return stores.getValue(root)
    }

    private fun volume(path: String) = "$VOLUMES/" + path.removePrefix("$VOLUMES/").substringBefore('/')

    private fun route(path: String): CacheStorage {
        validateCachePath(path, allowEmpty = true)
        return when (path.substringBefore('/')) {
            "downloads" -> store(downloads)
            "home", "images" -> store(cache)
            "novel" -> {
                if (downloads != cache && path.startsWith("$VOLUMES/")) {
                    val offline = store(downloads)
                    if (downloads.resolve(volume(path)).isDirectory) return offline
                }
                store(cache)
            }
            else -> store(local)
        }
    }

    override suspend fun read(path: String, limit: Int) = withContext(Dispatchers.IO) { route(path).read(path, limit) }
    override suspend fun write(path: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val storage = route(path)
        // 正文缓存被标为下载时，先在下载盘准备完整卷，最后发布目录。
        if (cache != downloads && path.startsWith("$VOLUMES/") && path.endsWith("/manifest.json") &&
            storage === stores[cache] && isDownload(bytes)) {
            val dir = volume(path)
            val source = cache.resolve(dir)
            val target = downloads.resolve(dir)
            require(target.canonicalFile == target)
            Files.createDirectories(target.parentFile!!.toPath())
            val stage = Files.createTempDirectory(downloads.toPath(), "promote-").toFile()
            try {
                if (source.exists()) copyVerified(source, stage, mutableListOf())
                FileCacheStorage(stage.path).write("manifest.json", bytes)
                Files.move(stage.toPath(), target.toPath())
                removeTree(source)
            } finally {
                if (stage.exists()) removeTree(stage)
            }
        } else storage.write(path, bytes)
        Unit
    }

    override suspend fun writeStream(path: String, publish: (suspend (suspend () -> Unit) -> Unit)?,
                                     produce: suspend (suspend (ByteArray) -> Unit) -> Unit) =
        withContext(Dispatchers.IO) { route(path).writeStream(path, publish, produce) }

    private suspend fun entries(prefix: String, directories: Boolean) = withContext(Dispatchers.IO) {
        suspend fun collect(storage: CacheStorage) =
            if (directories) storage.childDirectories(prefix) else storage.list(prefix)
        when {
            prefix.isEmpty() -> stores.keys.flatMap { root ->
                collect(store(root)).filter { it != MARKER && route(it) === stores[root] }
            }.distinct()
            downloads != cache && (prefix == VOLUMES || prefix == "novel") ->
                (collect(store(cache)) + collect(store(downloads))).distinct()
            else -> collect(route(prefix))
        }
    }

    override suspend fun childDirectories(prefix: String) = entries(prefix, true)
    override suspend fun list(prefix: String) = entries(prefix, false)
    override suspend fun remove(path: String) = withContext(Dispatchers.IO) {
        validateCachePath(path)
        route(path).remove(path)
    }
    override suspend fun size(path: String) = withContext(Dispatchers.IO) { route(path).size(path) }
    override suspend fun sizeOrNull(path: String) = withContext(Dispatchers.IO) { route(path).sizeOrNull(path) }
    override suspend fun imageLocation(path: String) = withContext(Dispatchers.IO) { route(path).imageLocation(path) }
    override suspend fun availableBytes() = withContext(Dispatchers.IO) { store(downloads).availableBytes() }
    override suspend fun space() = withContext(Dispatchers.IO) {
        val space = store(downloads).space()
        if (cache == local && downloads == local) return@withContext space
        // 空间卡片以下载盘为准，跨盘的数据不计入该盘占用。
        val disk = runCatching { Files.getFileStore(downloads.toPath()) }.getOrNull()
            ?: return@withContext space.copy(appUsedBytes = null)
        val app = File(appData).canonicalFile
        val roots = listOf(app, cache, downloads).distinct().filter {
            it.exists() && runCatching { Files.getFileStore(it.toPath()) }.getOrNull() == disk
        }
        var bytes = 0L
        for (root in roots) {
            if (roots.any { it != root && root.toPath().startsWith(it.toPath()) }) continue
            bytes += (if (root == app) space.appUsedBytes else root.appDataBytes())
                ?: return@withContext space.copy(appUsedBytes = null)
        }
        space.copy(appUsedBytes = bytes)
    }
}
