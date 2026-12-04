package com.rchdliang.copymanga_neo.data.export.portable

import com.rchdliang.copymanga_neo.data.download.portable.LocalDownloadAccess
import com.rchdliang.copymanga_neo.data.download.portable.use
import com.rchdliang.copymanga_neo.data.local.portable.DocumentStorage
import com.rchdliang.copymanga_neo.data.local.portable.DocumentStore
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.platform.PlatformIOException
import com.rchdliang.copymanga_neo.domain.repository.ComicExportRepository
import com.rchdliang.copymanga_neo.domain.repository.DownloadRepository
import com.rchdliang.copymanga_neo.domain.text.TraditionalChineseConverter
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

@Serializable
private data class DraftEntry(val id: String, val createdAt: Long)

/** One durable serial export job. Restart preserves successful outputs and marks unfinished work. */
class PortableComicExportRepository(
    private val downloads: DownloadRepository,
    private val io: ComicExportIo,
    private val storage: DocumentStorage,
    private val access: LocalDownloadAccess,
    private val scope: CoroutineScope,
    private val beforeStart: suspend () -> Unit = {},
    private val metadataConverter: suspend () -> TraditionalChineseConverter? = { null }
) : ComicExportRepository {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val tasks = ComicExportTaskStore(storage)
    private val draftIndex = DocumentStore(storage, "comic-export-draft-index.json", ListSerializer(DraftEntry.serializer()), emptyList())
    private val mutable = MutableStateFlow(ComicExportState())
    override val state = mutable.asStateFlow()
    private val mutableMessages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    override val messages = mutableMessages.asSharedFlow()
    private val commands = Mutex()
    private var work: Job? = null
    private val restoration = scope.async(Dispatchers.Default, start = CoroutineStart.LAZY) {
        try {
            mutable.value = tasks.restore()
            if (mutable.value.running) {
                cleanup()
                mutable.update { it.copy(status = ComicExportStatus.INTERRUPTED, current = "导出已中断，可重试未完成的文件") }
                persist()
            }
        } catch (cancel: CancellationException) { throw cancel }
        catch (error: Exception) {
            val message = "导出任务无法恢复，原记录已保留，导出操作已停用；修复存储后请重新启动"
            // This is an in-memory warning only. Never replace the unreadable document or delete outputs.
            mutable.update { it.copy(status = ComicExportStatus.INTERRUPTED, current = message, cleanupWarning = message) }
            throw PlatformIOException(message, error)
        }
    }
    override suspend fun awaitRestoration(): Result<Unit> = attempt { restoration.await() }
    private suspend fun persist() = tasks.save(mutable.value)

    override suspend fun prepare(request: ComicExportRequest): Result<ComicExportPlan> = attempt {
        restoration.await()
        val skipped = mutableListOf<String>()
        val found = mutableSetOf<String>()
        val comics = mutableListOf<ComicExportComic>()
        for (path in request.comics.distinct()) {
            currentCoroutineContext().ensureActive()
            val comic = prepareComic(path, request.chapters, found, skipped)
            if (comic != null) comics += comic
        }
        request.chapters?.minus(found)?.takeIf { it.isNotEmpty() }?.let { skipped += "${it.size} 个所选章节没有下载记录" }
        if (comics.isEmpty()) throw PlatformIOException("没有完整下载、可导出的章节")
        ComicExportPlan(comics, skipped)
    }

    // Keep the comic, chapter and page loops in separate coroutine state machines for Native Image.
    private suspend fun prepareComic(
        path: String, selectedChapters: Set<String>?, found: MutableSet<String>,
        skipped: MutableList<String>
    ): ComicExportComic? {
        val comic = downloads.getDownloadedComic(path)
        if (comic == null) {
            skipped += "$path：没有本地漫画记录"
            return null
        }
        val selected = downloads.getDownloadedChapters(path)
            .filter { selectedChapters == null || it.uuid in selectedChapters }
            .sortedWith(compareBy({ it.groupPathWord.orEmpty() }, { it.index }, { it.uuid }))
        val chapters = mutableListOf<ComicExportChapter>()
        for (chapter in selected) {
            found += chapter.uuid
            try {
                val verified = downloads.getDownloadedChapter(chapter.uuid)
                require(verified != null && verified.comicPathWord == path) { "图片未完整下载" }
                chapters += prepareChapter(verified)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                skipped += "${comic.name}／${chapter.name}：${error.message}"
            }
        }
        if (chapters.isEmpty()) return null
        return ComicExportComic(path, comic.name, comic.authorNames, chapters)
    }

    private suspend fun prepareChapter(chapter: DownloadedChapterInfo): ComicExportChapter {
        require(chapter.imageCount > 0 && chapter.imagePaths.size == chapter.imageCount) { "图片未完整下载" }
        val pages = ArrayList<ComicExportPage>(chapter.imageCount)
        for (source in chapter.imagePaths) {
            currentCoroutineContext().ensureActive()
            pages += io.inspect(source)
        }
        return ComicExportChapter(chapter.uuid, chapter.name, chapter.index, chapter.groupPathWord?.ifBlank { null } ?: "未分组", pages)
    }

    override suspend fun saveDraft(plan: ComicExportPlan, outputs: List<ComicExportOutput>): Result<String> = attempt {
        restoration.await()
        val id = Uuid.random().toString()
        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
        val cutoff = now - 7L * 24 * 60 * 60 * 1000
        val expired = mutableListOf<String>()
        storage.write("comic-export-draft-$id.json", json.encodeToString(ComicExportDraft.serializer(), ComicExportDraft(plan, outputs)))
        draftIndex.update { entries ->
            expired += entries.filter { it.createdAt < cutoff }.map { it.id }
            entries.filter { it.createdAt >= cutoff } + DraftEntry(id, now)
        }.getOrThrow()
        expired.forEach { storage.remove("comic-export-draft-$it.json") }
        id
    }
    override suspend fun readDraft(id: String): Result<ComicExportDraft?> = attempt {
        restoration.await()
        if (!Regex("[a-f0-9-]{36}").matches(id)) null
        else storage.read("comic-export-draft-$id.json")?.let { encoded ->
            val value = Json.parseToJsonElement(encoded).jsonObject
            if ("comics" in value) ComicExportDraft(json.decodeFromJsonElement(ComicExportPlan.serializer(), value))
            else json.decodeFromJsonElement(ComicExportDraft.serializer(), value)
        }
    }
    override suspend fun describeLocation(
        plan: ComicExportPlan, format: ComicExportFormat, previousOutputs: List<ComicExportOutput>
    ): ComicExportLocation? = withContext(Dispatchers.Default) {
        val remaining = remainingUnits(plan, format, previousOutputs).take(2).toList()
        remaining.firstOrNull()?.let {
            ComicExportLocation(format == ComicExportFormat.IMAGES || remaining.size > 1, it.name, format.mimeType)
        }
    }

    private suspend fun remainingUnits(
        plan: ComicExportPlan, format: ComicExportFormat, previousOutputs: List<ComicExportOutput>
    ): Sequence<ExportUnit> {
        val completed = previousOutputs.mapTo(HashSet()) { it.id }
        return exportUnits(plan, format, metadataConverter()).filter { it.id !in completed }
    }

    override suspend fun start(
        plan: ComicExportPlan, format: ComicExportFormat, destination: String, directory: Boolean,
        previousOutputs: List<ComicExportOutput>
    ): Result<Unit> = attempt {
        commands.withLock {
            restoration.await()
            check(!mutable.value.running) { "已有导出任务正在执行" }
            val units = mutableListOf<ExportUnit>()
            var totalBytes = 0L
            val chapterKeys = mutableListOf<String>()
            for (unit in remainingUnits(plan, format, previousOutputs)) {
                currentCoroutineContext().ensureActive()
                units += unit
                totalBytes += unit.bytes
                unit.chapters.mapTo(chapterKeys) { "${unit.comic.pathWord}/${it.uuid}" }
            }
            require(units.isNotEmpty()) { "所有文件已经导出完成" }
            require(directory || (units.size == 1 && format != ComicExportFormat.IMAGES)) { "批量导出需要选择目录" }
            require(destination.isNotBlank()) { "请选择保存位置" }
            tasks.prepareNewTask()
            val lease = access.export(chapterKeys)
            try {
                mutable.value = ComicExportState(
                    taskId = Uuid.random().toString(), status = ComicExportStatus.RUNNING,
                    plan = plan, format = format, destination = destination, directory = directory,
                    totalBytes = totalBytes, outputs = previousOutputs, current = "准备导出"
                )
                persist()
                beforeStart()
                // Enter the try/finally before returning, so even immediate cancellation releases the lease.
                work = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    lease.use {
                        try { execute(units) }
                        catch (cancel: CancellationException) {
                            withContext(NonCancellable) {
                                cleanup()
                                finish(ComicExportStatus.CANCELLED, "导出已取消")
                            }
                            throw cancel
                        } catch (error: Exception) {
                            cleanup()
                            finish(ComicExportStatus.INTERRUPTED, error.message ?: "导出失败")
                        }
                    }
                }
            } catch (error: Throwable) {
                withContext(NonCancellable) {
                    lease.release()
                    cleanup()
                    finish(ComicExportStatus.INTERRUPTED, error.message ?: "无法启动导出", announce = false)
                }
                throw error
            }
        }
    }
    private suspend fun execute(units: List<ExportUnit>) {
        var bytes = 0L
        var lastUpdate = TimeSource.Monotonic.markNow()
        for (unit in units) {
            currentCoroutineContext().ensureActive()
            try {
                val settings = mutable.value
                val output = io.write(unit, settings.destination, settings.directory, settings.format,
                    onCreated = { uri ->
                        mutable.update { it.copy(activeUri = uri) }
                        tasks.saveProgress(mutable.value)
                    },
                    onBytes = { count ->
                        bytes += count
                        if (lastUpdate.elapsedNow().inWholeMilliseconds >= 300) {
                            mutable.update { it.copy(processedBytes = bytes) }
                            lastUpdate = TimeSource.Monotonic.markNow()
                        }
                    }, onChapter = { name -> mutable.update { it.copy(current = name) } })
                mutable.update { it.copy(activeUri = null, processedBytes = bytes, outputs = it.outputs + output) }
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) {
                cleanup()
                mutable.update { it.copy(processedBytes = bytes, failures = it.failures + ComicExportFailure(unit.id, unit.name, error.message ?: "写入失败")) }
            }
            tasks.saveProgress(mutable.value)
        }
        withContext(NonCancellable) { finish(ComicExportStatus.COMPLETED, "导出完成") }
    }
    private suspend fun cleanup() {
        val uri = mutable.value.activeUri ?: return
        val deleted = try { io.delete(uri) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { false }
        mutable.update { it.copy(activeUri = null, cleanupWarning = if (deleted) it.cleanupWarning else "无法清理未完成文件，请手动删除：$uri") }
    }
    private suspend fun finish(status: ComicExportStatus, message: String, announce: Boolean = true) {
        val terminal = mutable.value.copy(status = status, current = message)
        val saved = try {
            tasks.save(terminal)
            terminal
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            terminal.copy(cleanupWarning = listOfNotNull(terminal.cleanupWarning, "导出状态保存失败：${error.message}").joinToString("；"))
        }
        mutable.value = saved
        if (announce) mutableMessages.tryEmit(saved.resultMessage())
    }
    override fun cancel() {
        scope.launch {
            awaitRestoration().fold(
                onSuccess = { commands.withLock { work?.cancel(CancellationException("用户取消导出")) } },
                onFailure = { mutableMessages.tryEmit(it.message ?: "导出任务无法恢复，请修复存储后重新启动") }
            )
        }
    }
    override suspend fun dismiss(): Result<Unit> = attempt {
        commands.withLock {
            restoration.await()
            if (!mutable.value.running) { mutable.value = ComicExportState(); persist() }
        }
    }
    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = withContext(Dispatchers.Default) {
        try { Result.success(block()) }
        catch (cancel: CancellationException) { throw cancel }
        catch (error: Exception) { Result.failure(error) }
    }
}
