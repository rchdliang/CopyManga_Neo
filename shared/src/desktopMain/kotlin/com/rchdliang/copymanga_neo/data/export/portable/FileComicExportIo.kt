package com.rchdliang.copymanga_neo.data.export.portable

import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.data.local.portable.platformDocumentStorage
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.FileAlreadyExistsException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.WRITE
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Real streaming ZIP/CBZ/image export. Source files are confined to the downloads directory. */
class FileComicExportIo(downloadDirectory: String, ownershipDirectory: String = File(downloadDirectory, ".export-ownership").path) : ComicExportIo {
    private val root = File(downloadDirectory).canonicalFile
    private val staging = DesktopExportStaging(platformDocumentStorage(ownershipDirectory))
    private fun file(location: String) = if (location.startsWith("file:")) File(URI(location)) else File(location)
    private fun source(location: String): File = file(location).canonicalFile.also {
        require(it.toPath().startsWith(root.toPath()) && it != root) { "图片路径不属于下载目录" }
        if (!it.isFile || it.length() <= 0) throw IOException("本地图片缺失")
    }
    private fun header(input: InputStream): ByteArray {
        val buffer = ByteArray(64); var used = 0
        while (used < buffer.size) {
            val count = input.read(buffer, used, buffer.size - used)
            if (count < 0) break
            used += count
        }
        return buffer.copyOf(used)
    }
    override suspend fun inspect(source: String): ComicExportPage = withContext(Dispatchers.IO) {
        val target = source(source)
        ComicExportPage(target.toURI().toString(), target.length(), target.inputStream().use { imageExtension(header(it)) })
    }
    private fun publishNew(staging: File, parent: File, name: String, isDirectory: Boolean): File {
        require(parent.isDirectory) { "请选择有效导出目录" }
        val extension = if (isDirectory) "" else name.substringAfterLast('.', "")
        val stem = if (extension.isEmpty()) name else name.removeSuffix(".$extension")
        var number = 1
        while (true) {
            val next = if (number == 1) name else "$stem ($number)" + if (extension.isEmpty()) "" else ".$extension"
            val target = File(parent, next)
            if (Files.exists(target.toPath(), NOFOLLOW_LINKS)) {
                number++
                continue
            }
            try {
                Files.move(staging.toPath(), target.toPath())
                return target
            } catch (_: FileAlreadyExistsException) {
                number++
            }
        }
    }
    override suspend fun write(
        unit: ExportUnit, destination: String, directory: Boolean, format: ComicExportFormat,
        onCreated: suspend (String) -> Unit, onBytes: suspend (Long) -> Unit, onChapter: (String) -> Unit
    ): ComicExportOutput = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        val selected = file(destination).absoluteFile
        val reservation = if (!directory) DesktopExportDestinations.claim(selected.toPath()) else null
        val chapter = if (format == ComicExportFormat.IMAGES) unit.chapters.single() else null
        val parent = if (directory && chapter != null) {
            fun childDirectory(parent: File, name: String): File {
                val child = File(parent, name).canonicalFile
                require(child.toPath().startsWith(parent.toPath())) { "导出目录无效" }
                if (!child.isDirectory && !child.mkdir()) throw IOException("无法创建导出目录")
                return child
            }
            val comic = childDirectory(selected, comicExportName(unit.comic))
            childDirectory(comic, exportGroupName(unit.comic, chapter.group))
        } else if (directory) selected else requireNotNull(reservation).path.parent.toFile()
        require(directory || chapter == null) { "原图导出需要选择目录" }
        val target = if (chapter != null) Files.createTempDirectory(parent.toPath(), ".copymanga-export-").toFile()
        else Files.createTempFile(parent.toPath(), ".copymanga-export-", ".tmp").toFile()
        val activeUri = target.toURI().toString()
        try {
            staging.begin(target.toPath(), chapter != null)
            onCreated(activeUri)
            if (format == ComicExportFormat.IMAGES) {
                for (chapter in unit.chapters) {
                    onChapter("${unit.comic.name}／${chapter.name}")
                    for ((index, page) in chapter.pages.withIndex()) {
                        val name = exportPageName(index, page)
                        staging.write(target.toPath(), name) {
                            Files.newOutputStream(target.toPath().resolve(name), WRITE, NOFOLLOW_LINKS).use { copy(page, it, onBytes) }
                        }
                    }
                }
                staging.write(target.toPath(), "manifest.json") {
                    Files.writeString(target.toPath().resolve("manifest.json"), exportManifest(unit), WRITE, NOFOLLOW_LINKS)
                }
            } else staging.write(target.toPath()) {
                ZipOutputStream(Files.newOutputStream(target.toPath(), WRITE, NOFOLLOW_LINKS).buffered(), Charsets.UTF_8).use { zip ->
                    zip.setLevel(0)
                    for (chapter in unit.chapters) {
                        onChapter("${unit.comic.name}／${chapter.name}")
                        for ((index, page) in chapter.pages.withIndex()) {
                            zip.putNextEntry(ZipEntry(exportArchivePageName(unit.comic, chapter, index, page, format)))
                            copy(page, zip, onBytes)
                            zip.closeEntry()
                        }
                    }
                    zip.putNextEntry(ZipEntry("manifest.json"))
                    zip.write(exportManifest(unit).encodeToByteArray()); zip.closeEntry()
                }
            }
            currentCoroutineContext().ensureActive()
            val output = if (reservation != null) {
                reservation.publish(target.toPath())
                reservation.path.toFile()
            } else {
                publishNew(target, parent, chapter?.let(::chapterExportName) ?: unit.name, chapter != null)
            }
            ComicExportOutput(unit.id, output.toURI().toString(), output.name, format.mimeType)
        } catch (failure: Throwable) {
            withContext(kotlinx.coroutines.NonCancellable) { delete(activeUri) }
            throw failure
        }
    }
    private suspend fun copy(page: ComicExportPage, output: OutputStream, onBytes: suspend (Long) -> Unit) {
        val file = source(page.source)
        if (file.length() != page.size) throw IOException("本地图片已变化，请重新选择章节")
        file.inputStream().buffered().use { input ->
            input.mark(64)
            if (imageExtension(header(input)) != page.extension) throw IOException("图片格式已变化")
            input.reset()
            val buffer = ByteArray(64 * 1024); var copied = 0L
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count); copied += count; onBytes(count.toLong())
            }
            if (copied != page.size) throw IOException("图片读取不完整：$copied/${page.size}")
        }
    }
    override suspend fun delete(uri: String): Boolean = withContext(Dispatchers.IO) {
        try { staging.cleanup(file(uri).toPath()) }
        catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
        catch (_: Exception) { false }
    }
}
