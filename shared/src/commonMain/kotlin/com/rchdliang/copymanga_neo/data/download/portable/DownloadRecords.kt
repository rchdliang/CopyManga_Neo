package com.rchdliang.copymanga_neo.data.download.portable

import com.rchdliang.copymanga_neo.data.local.portable.DocumentStorage
import com.rchdliang.copymanga_neo.data.local.portable.DocumentStore
import com.rchdliang.copymanga_neo.data.storage.CacheStorage
import com.rchdliang.copymanga_neo.domain.model.DownloadedChapterComments
import com.rchdliang.copymanga_neo.domain.model.DownloadedChapterInfo
import com.rchdliang.copymanga_neo.domain.model.DownloadedComicInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Serializable
internal data class DownloadedChapterRecord(
    val uuid: String, val comicPathWord: String, val name: String, val index: Int,
    val imageCount: Int, val imagePaths: List<String>, val status: String, val downloadAt: Long,
    val groupPathWord: String? = null, val prevChapter: String? = null, val nextChapter: String? = null
)

@Serializable
internal data class DownloadRecordsSnapshot(
    val version: Int = 1,
    val comics: Map<String, DownloadedComicInfo> = emptyMap(),
    val chapters: Map<String, DownloadedChapterRecord> = emptyMap(),
    val comments: Map<String, DownloadedChapterComments> = emptyMap()
)

