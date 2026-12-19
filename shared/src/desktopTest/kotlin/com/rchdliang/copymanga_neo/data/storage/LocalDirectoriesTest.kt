package com.rchdliang.copymanga_neo.data.storage

import com.rchdliang.copymanga_neo.domain.repository.StorageKind.*
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class LocalDirectoriesTest {
    private fun scenario(block: suspend (File) -> Unit) = runTest {
        val root = Files.createTempDirectory("storage-test").toFile().canonicalFile
        try { block(root) } finally { root.deleteRecursively() }
    }

    private suspend fun File.open() = LocalDirectories.open(resolve("config"), resolve("content"), resolve("coil"))

    @Test fun independentMovesAndReturnToDefault() = scenario { root ->
        val original = root.open()
        val files = original.storage(root.path)
        val text = "text".toByteArray()
        val offline = """{"download_requested":true}""".toByteArray()
        files.write("downloads/chapter/page", text)
        files.write("$VOLUMES/a/manifest.json", offline)
        files.write("$VOLUMES/b/manifest.json", "{}".toByteArray())
        files.write("$VOLUMES/b/text", text)
        files.write("backup-work/keep", text)
        val images = assertNotNull(original.imageDirectoryOrNull())
        images.mkdirs()
        images.resolve("journal").writeBytes(text)
        original.schedule(CACHE, root.path)
        original.schedule(DOWNLOAD, root.path)
        files.write("home/summary.json", text)
        val moved = root.open()
        assertTrue(moved.warnings.isEmpty(), moved.warnings.toString())
        assertTrue(assertNotNull(moved.imageDirectoryOrNull()).resolve("journal").exists())
        assertTrue(moved.downloadDirectory.resolve("chapter/page").exists())
        assertTrue(root.resolve("content/backup-work/keep").exists())
        val cache = File(moved.folder(CACHE).current)
        val downloads = File(moved.folder(DOWNLOAD).current)
        assertTrue(cache.resolve("home/summary.json").exists())
        assertTrue(cache.resolve("$VOLUMES/b/text").exists())
        assertTrue(downloads.resolve("$VOLUMES/a/manifest.json").exists())
        val split = moved.storage(root.path)
        assertEquals(setOf("$VOLUMES/a", "$VOLUMES/b"), split.childDirectories(VOLUMES).toSet())
        split.write("$VOLUMES/b/manifest.json", offline)
        assertTrue(downloads.resolve("$VOLUMES/b/text").exists())
        assertFalse(cache.resolve("$VOLUMES/b").exists())
        moved.schedule(DOWNLOAD, null)
        val partial = root.open()
        assertEquals(cache.path, partial.folder(CACHE).current)
        assertContentEquals(text, partial.storage(root.path).read("$VOLUMES/b/text", 20))
        partial.schedule(CACHE, null)
        val restored = root.open()
        assertTrue(restored.warnings.isEmpty(), restored.warnings.toString())
        assertTrue(restored.folder(CACHE).isDefault && restored.folder(DOWNLOAD).isDefault)
        assertContentEquals(text, restored.storage(root.path).read("downloads/chapter/page", 20))
        assertTrue(images.resolve("journal").exists())
        restored.schedule(CACHE, root.path)
        restored.schedule(DOWNLOAD, root.path)
        assertTrue(root.open().warnings.isEmpty())
    }

    @Test fun missingVolumeDoesNotSilentlyRecreateDownloads() = scenario { root ->
        val first = root.open()
        first.schedule(DOWNLOAD, root.path)
        val moved = root.open()
        val volume = File(moved.folder(DOWNLOAD).current)
        assertTrue(volume.renameTo(root.resolve("detached")))
        val files = root.open().storage(root.path)
        assertFails { files.write("downloads/new", byteArrayOf(1)) }
        assertFalse(volume.exists())
        files.write("home/summary.json", byteArrayOf(2))
    }

    @Test fun conflictKeepsBothCopiesAndCanCancel() = scenario { root ->
        val original = root.open()
        original.storage(root.path).write("downloads/page", byteArrayOf(1))
        original.schedule(DOWNLOAD, root.path)
        val other = File(original.folder(DOWNLOAD).pending!!).resolve("downloads/page")
        other.parentFile!!.mkdirs()
        other.writeBytes(byteArrayOf(2))
        val failed = root.open()
        assertTrue(failed.warnings.isNotEmpty())
        assertContentEquals(byteArrayOf(1), failed.storage(root.path).read("downloads/page", 2))
        assertContentEquals(byteArrayOf(2), other.readBytes())
        failed.cancel(DOWNLOAD)
        assertNull(root.open().folder(DOWNLOAD).pending)
    }
}
