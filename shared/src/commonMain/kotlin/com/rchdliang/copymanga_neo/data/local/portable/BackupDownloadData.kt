package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.data.backup.*
import com.rchdliang.copymanga_neo.data.download.portable.*
import com.rchdliang.copymanga_neo.data.export.portable.StreamingZip
import com.rchdliang.copymanga_neo.data.novel.portable.cache.VerifiedPortableNovelCache
import com.rchdliang.copymanga_neo.data.storage.CacheStorage
import com.rchdliang.copymanga_neo.domain.repository.*
import kotlinx.serialization.json.*
import kotlinx.serialization.Serializable
import com.rchdliang.copymanga_neo.domain.model.DownloadedComicInfo
import com.rchdliang.copymanga_neo.domain.model.DownloadedChapterComments
import com.rchdliang.copymanga_neo.domain.reading.ReadingContentHash

internal const val comicIndex = "download-records"
@Serializable
private data class ComicBackupIndex(val comics: Map<String, DownloadedComicInfo>, val chapters: List<String>)
@Serializable
private data class ChapterBackup(val record: DownloadedChapterRecord, val comments: DownloadedChapterComments? = null)
private fun chapterMember(id: String) = "chapters/${ReadingContentHash.sha256(id.encodeToByteArray())}.json"
internal val chapterMemberPattern = Regex("chapters/[0-9a-f]{64}\\.json")
private val comicAsset = Regex("downloads/[0-9a-f]{64}/[0-9a-f]{64}/[0-9]{3,10}\\.[a-z0-9]{1,8}(\\.complete)?")
private val novelAsset = Regex("novel/shared-volumes/[0-9a-f]{64}/(manifest\\.json|text\\.[0-9a-f]{64}\\.txt|[0-9a-f]{64}\\.img)")
internal fun assetScope(path: String): BackupScope? = when {
    comicAsset.matches(path) -> BackupScope.COMICS
    novelAsset.matches(path) -> BackupScope.NOVELS
    else -> null
}

internal class BackupCache(private val base: CacheStorage, private val prefix: String) : CacheStorage {
    private fun full(path: String) = if (path.isEmpty()) prefix else "$prefix/$path"
    override suspend fun read(path: String, limit: Int) = base.read(full(path), limit)
    override suspend fun write(path: String, bytes: ByteArray) = base.write(full(path), bytes)
    override suspend fun remove(path: String) = base.remove(full(path))
    override suspend fun list(prefix: String) = base.list(full(prefix)).map { it.removePrefix("${this.prefix}/") }
    override suspend fun size(path: String) = base.size(full(path))
    override suspend fun availableBytes() = base.availableBytes()
    override suspend fun imageLocation(path: String) = base.imageLocation(full(path))
}

internal data class DownloadChanges(val documents: Map<String, String?>, val files: Map<String, Boolean>)

