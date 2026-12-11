package com.rchdliang.copymanga_neo.data.local.portable

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.HashingSink
import okio.Path
import okio.Path.Companion.toPath
import okio.use
import okio.SYSTEM
import okio.blackholeSink
import okio.buffer
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/** 仅路由本机物理文件；仓库、备份和 WebDAV 始终使用原有文档键。 */
internal class AppDocumentStorage(directory: String) : DocumentStorage {
    private val root = directory.toPath()
    private val stores = DocumentFolder.entries.associateWith { platformDocumentStorage((root / it.path).toString()) }
    @kotlin.concurrent.Volatile private var ready = false

    private suspend fun store(key: String): DocumentStorage {
        if (!ready) migrationLock.withLock {
            if (!ready) {
                withContext(Dispatchers.Default) { migrateLegacyDocuments(root) }
                ready = true
            }
        }
        return stores.getValue(DocumentFolder.forKey(key))
    }

    override suspend fun read(key: String) = store(key).read(key)
    override suspend fun write(key: String, value: String) = store(key).write(key, value)
    override suspend fun remove(key: String) = store(key).remove(key)
    override suspend fun size(key: String) = store(key).size(key)
    override suspend fun append(key: String, value: String) = store(key).append(key, value)
    override suspend fun readPrefix(key: String, maxChars: Int) = store(key).readPrefix(key, maxChars)

    private companion object {
        val migrationLock = Mutex()
    }
}

internal enum class DocumentFolder(val path: String, vararg val keys: String) {
    SETTINGS("settings"),
    READING("reading", libraryFile, annotationsFile, "reading-progress.json", "shelf-reading.json"),
    SYNC("sync", WEB_DAV_CHECKPOINT, WEB_DAV_RESTORED_GROUPS, "webdav-base-0.json", "webdav-base-1.json"),
    DOWNLOADS("downloads", comicIndex, "download-queue", "comic-partial-page-cleanup-v1"),
    EXPORTS("exports", "comic-export-task.json", "comic-export-progress.json", "comic-export-draft-index.json",
        "novel-illustration-export-index.json"),
    METADATA("metadata", "shared-public-theme-catalogs", "comic-card-metadata", "chinese-dictionary.json",
        "chinese-dictionary-1.1.9.json"),
    BACKUP("backup", PortableUserDataBackup.JOURNAL, "selective-restore.json", "selective-restore.unavailable.json",
        "selective-backup-staging.json");

    companion object {
        private val folders = entries.flatMap { folder -> folder.keys.map { it to folder } }.toMap()
        private val versionBackup = Regex("""\.before-v[1-9][0-9]*$""")
        private val draft = Regex("""(?:comic-export-draft|novel-illustration-export)-[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\.json""")

        fun forKey(key: String): DocumentFolder {
            val base = key.replace(versionBackup, "")
            return folders[base] ?: if (draft.matches(base)) EXPORTS else SETTINGS
        }
    }
}

private fun migrateLegacyDocuments(root: Path) {
    val fs = FileSystem.SYSTEM
    val settings = root / DocumentFolder.SETTINGS.path
    val previous = fs.metadataOrNull(settings) ?: return
    check(previous.isDirectory && previous.symlinkTarget == null) { "旧文档目录无效" }
    val staging = root / "migration-staging"
    for (old in fs.list(settings)) {
        val folder = DocumentFolder.forKey(old.name)
        if (folder == DocumentFolder.SETTINGS) continue
        val source = fs.metadata(old)
        check(source.isRegularFile && source.symlinkTarget == null) { "旧文档不是普通文件：${old.name}" }

        val destination = fs.documentDirectory(root / folder.path) / old.name
        val current = fs.metadataOrNull(destination)
        val originalHash = fs.fileSha256(old)
        if (current != null) {
            check(current.isRegularFile && current.symlinkTarget == null) { "目标文档不是普通文件：${old.name}" }
            if (source.size != current.size || fs.fileSha256(destination) != originalHash) {
                // 新位置已在使用。保存旧版原件，避免下次启动把已经删除或更新的数据恢复回来。
                val conflicts = fs.documentDirectory(root / "migration-conflicts")
                val group = fs.documentDirectory(conflicts / folder.path)
                val archive = fs.documentDirectory(group / originalHash) / old.name
                fs.publishVerified(old, archive, originalHash, staging)
            }
        } else {
            fs.publishVerified(old, destination, originalHash, staging)
        }
        fs.delete(old)
    }
    if (fs.metadataOrNull(staging)?.let { it.isDirectory && it.symlinkTarget == null } == true && fs.list(staging).isEmpty()) {
        fs.delete(staging)
    }
}

private fun FileSystem.documentDirectory(path: Path): Path {
    val metadata = metadataOrNull(path)
    if (metadata == null) createDirectory(path)
    else check(metadata.isDirectory && metadata.symlinkTarget == null) { "文档目录无效：${path.name}" }
    return path
}

/** 旧文件一直保留到副本完成校验并原子发布；固定暂存名允许下次启动重试。 */
private fun FileSystem.publishVerified(old: Path, target: Path, hash: String, staging: Path) {
    val existing = metadataOrNull(target)
    if (existing != null) {
        check(existing.isRegularFile && existing.symlinkTarget == null && fileSha256(target) == hash) {
            "迁移原件校验失败：${old.name}"
        }
        return
    }
    val stage = documentDirectory(staging) / old.name
    val partial = metadataOrNull(stage)
    check(partial == null || partial.isRegularFile && partial.symlinkTarget == null) { "文档迁移暂存路径无效" }
    copy(old, stage)
    openReadWrite(stage, mustExist = true).use { it.flush() }
    check(fileSha256(stage) == hash) { "文档迁移校验失败：${old.name}" }
    atomicMove(stage, target)
}

internal fun FileSystem.fileSha256(path: Path): String = HashingSink.sha256(blackholeSink()).use { sink ->
    source(path).buffer().use { it.readAll(sink) }
    sink.hash.hex()
}

/** 只扫描存放文档的已知目录，不递归扫描离线内容和缓存。 */
internal fun cleanExpiredDocumentTemps(root: String, nowMillis: Long = Clock.System.now().toEpochMilliseconds()) {
    val fs = FileSystem.SYSTEM
    val cutoff = nowMillis - 1.days.inWholeMilliseconds
    for (folder in DocumentFolder.entries) {
        val directory = root.toPath() / folder.path
        if (fs.metadataOrNull(directory)?.symlinkTarget != null) continue
        for (file in fs.listOrNull(directory).orEmpty()) {
            if (!DOCUMENT_TEMP.matches(file.name)) continue
            val metadata = fs.metadataOrNull(file) ?: continue
            val modified = metadata.lastModifiedAtMillis ?: continue
            if (metadata.isRegularFile && metadata.symlinkTarget == null && modified in 1..cutoff) fs.delete(file)
        }
    }
}

private val DOCUMENT_TEMP = Regex("""\.write-[0-9]{1,20}\.tmp""")
