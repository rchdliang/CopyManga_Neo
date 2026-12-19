package com.rchdliang.copymanga_neo.data.storage

import com.rchdliang.copymanga_neo.domain.repository.StorageDirectories
import com.rchdliang.copymanga_neo.domain.repository.StorageFolder
import com.rchdliang.copymanga_neo.domain.repository.StorageKind
import com.rchdliang.copymanga_neo.domain.repository.StorageKind.*
import com.rchdliang.copymanga_neo.multiplatform.app.StorageMigrationProgress
import com.rchdliang.copymanga_neo.multiplatform.app.migrationStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*
import java.util.Properties
import java.util.UUID

/** 迁移只在创建 Coil 和启动下载队列之前执行。目录选择不参与备份和同步。 */
internal class LocalDirectories private constructor(
    private val config: File,
    private val content: File,
    private val defaultImages: File,
    override val volumes: List<String>?
) : StorageDirectories {
    @Volatile private var state = Properties().apply {
        if (config.exists()) config.inputStream().use { load(it) }
    }
    val warnings = mutableListOf<String>()
    private val owner = state.getProperty("owner") ?: UUID.randomUUID().toString()
    private fun key(kind: StorageKind) = "next.${kind.name}"
    private fun current(kind: StorageKind) = state.getProperty(kind.name)?.let(::File) ?: content
    private fun images(root: File) = if (root == content) defaultImages else root.resolve("images")
    fun imageDirectoryOrNull(): File? {
        val root = current(CACHE)
        if (root == content) return defaultImages
        return try {
            verifyRoot(root, owner)
            images(root).also { check(it.canonicalFile == it) }
        } catch (_: Exception) {
            warnings += "缓存目录不可用，本次启动使用临时图片缓存。请检查存储设备后重启。"
            null
        }
    }
    val downloadDirectory get() = current(DOWNLOAD).resolve("downloads")

    fun storage(appData: String): CacheStorage =
        SplitStorage(content, current(CACHE), current(DOWNLOAD), appData, owner)

    override fun folder(kind: StorageKind): StorageFolder = StorageFolder(
        current(kind).path, state.getProperty(key(kind)), current(kind) == content
    )

    override fun destination(kind: StorageKind, parent: String?): String {
        if (parent == null) return content.path
        val suffix = if (kind == CACHE) "CopyMangaNeo-Cache" else "CopyMangaNeo-Downloads"
        return File(parent, suffix).path
    }

    private fun save(change: Properties.() -> Unit) {
        val next = Properties().apply { putAll(state); setProperty("owner", owner); change() }
        Files.createDirectories(config.parentFile!!.toPath())
        val temp = File.createTempFile("folders", ".tmp", config.parentFile)
        try {
            temp.outputStream().use { next.store(it, null); it.fd.sync() }
            Files.move(temp.toPath(), config.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            state = next
        } finally {
            temp.delete()
        }
    }

    override suspend fun cancel(kind: StorageKind) = withContext(Dispatchers.IO) {
        save { remove(key(kind)) }
    }

    override suspend fun schedule(kind: StorageKind, parent: String?) = withContext(Dispatchers.IO) {
        val target = File(destination(kind, parent)).canonicalFile
        require(target != current(kind)) { "已经在使用该目录" }
        if (parent != null) {
            val base = File(parent).canonicalFile
            require(target == base.resolve(File(destination(kind, parent)).name)) { "目标目录不能是链接" }
            if (volumes != null) {
                require(volumes.any { base.toPath().startsWith(File(it).toPath()) }) { "请选择应用专属目录" }
            } else require(base.isDirectory) { "所选目录不可用" }
            val reserved = listOf(content, defaultImages) + StorageKind.entries.flatMap {
                listOfNotNull(current(it), state.getProperty(key(it))?.let(::File))
            }
            require(reserved.none { target.toPath().startsWith(it.toPath()) || it.toPath().startsWith(target.toPath()) }) {
                "请勿选择正在使用或等待迁移的目录及其子目录"
            }
            Files.createDirectories(base.toPath())
            val marker = target.resolve(MARKER)
            if (target.mkdir()) marker.writeText(owner)
            verifyRoot(target, owner)
            require(target.list()?.all { it == MARKER } == true) { "目标目录已有数据，请另选位置" }
            Files.delete(Files.createTempFile(target.toPath(), "probe", ".tmp"))
        }
        save { setProperty(key(kind), target.path) }
    }

    private fun migrate(kind: StorageKind) {
        val target = state.getProperty(key(kind))?.let(::File) ?: return
        val title = "正在迁移${kind.title}"
        migrationStatus.value = StorageMigrationProgress(title, "正在扫描文件…")
        val source = current(kind)
        if (source != content) verifyRoot(source, owner)
        if (target != content) verifyRoot(target, owner)
        val copies = mutableListOf<Pair<File, File>>()
        fun include(from: File, to: File) {
            if (!Files.notExists(from.toPath())) copies += from to to
        }
        if (kind == CACHE) {
            include(images(source), images(target))
            for (name in listOf("home", "novel/metadata")) include(source.resolve(name), target.resolve(name))
        } else include(source.resolve("downloads"), target.resolve("downloads"))

        val volumesDir = source.resolve(VOLUMES)
        if (!Files.notExists(volumesDir.toPath())) {
            require(volumesDir.canonicalFile == volumesDir)
            for (dir in checkNotNull(volumesDir.listFiles()) { "无法读取小说目录" }) {
                if (!dir.isDirectory) continue
                require(dir.canonicalFile == dir)
                if (current(CACHE) == current(DOWNLOAD)) {
                    val manifest = dir.resolve("manifest.json")
                    val downloaded = manifest.exists() && isDownload(manifest)
                    if (downloaded != (kind == DOWNLOAD)) continue
                }
                include(dir, target.resolve(VOLUMES).resolve(dir.name))
            }
        }
        val created = mutableListOf<File>()
        val total = copies.sumOf { (from, _) -> countRegularFiles(from) }
        try {
            var count = 0
            if (total > 0) {
                migrationStatus.value = StorageMigrationProgress(title, "已校验 0 / $total 个文件", 0, total)
            }
            for ((from, to) in copies) copyVerified(from, to, created) {
                count++
                if (count == 1 || count == total || count % 10 == 0) {
                    migrationStatus.value = StorageMigrationProgress(
                        title = title,
                        detail = if (total > 0) "已校验 $count / $total 个文件" else "已校验 $count 个文件",
                        completed = count,
                        total = total.takeIf { it > 0 }
                    )
                }
            }
            migrationStatus.value = StorageMigrationProgress(
                title = title,
                detail = "正在完成切换…",
                completed = total.takeIf { it > 0 },
                total = total.takeIf { it > 0 }
            )
            save {
                if (target == content) remove(kind.name) else setProperty(kind.name, target.path)
                remove(key(kind))
            }
        } catch (e: Exception) {
            created.asReversed().forEach { it.delete() }
            throw e
        }
        var cleaned = true
        for ((from, _) in copies) {
            if (!runCatching { removeTree(from) }.getOrDefault(false)) cleaned = false
        }
        if (!cleaned) warnings += "迁移完成，部分旧文件未清理：$source"
        // 仅删除空父目录，保留仍在使用的分卷和所有权标记。
        if (volumesDir.isDirectory) volumesDir.delete()
        source.resolve("novel").takeIf { it.isDirectory }?.delete()
    }

    companion object {
        suspend fun open(config: File, content: File, images: File = content.resolve("images"),
                         volumes: List<File>? = null) = withContext(Dispatchers.IO) {
            LocalDirectories(config, content.canonicalFile, images.canonicalFile,
                volumes?.map { it.canonicalPath }?.distinct()).apply {
                for (kind in StorageKind.entries) {
                    try {
                        migrate(kind)
                    } catch (e: Exception) {
                        warnings += "${kind.title}迁移失败，保留原目录。重启会重试，可在存储与数据中取消。\n${e.message}"
                    } finally {
                        migrationStatus.value = null
                    }
                }
            }
        }
    }
}

internal const val MARKER = ".copymanga-owner"
internal fun verifyRoot(root: File, owner: String) {
    val marker = root.resolve(MARKER)
    check(root.canonicalFile == root && marker.isFile && marker.length() == owner.length.toLong() &&
        marker.readText() == owner) { "目录不可用或属于其他应用实例，请检查存储设备：$root" }
}
