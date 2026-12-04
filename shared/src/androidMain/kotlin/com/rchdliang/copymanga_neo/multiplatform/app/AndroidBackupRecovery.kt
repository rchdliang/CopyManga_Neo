package com.rchdliang.copymanga_neo.multiplatform.app

import com.rchdliang.copymanga_neo.data.backup.backupJson
import com.rchdliang.copymanga_neo.data.download.portable.DownloadRecordsSnapshot
import com.rchdliang.copymanga_neo.data.local.portable.*
import com.rchdliang.copymanga_neo.data.repository.portable.SecureCredentialStorage
import com.rchdliang.copymanga_neo.data.storage.CacheStorage
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Older Android cloud backups paired the settings directory with no binary content.
 * A no-backup marker makes this check run once per installation, including a system restore. */
internal suspend fun reconcileAndroidBackup(root: File, noBackup: File, documents: DocumentStorage,
    cache: CacheStorage, credentials: SecureCredentialStorage): List<String> = withContext(Dispatchers.IO) {
    val marker = noBackup.resolve("offline-index-checked-v1")
    if (marker.exists()) return@withContext emptyList()
    val notices = mutableListOf<String>()
    try {
        val ticket = documents.read("selective-restore.json")
        if (ticket != null) {
            val parsed = backupJson.decodeFromString<RestoreTicket>(ticket)
            val id = UUID.fromString(parsed.id).toString()
            // A real staged restore owns both the index and its originals. Let normal recovery finish first.
            if (!Files.notExists(root.resolve("content/backup-work/$id").toPath())) {
                // Device-to-device transfers may have the ZIP and undo files, but never the source Keystore.
                // Use the existing encrypted-account unlock path after completing (or rolling back) other scopes.
                if (parsed.secureSessions && cache.sizeOrNull("backup-work/$id/incoming/accounts.enc") != null) {
                    val protected = credentials.backupRestore?.readEnvelope()
                    if (protected == null || protected == "{}") {
                        documents.write("selective-restore.json", backupJson.encodeToString(parsed.copy(secureSessions = false)))
                    }
                }
                return@withContext notices
            }
            documents.write("selective-restore.unavailable.json", ticket)
            documents.remove("selective-restore.json")
            notices += "系统恢复的备份任务缺少暂存文件，已保留现有数据。请重新选择原始备份。"
        }
        val raw = documents.read(comicIndex)
        if (raw != null) {
            val index = readBackupDocument<DownloadRecordsSnapshot>(comicIndex, raw)
            require(index.version == 1)
            val missing = index.chapters.filterValues { chapter ->
                chapter.imagePaths.isNotEmpty() && chapter.imagePaths.all { cache.sizeOrNull(it) == null }
            }
            if (missing.isNotEmpty()) {
                val remaining = index.chapters - missing.keys
                val affected = missing.values.mapTo(mutableSetOf()) { it.comicPathWord }
                val counts = remaining.values.groupingBy { it.comicPathWord }.eachCount()
                val comics = index.comics.filterKeys { it !in affected || it in counts }.mapValues { (path, comic) ->
                    if (path in affected) comic.copy(downloadedChapters = counts.getValue(path)) else comic
                }
                documents.write(comicIndex, backupDocument(comicIndex, index.copy(comics = comics,
                    chapters = remaining, comments = index.comments - missing.keys)))
                notices += "已清除 ${missing.size} 个缺少全部图片的离线章节记录，可重新下载。"
            }
        }
        marker.createNewFile()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        notices += "离线索引核对未完成，将在下次启动时重试。"
    }
    notices
}