/** Atomic metadata commits occur only after all image files have been published successfully. */
class DownloadRecords(storage: DocumentStorage, private val cache: CacheStorage) {
    private val document = DocumentStore(storage, "download-records", DownloadRecordsSnapshot.serializer(), DownloadRecordsSnapshot())
    private val loadMutex = Mutex()
    private val commentChanges = Mutex()
    private val unreadableChapters = MutableStateFlow(emptySet<String>())
    private var ready = false
    suspend fun awaitReady() = ensureReady()
    private suspend fun ensureReady() = loadMutex.withLock {
        if (!ready) {
            try {
                document.load().getOrThrow()
                val snapshot = document.state.value
                check(snapshot.version == 1) { "不支持的下载记录版本" }
                if (snapshot.comments.isNotEmpty()) {
                    // The released inline index stays authoritative until every sidecar is durable.
                    // Restarting after an interrupted copy can therefore replay the migration.
                    for ((id, comments) in snapshot.comments) {
                        val chapter = requireNotNull(snapshot.chapters[id]) { "离线评论缺少所属章节" }
                        cache.write(chapter.commentsPath(), comments.fileBytes())
                    }
                    document.update { it.copy(comments = emptyMap()) }.getOrThrow()
                }
                ready = true
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (error: Exception) {
                throw com.rchdliang.copymanga_neo.domain.platform.PlatformIOException(
                    "本地漫画下载记录无法读取，原数据已保留；修复存储后请重新启动", error)
            }
        }
    }
    internal fun getAllComics(): Flow<List<DownloadedComicInfo>> = flow {
        ensureReady()
        emitAll(document.state.map { it.comics }.distinctUntilChanged().map { comics ->
            comics.values.sortedByDescending { it.downloadAt }
        })
    }
    internal fun getAllChapters(): Flow<List<DownloadedChapterRecord>> = flow {
        ensureReady(); emitAll(document.state.map { it.chapters }.distinctUntilChanged().map { it.values.toList() })
    }
    /** Opening a book list uses the published index. A failed targeted read updates the list. */
    internal fun publishedChapters(): Flow<List<DownloadedChapterRecord>> =
        combine(getAllChapters(), unreadableChapters) { chapters, unreadable ->
            chapters.filter { isPublished(it, unreadable) }
        }.distinctUntilChanged()

    private fun isPublished(chapter: DownloadedChapterRecord, unreadable: Set<String>) =
        chapter.status == "downloaded" && chapter.imageCount > 0 && chapter.imageCount == chapter.imagePaths.size &&
            chapter.uuid !in unreadable

    internal suspend fun listedChapters(path: String): List<DownloadedChapterRecord> =
        getChaptersOnce(path).filter { isPublished(it, unreadableChapters.value) }
    internal fun observeVerifiedChapterUuids(path: String): Flow<Set<String>> =
        publishedChapters()
            .map { chapters -> chapters.filter { it.comicPathWord == path }.mapTo(mutableSetOf()) { it.uuid } }
            .distinctUntilChanged()

    internal suspend fun getComic(path: String): DownloadedComicInfo? {
        ensureReady(); return document.state.value.comics[path]
    }
    internal suspend fun insertComic(comic: DownloadedComicInfo) {
        ensureReady()
        document.update { it.copy(comics = it.comics + (comic.pathWord to comic)) }.getOrThrow()
    }
    internal suspend fun updateChapterCount(path: String, count: Int) {
        ensureReady()
        document.update { state ->
            val comic = state.comics[path] ?: return@update state
            state.copy(comics = state.comics + (path to comic.copy(downloadedChapters = count)))
        }.getOrThrow()
    }
    internal suspend fun deleteComic(path: String) {
        ensureReady()
        commentChanges.withLock {
            val chapters = getChaptersOnce(path)
            chapters.forEach { cache.remove(it.commentsPath()) }
            document.update { it.copy(comics = it.comics - path, chapters = it.chapters.filterValues { c -> c.comicPathWord != path }) }.getOrThrow()
            unreadableChapters.update { it - chapters.map { chapter -> chapter.uuid }.toSet() }
        }
    }
    internal suspend fun getChaptersOnce(path: String): List<DownloadedChapterRecord> {
        ensureReady(); return document.state.value.chapters.values.filter { it.comicPathWord == path }.sortedBy { it.index }
    }
    internal suspend fun getChapter(uuid: String): DownloadedChapterRecord? {
        ensureReady(); return document.state.value.chapters[uuid]
    }
    internal suspend fun getChapterUuids(path: String): List<String> = getChaptersOnce(path).map { it.uuid }
    internal suspend fun insertChapter(chapter: DownloadedChapterRecord) {
        check(hasCompleteFiles(chapter)) { "章节文件不完整，不能提交本地记录" }
        ensureReady()
        document.update { it.copy(chapters = it.chapters + (chapter.uuid to chapter)) }.getOrThrow()
        unreadableChapters.update { it - chapter.uuid }
    }
    internal suspend fun deleteChaptersByComic(path: String) {
        deleteChaptersByUuids(getChapterUuids(path))
    }
    internal suspend fun deleteChaptersByUuids(uuids: List<String>) {
        val removed = uuids.toSet()
        ensureReady()
        commentChanges.withLock {
            removed.mapNotNull { document.state.value.chapters[it] }.forEach { cache.remove(it.commentsPath()) }
            document.update { it.copy(chapters = it.chapters - removed) }.getOrThrow()
            unreadableChapters.update { it - removed }
        }
    }
    internal suspend fun updateMetadata(path: String, uuid: String, name: String, index: Int, group: String, prev: String?, next: String?) {
        ensureReady()
        document.update { state ->
            val old = state.chapters[uuid]?.takeIf { it.comicPathWord == path } ?: return@update state
            state.copy(chapters = state.chapters + (uuid to old.copy(name = name, index = index, groupPathWord = group, prevChapter = prev, nextChapter = next)))
        }.getOrThrow()
    }
    internal suspend fun hasCompleteFiles(chapter: DownloadedChapterRecord): Boolean {
        val complete = chapter.status == "downloaded" && chapter.imageCount > 0 &&
            chapter.imagePaths.size == chapter.imageCount && chapter.imagePaths.distinct().size == chapter.imageCount &&
            chapter.imagePaths.all { path ->
                try { cache.hasCompleteDownloadPage(path, cache.size(path)) }
                catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                catch (_: Exception) { false }
            }
        unreadableChapters.update { known ->
            if (document.state.value.chapters[chapter.uuid] != chapter || complete == (chapter.uuid !in known)) known
            else if (complete) known - chapter.uuid else known + chapter.uuid
        }
        return complete
    }

    internal suspend fun readComments(uuid: String): DownloadedChapterComments? {
        ensureReady()
        return commentChanges.withLock {
            document.state.value.chapters[uuid]?.takeIf { isPublished(it, unreadableChapters.value) }
                ?.let { cache.readChapterComments(it) }
        }
    }
    internal suspend fun saveComments(uuid: String, comments: DownloadedChapterComments) {
        ensureReady()
        commentChanges.withLock {
            val chapter = document.state.value.chapters[uuid] ?: error("请先下载章节图片")
            // The download verifies the target chapter before fetching comments. Page checkpoints
            // need only confirm that deletion or a known broken chapter did not invalidate it.
            check(isPublished(chapter, unreadableChapters.value)) { "请先下载章节图片" }
            cache.write(chapter.commentsPath(), comments.fileBytes())
        }
    }

    internal suspend fun toInfo(chapter: DownloadedChapterRecord): DownloadedChapterInfo = DownloadedChapterInfo(
        chapter.uuid, chapter.comicPathWord, chapter.name, chapter.index, chapter.imageCount,
        chapter.imagePaths.map { cache.imageLocation(it) }, chapter.groupPathWord, chapter.prevChapter, chapter.nextChapter
    )
}
