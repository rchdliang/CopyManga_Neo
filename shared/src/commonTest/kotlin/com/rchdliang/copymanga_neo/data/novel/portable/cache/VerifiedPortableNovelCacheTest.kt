package com.rchdliang.copymanga_neo.data.novel.portable.cache

import com.rchdliang.copymanga_neo.data.storage.CacheStorage
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import com.rchdliang.copymanga_neo.domain.platform.PlatformIOException
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class VerifiedPortableNovelCacheTest {
    private class Files : CacheStorage {
        val data = mutableMapOf<String, ByteArray>()
        val reads = mutableListOf<String>()
        val recursiveLists = mutableListOf<String>()
        val sizes = mutableListOf<String>()
        val directories = mutableSetOf<String>()
        var rejectManifest = false
        var denyImageLocation = false
        override suspend fun read(path: String, limit: Int): ByteArray? = data[path]?.copyOf()?.also {
            reads += path
            if (it.size > limit) throw PlatformIOException("too large")
        }
        override suspend fun write(path: String, bytes: ByteArray) {
            if (rejectManifest && path.endsWith("/manifest.json")) throw PlatformIOException("disk full")
            data[path] = bytes.copyOf()
            directories += path.substringBeforeLast('/')
        }
        override suspend fun childDirectories(prefix: String) = directories.filter { it.substringBeforeLast('/') == prefix }
        override suspend fun list(prefix: String): List<String> {
            recursiveLists += prefix
            return data.keys.filter { prefix.isEmpty() || it == prefix || it.startsWith("$prefix/") }
        }
        override suspend fun remove(path: String) { data.keys.filter { it == path || it.startsWith("$path/") }.toList().forEach(data::remove) }
        override suspend fun size(path: String): Long {
            sizes += path
            return data.getValue(path).size.toLong()
        }
        override suspend fun availableBytes() = 1_000_000L
        override suspend fun imageLocation(path: String): String {
            if (denyImageLocation) throw PlatformIOException("temporarily unavailable")
            return "memory://$path"
        }
    }
    private val mode = RequestMode.WEB
    private fun metadata(image: Boolean = false) = """{"book":{"path_word":"book","name":"标题","author":[]},"volume":{"id":"v1","name":"第一卷","txt_encoding":"UTF-8","contents":[{"content_type":1,"name":"章","start_lines":0,"end_lines":1}${if (image) ",{\"content_type\":2,\"name\":\"插图\",\"start_lines\":0,\"end_lines\":1,\"content\":\"https://example.org/image\"}" else ""}]}}"""

    @Test
    fun failedManifestPublishKeepsPreviousReadableRevision() = runTest {
        val files = Files(); val cache = VerifiedPortableNovelCache(files)
        cache.publish(mode, "owner", "book", "v1", metadata(), "旧正文".encodeToByteArray())
        files.rejectManifest = true
        assertFailsWith<PlatformIOException> {
            cache.publish(mode, "owner", "book", "v1", metadata(), "新正文".encodeToByteArray())
        }
        files.rejectManifest = false
        assertEquals(listOf("旧正文"), cache.read(mode, "owner", "book", "v1")!!.document.lines)
    }
    @Test
    fun malformedTextDoesNotPublishAndPublicCacheIsSharedAcrossAccountsAndModes() = runTest {
        val files = Files(); val cache = VerifiedPortableNovelCache(files)
        assertFailsWith<CharacterCodingException> {
            cache.publish(mode, "owner", "book", "v1", metadata(), byteArrayOf(0xc3.toByte(), 0x28))
        }
        assertTrue(files.data.isEmpty())
        cache.publish(mode, "owner", "book", "v1", metadata(), "正文".encodeToByteArray())
        assertEquals(listOf("正文"), cache.read(mode, "someone-else", "book", "v1")!!.document.lines)
        assertEquals(listOf("正文"), cache.read(RequestMode.OFFICIAL_APP, "owner", "book", "v1")!!.document.lines)
        assertEquals(1, cache.list().size)
    }
    @Test
    fun illustrationBatchReadsOnlyNewImagesAfterTheInitialVerification() = runTest {
        val files = Files()
        val cache = VerifiedPortableNovelCache(files)
        val original = metadata(true)
        val withTwoImages = original.replace("}]}}", "},{\"content_type\":2,\"start_lines\":0,\"end_lines\":1,\"content\":\"https://example.org/second\"}]}}")
        cache.publish(mode, "guest", "book", "v1", withTwoImages, "正文".encodeToByteArray())
        val writer = cache.imageWriter("book", "v1")
        writer.write("https://example.org/image", byteArrayOf(1))
        files.reads.clear()
        val complete = writer.write("https://example.org/second", byteArrayOf(2))
        assertTrue(complete.offlineReady)
        assertEquals(1, files.reads.count { it.endsWith(".img") })
        assertFalse(files.reads.any { it.endsWith(".txt") })
    }

    @Test
    fun listsReadOnlyManifestsAndBackupVerifiesSelectedImages() = runTest {
        val files = Files(); val cache = VerifiedPortableNovelCache(files)
        assertFalse(cache.publish(mode, "owner", "book", "v1", metadata(true), "正文".encodeToByteArray()).offlineReady)
        val cached = cache.writeImage(mode, "owner", "book", "v1", "https://example.org/image", byteArrayOf(1, 2, 3))
        assertTrue(cached.offlineReady)
        val shared = cache.read(RequestMode.OFFICIAL_APP, "another-account", "book", "v1")!!
        assertEquals(cached.cachedImages, shared.cachedImages)
        cache.markDownloadRequested(RequestMode.OFFICIAL_APP, "another-account", "book", "v1")
        files.reads.clear()
        files.recursiveLists.clear()
        files.sizes.clear()
        val entry = cache.list().single()
        assertTrue(files.reads.all { it.endsWith("/manifest.json") })
        assertTrue(files.recursiveLists.isEmpty())
        assertTrue(files.sizes.isEmpty())
        files.reads.clear()
        assertEquals(0, cache.usage().volumes)
        assertTrue(files.reads.all { it.endsWith("/manifest.json") })
        assertTrue(entry.downloadRequested)
        assertEquals(1, entry.chapterCount)
        assertTrue(cached.cachedImages.values.single().startsWith("memory://"))
        val image = files.data.keys.single { it.endsWith(".img") }
        files.data[image] = byteArrayOf(9)
        val reading = cache.read(mode, "owner", "book", "v1")!!
        assertEquals(listOf("正文"), reading.document.lines)
        assertTrue(files.reads.none { it.endsWith(".img") })
        assertFailsWith<IllegalArgumentException> { cache.withDownloadFiles { } }
        assertTrue(files.reads.any { it.endsWith(".img") })
    }

    @Test
    fun optionalAccessFailuresKeepTextAndIllustrationReceipt() = runTest {
        val files = Files()
        val cache = VerifiedPortableNovelCache(files)
        val url = "https://example.org/image"
        cache.publish(mode, "owner", "book", "v1", metadata(true), "正文".encodeToByteArray())
        val images = cache.writeImage(mode, "owner", "book", "v1", url, byteArrayOf(1, 2, 3)).cachedImages
        files.denyImageLocation = true
        assertTrue(cache.read(mode, "owner", "book", "v1")!!.cachedImages.isEmpty())
        files.denyImageLocation = false
        files.rejectManifest = true
        val recovered = cache.read(mode, "owner", "book", "v1")!!
        assertEquals(listOf("正文"), recovered.document.lines)
        assertEquals(images, recovered.cachedImages)
    }
    @Test
    fun damagedTextIsNotSilentlyTrustedOrDeleted() = runTest {
        val files = Files(); val cache = VerifiedPortableNovelCache(files)
        cache.publish(mode, "owner", "book", "v1", metadata(), "正文".encodeToByteArray())
        files.data[files.data.keys.single { it.endsWith(".txt") }] = "tampered".encodeToByteArray()
        assertFailsWith<IllegalArgumentException> { cache.read(mode, "owner", "book", "v1") }
        assertEquals("v1", cache.list().single().volume.id)
        assertTrue(files.data.keys.any { it.endsWith("/manifest.json") })
        cache.removeBook(mode, "owner", "book")
        assertTrue(files.data.isEmpty())
    }

    @Test
    fun corruptManifestCanBeReplacedOnlyAfterNewContentValidates() = runTest {
        val files = Files(); val cache = VerifiedPortableNovelCache(files)
        cache.publish(mode, "owner", "book", "v1", metadata(), "old".encodeToByteArray())
        val manifest = files.data.keys.single { it.endsWith("/manifest.json") }
        files.data[manifest] = "broken json".encodeToByteArray()
        val before = files.data.mapValues { it.value.toList() }
        assertFailsWith<CharacterCodingException> {
            cache.publish(mode, "owner", "book", "v1", metadata(), byteArrayOf(0xc3.toByte(), 0x28))
        }
        assertEquals(before, files.data.mapValues { it.value.toList() })
        files.rejectManifest = true
        assertFailsWith<PlatformIOException> {
            cache.publish(mode, "owner", "book", "v1", metadata(), "new".encodeToByteArray())
        }
        assertEquals("broken json", files.data.getValue(manifest).decodeToString())
        assertTrue(before.keys.all { it in files.data })
        files.rejectManifest = false
        cache.publish(mode, "owner", "book", "v1", metadata(), "new".encodeToByteArray())
        assertEquals(listOf("new"), cache.read(mode, "owner", "book", "v1")!!.document.lines)
        assertEquals(1, files.data.keys.count { it.endsWith(".txt") })
    }

    @Test
    fun clearingReadingCacheCountsAndRemovesOnlyTemporaryFiles() = runTest {
        val files = Files()
        val cache = VerifiedPortableNovelCache(files)
        val imageUrl = "https://example.org/image"
        suspend fun save(id: String, download: Boolean, withImage: Boolean) {
            cache.publish(mode, "owner", "book", id, metadata(true).replace("v1", id), id.encodeToByteArray())
            if (withImage) cache.writeImage(mode, "owner", "book", id, imageUrl, byteArrayOf(1, 2, 3))
            if (download) cache.markDownloadRequested(RequestMode.OFFICIAL_APP, "another-account", "book", id)
        }

        save("full", download = true, withImage = true)
        save("partial", download = true, withImage = false)
        val protectedFiles = files.data.mapValues { it.value.toList() }
        save("read", download = false, withImage = true)
        cache.writeMetadata("a".repeat(64), "{}", cache.generation)
        val temporaryBytes = files.data.filterKeys { it !in protectedFiles }.values.sumOf { it.size.toLong() }
        assertEquals(1, cache.usage().volumes)
        assertEquals(temporaryBytes, cache.usage().bytes)

        repeat(2) { cache.clear() }
        assertEquals(protectedFiles, files.data.mapValues { it.value.toList() })
        assertEquals(0L, cache.usage().bytes)
        assertEquals(0, cache.usage().volumes)
        val reopened = VerifiedPortableNovelCache(files)
        val full = assertNotNull(reopened.read(mode, "guest", "book", "full"))
        assertEquals(listOf("full"), full.document.lines)
        assertTrue(full.offlineReady)
        assertEquals(setOf(imageUrl), full.cachedImages.keys)
        assertNull(reopened.read(mode, "guest", "book", "read"))
        assertTrue(reopened.list().all { it.visibleInDownloads })
        reopened.removeVolume(mode, "guest", "book", "full")
        assertEquals(listOf("partial"), reopened.list().map { it.volume.id })
    }

    @Test
    fun clearingLeavesVolumesWithUnrecognizableDownloadStatusUntouched() = runTest {
        val files = Files()
        val cache = VerifiedPortableNovelCache(files)
        cache.publish(mode, "owner", "book", "v1", metadata(), "text".encodeToByteArray())
        val manifest = files.data.keys.single { it.endsWith("/manifest.json") }
        for (unknown in listOf("{}", "broken", """{"version":4,"download_requested":false}""")) {
            files.data[manifest] = unknown.encodeToByteArray()
            val before = files.data.mapValues { it.value.toList() }
            assertEquals(0L, cache.usage().bytes)
            cache.clear()
            assertEquals(before, files.data.mapValues { it.value.toList() })
        }
    }

    @Test
    fun metadataExpiryAndClearGenerationPreventStaleRepopulation() = runTest {
        val files = Files()
        var now = 100L
        val cache = VerifiedPortableNovelCache(files) { now }
        val key = "a".repeat(64)
        val generation = cache.generation
        cache.writeMetadata(key, "{\"items\":[1]}", generation)
        assertEquals("{\"items\":[1]}", cache.readMetadata(key))
        now += 31L * 24 * 60 * 60 * 1000
        assertNull(cache.readMetadata(key))
        cache.clear()
        cache.writeMetadata(key, "{\"items\":[2]}", generation)
        assertNull(cache.readMetadata(key))
        assertTrue(files.data.isEmpty())
    }
}