internal class BackupDownloadData(
    private val documents: DocumentStorage, private val files: CacheStorage,
    private val novels: VerifiedPortableNovelCache, private val access: LocalDownloadAccess
) {
    private suspend fun records() = documents.read(comicIndex)?.let {
        readBackupDocument<DownloadRecordsSnapshot>(comicIndex, it)
    } ?: DownloadRecordsSnapshot()

    private fun pages(index: DownloadRecordsSnapshot): Set<String> {
        require(index.version == 1 && index.comics.all { (id, b) -> id.isNotBlank() && id == b.pathWord })
        require(index.comments.keys.all { it in index.chapters })
        val result = mutableSetOf<String>()
        for ((id, chapter) in index.chapters) {
            require(id == chapter.uuid && id.isNotBlank() && chapter.comicPathWord in index.comics &&
                chapter.status == "downloaded" && chapter.imageCount > 0 && chapter.imageCount == chapter.imagePaths.size)
            val prefix = downloadChapterPrefix(chapter.comicPathWord, id)
            chapter.imagePaths.forEachIndexed { i, path ->
                require(comicAsset.matches(path) && !path.endsWith(".complete") &&
                    path.substringBeforeLast('.') == prefix + i.toString().padStart(3, '0') && result.add(path)) {
                    "漫画章节与图片清单不匹配"
                }
            }
        }
        return result
    }

    suspend fun exportComics(zip: StreamingZip) {
        val initial = records()
        access.export(initial.comics.keys.map { "$it/" }).use {
            val snapshot = records()
            check(snapshot.comics.keys == initial.comics.keys) { "下载列表已改变，请重新备份" }
            val paths = pages(snapshot)
            val index = ComicBackupIndex(snapshot.comics, snapshot.chapters.keys.toList())
            zip.put("comics.json", backupJson.encodeToString(index).encodeToByteArray())
            for ((id, chapter) in snapshot.chapters) {
                val record = ChapterBackup(chapter, snapshot.comments[id])
                zip.put(chapterMember(id), backupJson.encodeToString(record).encodeToByteArray())
            }
            for (path in paths) {
                val bytes = requireNotNull(files.read(path, memberLimit)) { "已下载漫画缺少图片" }
                require(bytes.isNotEmpty()) { "已下载漫画图片为空" }
                zip.put("files/$path", bytes)
                files.read("$path.complete", 256)?.let { zip.put("files/$path.complete", it) }
            }
        }
    }

    suspend fun exportNovels(zip: StreamingZip) {
        novels.withDownloadFiles { units ->
            zip.put("novels.json", backupJson.encodeToString(units.keys.sorted()).encodeToByteArray())
            for (paths in units.values) for (path in paths) {
                val bytes = requireNotNull(files.read(path, memberLimit)) { "已下载小说缺少文件" }
                zip.put("files/$path", if (path.endsWith("/manifest.json")) novels.backupManifest(bytes) else bytes)
            }
        }
    }

    suspend fun validateComics(stage: CacheStorage): DownloadRecordsSnapshot {
        val header = backupJson.decodeFromString<ComicBackupIndex>(stage.json("comics.json"))
        val paths = header.chapters.associateWith(::chapterMember)
        require(header.chapters.size == paths.size && paths.values.toSet() == stage.list("chapters").toSet()) {
            "备份的漫画章节清单不完整"
        }
        val chapters = mutableMapOf<String, DownloadedChapterRecord>()
        val comments = mutableMapOf<String, DownloadedChapterComments>()
        for ((id, name) in paths) {
            val part = backupJson.decodeFromString<ChapterBackup>(stage.json(name))
            require(part.record.uuid == id)
            chapters[id] = part.record
            part.comments?.let { comments[id] = it }
        }
        val index = DownloadRecordsSnapshot(comics = header.comics, chapters = chapters, comments = comments)
        val referenced = pages(index)
        val present = stage.list("downloads").toSet()
        require(present.filterNot { it.endsWith(".complete") }.toSet() == referenced &&
            present.all { it.removeSuffix(".complete") in referenced }) { "漫画索引与备份文件不一致" }
        for (path in referenced) {
            require(stage.size(path) > 0)
            if ("$path.complete" in present) {
                val r = requireNotNull(stage.read("$path.complete", 256)).decodeToString().lines()
                require(r.size == 3 && r[0] == "1" && r[1].matches(Regex("[0-9a-f]{64}")) && r[2].toLongOrNull() == stage.size(path)) {
                    "下载图片回执与文件不匹配"
                }
            }
        }
        return index
    }

    suspend fun validateNovels(stage: CacheStorage): Map<String, List<String>> {
        val requested = backupJson.decodeFromString<List<String>>(stage.json("novels.json"))
        return VerifiedPortableNovelCache(stage).withDownloadFiles { units ->
            require(requested.size == units.size && requested.toSet() == units.keys &&
                stage.list("novel").toSet() == units.values.flatten().toSet()) { "小说索引与正文、插图不一致" }
            units
        }
    }

    suspend fun changes(stage: CacheStorage, choices: Map<BackupScope, RestoreMode>,
        composeFile: suspend (String, ByteArray) -> Unit): DownloadChanges {
        val documents = mutableMapOf<String, String?>()
        val assets = mutableMapOf<String, Boolean>()
        choices[BackupScope.COMICS]?.let { mode ->
            val incoming = validateComics(stage)
            val local = records()
            val before = pages(local)
            val selected = incoming.chapters.filter { (id, chapter) ->
                val duplicate = local.chapters[id]
                require(duplicate == null || duplicate.comicPathWord == chapter.comicPathWord) { "漫画章节身份冲突" }
                mode == RestoreMode.REPLACE || duplicate == null || duplicate.imagePaths.any { (files.sizeOrNull(it) ?: 0L) == 0L }
            }
            val replaced = if (mode == RestoreMode.REPLACE) before else local.chapters
                .filterKeys { it in selected }.values.flatMap { it.imagePaths }.toSet()
            for (path in replaced) { assets[path] = false; assets["$path.complete"] = false }
            val stagedPaths = stage.list("downloads").toHashSet()
            for (chapter in selected.values) for (path in chapter.imagePaths) {
                assets[path] = true
                if ("$path.complete" in stagedPaths) assets["$path.complete"] = true
            }
            val after = if (mode == RestoreMode.REPLACE) incoming else {
                val chapters = local.chapters + selected
                DownloadRecordsSnapshot(comics = incoming.comics + local.comics, chapters = chapters,
                    comments = incoming.comments + local.comments + incoming.comments.filterKeys { it in selected })
            }
            val counts = after.chapters.values.groupingBy { it.comicPathWord }.eachCount()
            documents[comicIndex] = backupDocument(comicIndex, after.copy(comics = after.comics.mapValues { (id, comic) ->
                comic.copy(downloadedChapters = counts[id] ?: 0)
            }))
        }
        choices[BackupScope.NOVELS]?.let { mode ->
            val incoming = validateNovels(stage)
            novels.withDownloadFiles(include = incoming.keys) { local ->
                if (mode == RestoreMode.REPLACE) local.values.flatten().forEach { assets[it] = false }
                for ((id, paths) in incoming) {
                    val current = local[id]
                    if (mode == RestoreMode.MERGE && current != null) {
                        val manifest = "$id/manifest.json"
                        val old = requireNotNull(files.read(manifest, memberLimit))
                        val merged = novels.mergeBackupManifest(old, requireNotNull(stage.read(manifest, memberLimit)))
                        if (merged != null) {
                            if (!old.contentEquals(merged.first)) {
                                composeFile(manifest, merged.first)
                                assets[manifest] = true
                            }
                            merged.second.forEach { assets["$id/$it.img"] = true }
                            continue
                        }
                        // A downloaded local revision wins. A passive reading cache can be promoted
                        // by importing the downloaded revision that the user actually selected.
                        if (backupJson.parseToJsonElement(old.decodeToString()).jsonObject["download_requested"]?.jsonPrimitive?.booleanOrNull == true) continue
                    }
                    current?.forEach { assets[it] = false }
                    paths.forEach { assets[it] = true }
                }
            }
        }
        return DownloadChanges(documents, assets)
    }
}

internal suspend fun CacheStorage.json(path: String): String =
    requireNotNull(read(path, memberLimit)) { "备份缺少数据" }.decodeToString(throwOnInvalidSequence = true)
