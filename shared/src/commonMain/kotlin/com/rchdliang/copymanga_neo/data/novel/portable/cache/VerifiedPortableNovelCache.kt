package com.rchdliang.copymanga_neo.data.novel.portable.cache

import com.rchdliang.copymanga_neo.data.novel.portable.PortableNovelCache
import com.rchdliang.copymanga_neo.data.novel.portable.NovelImageWriter
import com.rchdliang.copymanga_neo.data.novel.portable.CachedNovelSnapshot
import com.rchdliang.copymanga_neo.data.novel.portable.PortableNovelJson
import com.rchdliang.copymanga_neo.data.storage.CacheStorage
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.platform.PlatformIOException
import com.rchdliang.copymanga_neo.domain.reading.NovelTextDocument
import com.rchdliang.copymanga_neo.domain.reading.ReadingContentHash
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

@Serializable
private data class MetadataDocument(val accessed: Long, val value: kotlinx.serialization.json.JsonElement)

/** 清理时只读分卷清单的版本和下载标记。缺少明确标记时保留文件。 */
@Serializable
private data class VolumeDownloadStatus(val version: Int, @SerialName("download_requested") val requested: Boolean)

@Serializable
private data class VolumeManifest(
    val version: Int = 3,
    val mode: RequestMode,
    val owner: String,
    @SerialName("last_accessed") val lastAccessed: Long,
    val result: JsonObject,
    @SerialName("text_sha256") val textHash: String,
    @SerialName("text_file") val textFile: String,
    val images: Map<String, String> = emptyMap(),
    @SerialName("download_requested") val downloadRequested: Boolean = false
)

/**
 * Shared public volume cache. Mode and owner retain provenance only; every read validates
 * book/volume identity, raw text digest, official ranges and individual image digests.
 */
class VerifiedPortableNovelCache(
    private val storage: CacheStorage,
    private val now: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() }
) : PortableNovelCache {
    private val mutex = Mutex()
    private val cacheGeneration = MutableStateFlow(0L)
    override val generation: Long get() = cacheGeneration.value
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val digestPattern = Regex("[0-9a-f]{64}")
    private val root = "novel/shared-volumes"

    private fun directory(path: String, id: String): String {
        require(path.isNotBlank() && id.isNotBlank()) { "小说缓存身份无效" }
        val parts = listOf(path, id)
        require(parts.none { '\u0000' in it }) { "小说缓存身份包含无效字符" }
        return "$root/${NovelTextDocument.sha256(parts.joinToString("\u0000"))}"
    }
    private suspend fun manifest(directory: String): VolumeManifest? =
        storage.read("$directory/manifest.json", JSON_LIMIT)?.let {
            json.decodeFromString(VolumeManifest.serializer(), it.decodeToString(throwOnInvalidSequence = true))
        }
    private suspend fun writeManifest(directory: String, manifest: VolumeManifest) {
        val bytes = json.encodeToString(VolumeManifest.serializer(), manifest).encodeToByteArray()
        require(bytes.size <= JSON_LIMIT) { "小说缓存元数据超过大小限制" }
        storage.write("$directory/manifest.json", bytes)
    }
    private data class Loaded(val manifest: VolumeManifest, val reading: NovelReadingVolume)
    private suspend fun load(directory: String, repair: Boolean = true): Loaded? {
        var manifest = manifest(directory) ?: return null
        require(manifest.version == 3) { "小说缓存格式无效" }
        require(digestPattern.matches(manifest.textHash) && manifest.textFile == "text.${manifest.textHash}.txt") {
            "小说缓存正文身份无效"
        }
        val bytes = storage.read("$directory/${manifest.textFile}", TEXT_LIMIT)
            ?: throw PlatformIOException("小说缓存正文缺失")
        require(ReadingContentHash.sha256(bytes) == manifest.textHash) { "小说缓存正文校验失败" }
        val reading = PortableNovelJson.parseReading(manifest.result.toString(), bytes)
        require(directory == directory(reading.book.path, reading.volume.id)) {
            "小说缓存身份无效"
        }
        val urls = reading.sections.filter { it.type == 2 }.mapNotNull { it.image }.distinct()
        val validImages = linkedMapOf<String, String>()
        val locations = linkedMapOf<String, String>()
        for (url in urls) {
            val key = NovelTextDocument.sha256(url)
            val hash = manifest.images[key]?.takeIf { digestPattern.matches(it) } ?: continue
            val imagePath = "$directory/$key.img"
            try {
                val image = storage.read(imagePath, IMAGE_LIMIT) ?: continue
                if (ReadingContentHash.sha256(image) == hash) {
                    validImages[key] = hash
                    locations[url] = storage.imageLocation(imagePath)
                }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { /* Keep the text readable; report this image as uncached. */ }
        }
        if (repair && manifest.images != validImages) {
            manifest = manifest.copy(images = validImages)
            writeManifest(directory, manifest)
        }
        return Loaded(manifest, reading.copy(cachedImages = locations, offlineReady = locations.size == urls.size))
    }
    private suspend fun clean(directory: String, manifest: VolumeManifest) {
        val retained = manifest.images.keys.map { "$directory/$it.img" }.toSet() +
            setOf("$directory/manifest.json", "$directory/${manifest.textFile}")
        storage.list(directory).filterNot { it in retained }.forEach { storage.remove(it) }
    }
    override suspend fun read(mode: RequestMode, owner: String, path: String, id: String): NovelReadingVolume? = mutex.withLock {
        val dir = directory(path, id)
        val loaded = load(dir) ?: return@withLock null
        require(loaded.reading.book.path == path && loaded.reading.volume.id == id) { "小说缓存身份不一致" }
        writeManifest(dir, loaded.manifest.copy(lastAccessed = now()))
        loaded.reading
    }
    override suspend fun publish(
        mode: RequestMode, owner: String, path: String, id: String,
        metadataJson: String, textBytes: ByteArray
    ): NovelReadingVolume = mutex.withLock {
        require(metadataJson.encodeToByteArray().size <= JSON_LIMIT && textBytes.size <= TEXT_LIMIT) {
            "小说缓存资源超过大小限制"
        }
        val dir = directory(path, id)
        // Validate before either file is published, retaining the prior revision on any failure.
        val reading = PortableNovelJson.parseReading(metadataJson, textBytes)
        require(reading.book.path == path && reading.volume.id == id) { "官方返回的小说或分卷标识不一致" }
        // Corrupt metadata must not block a validated network replacement. Do not remove the
        // previous files: the atomic manifest write below remains the publication boundary.
        val previous = try { manifest(dir) }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { null }
        val hash = ReadingContentHash.sha256(textBytes)
        val manifest = VolumeManifest(
            mode = mode, owner = owner, lastAccessed = now(),
            result = Json.parseToJsonElement(metadataJson).jsonObject,
            textHash = hash, textFile = "text.$hash.txt", images = previous?.images.orEmpty(),
            downloadRequested = previous?.downloadRequested ?: false
        )
        storage.write("$dir/${manifest.textFile}", textBytes)
        writeManifest(dir, manifest)
        val loaded = requireNotNull(load(dir))
        clean(dir, loaded.manifest)
        loaded.reading
    }
    override suspend fun imageWriter(path: String, id: String): NovelImageWriter {
        val dir = directory(path, id)
        var verified: Loaded? = null
        return NovelImageWriter { url, bytes ->
            mutex.withLock {
                require(bytes.isNotEmpty() && bytes.size <= IMAGE_LIMIT) { "小说插图资源超过大小限制或为空" }
                val latest = manifest(dir) ?: throw PlatformIOException("请先缓存小说正文")
                val loaded = verified?.takeIf {
                    it.manifest.copy(lastAccessed = latest.lastAccessed, downloadRequested = latest.downloadRequested) == latest
                } ?: load(dir) ?: throw PlatformIOException("请先缓存小说正文")
                val reading = loaded.reading
                val urls = reading.sections.filter { it.type == 2 }.mapNotNull { it.image }.toSet()
                require(url in urls) { "插图不属于当前分卷" }
                val key = NovelTextDocument.sha256(url)
                val imagePath = "$dir/$key.img"
                val manifest = loaded.manifest.copy(lastAccessed = latest.lastAccessed, downloadRequested = latest.downloadRequested,
                    images = loaded.manifest.images + (key to ReadingContentHash.sha256(bytes)))
                storage.write(imagePath, bytes)
                // Verify only the newly persisted resource. Explicit reads, backups and full
                // refreshes still revalidate all text and image hashes from storage.
                val persisted = storage.read(imagePath, IMAGE_LIMIT)
                check(persisted != null && persisted.contentEquals(bytes)) { "小说插图写入校验失败" }
                writeManifest(dir, manifest)
                val locations = reading.cachedImages + (url to storage.imageLocation(imagePath))
                reading.copy(cachedImages = locations, offlineReady = locations.size == urls.size).also {
                    verified = Loaded(manifest, it)
                }
            }
        }
    }

    override suspend fun markDownloadRequested(mode: RequestMode, owner: String, path: String, id: String) = mutex.withLock {
        val dir = directory(path, id)
        val loaded = load(dir) ?: throw PlatformIOException("请先缓存小说正文")
        writeManifest(dir, loaded.manifest.copy(downloadRequested = true))
    }
    override suspend fun snapshot(path: String, id: String): CachedNovelSnapshot? = mutex.withLock {
        snapshot(directory(path, id))
    }

    private suspend fun scan(): List<NovelCachedVolume> = storage.list(root)
        .filter { it.endsWith("/manifest.json") && digestPattern.matches(it.removeSuffix("/manifest.json").substringAfterLast('/')) }
        .mapNotNull { path ->
            val directory = path.removeSuffix("/manifest.json")
            try {
                snapshot(directory)?.info
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { null } // Never delete a manifest-backed volume because reading failed.
        }.sortedByDescending { it.lastAccessedAt }

    private suspend fun snapshot(directory: String): CachedNovelSnapshot? {
        val loaded = load(directory) ?: return null
        val info = NovelCachedVolume(
            loaded.manifest.mode, loaded.manifest.owner, loaded.reading.book, loaded.reading.volume,
            storage.list(directory).sumOf { storage.size(it) }, loaded.reading.cachedImages.size,
            loaded.reading.sections.filter { it.type == 2 }.mapNotNull { it.image }.distinct().size,
            loaded.manifest.lastAccessed, loaded.manifest.downloadRequested,
            chapterCount = loaded.reading.directoryChapters().size
        )
        return CachedNovelSnapshot(info, loaded.reading)
    }
    /** Holds the existing volume lock from enumeration through the last exported file. */
    internal suspend fun <T> withDownloadFiles(include: Set<String> = emptySet(), block: suspend (Map<String, List<String>>) -> T): T = mutex.withLock {
        val units = linkedMapOf<String, List<String>>()
        for (path in storage.list(root).filter { it.endsWith("/manifest.json") }) {
            val dir = path.removeSuffix("/manifest.json")
            val index = manifest(dir) ?: continue
            if (!index.downloadRequested && dir !in include) continue
            val loaded = requireNotNull(load(dir, repair = false)) { "已下载小说正文缺失" }
            require(loaded.reading.cachedImages.size == index.images.size) { "已下载小说插图校验失败" }
            units[dir] = listOf(path, "$dir/${index.textFile}") + index.images.keys.map { "$dir/$it.img" }
        }
        block(units)
    }

    /** The already-downloaded volume needs its source anchors and illustration keys, not the signed text URL. */
    internal fun backupManifest(bytes: ByteArray): ByteArray {
        val manifest = json.decodeFromString<VolumeManifest>(bytes.decodeToString(throwOnInvalidSequence = true))
        val book = PortableNovelJson.book(requireNotNull(manifest.result["book"] as? JsonObject))
        val volume = requireNotNull(manifest.result["volume"] as? JsonObject)
        val publicVolume = JsonObject(volume.filterKeys { it in setOf("id", "name", "index", "prev", "next", "contents", "txt_encoding") })
        return json.encodeToString(manifest.copy(result = buildJsonObject {
            put("book", PortableNovelJson.bookJson(book)); put("volume", publicVolume)
        })).encodeToByteArray()
    }

    /** Only combine images from the same verified text and illustration index. A different
     * revision remains a whole volume so that its offsets and image hashes cannot be mixed. */
    internal fun mergeBackupManifest(local: ByteArray, incoming: ByteArray): Pair<ByteArray, Set<String>>? {
        val a = json.decodeFromString<VolumeManifest>(local.decodeToString(throwOnInvalidSequence = true))
        val b = json.decodeFromString<VolumeManifest>(incoming.decodeToString(throwOnInvalidSequence = true))
        val left = (a.result["volume"] as? JsonObject)?.get("contents")
        val right = (b.result["volume"] as? JsonObject)?.get("contents")
        if (a.textHash != b.textHash || left != right) return null
        val added = b.images.filterKeys { it !in a.images }
        val merged = a.copy(images = a.images + added, downloadRequested = true)
        return json.encodeToString(merged).encodeToByteArray() to added.keys
    }

    override suspend fun list(): List<NovelCachedVolume> = mutex.withLock { scan() }
    override suspend fun removeVolume(mode: RequestMode, owner: String, path: String, id: String) = mutex.withLock {
        storage.remove(directory(path, id))
    }
    override suspend fun removeBook(mode: RequestMode, owner: String, path: String) = mutex.withLock {
        // Read identities from manifests, even if a damaged text file makes a volume unlistable.
        for (entry in storage.list(root).filter { it.endsWith("/manifest.json") }) {
            val dir = entry.removeSuffix("/manifest.json")
            val manifest = try { manifest(dir) } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { null }
                ?: continue
            val book = (manifest.result["book"] as? JsonObject)?.let(PortableNovelJson::book) ?: continue
            val volume = (manifest.result["volume"] as? JsonObject)?.let(PortableNovelJson::volume) ?: continue
            if (book.path == path &&
                dir == directory(path, volume.id)) storage.remove(dir)
        }
    }
    private suspend fun temporaryVolumes(): Map<String, List<String>> =
        storage.list(root).groupBy { it.substringBeforeLast('/') }.filterKeys { dir ->
            if (!digestPattern.matches(dir.removePrefix("$root/"))) return@filterKeys false
            val status = try {
                val bytes = storage.read("$dir/manifest.json", JSON_LIMIT) ?: return@filterKeys false
                json.decodeFromString<VolumeDownloadStatus>(bytes.decodeToString(throwOnInvalidSequence = true))
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: IllegalArgumentException) { return@filterKeys false }
            catch (_: CharacterCodingException) { return@filterKeys false }
            status.version == 3 && !status.requested
        }

    override suspend fun clear() = mutex.withLock {
        cacheGeneration.value += 1
        storage.remove("novel/metadata")
        for ((dir, files) in temporaryVolumes()) {
            // Keep the manifest until the payload is gone so a failed cleanup can be retried.
            for (file in files) if (file != "$dir/manifest.json") storage.remove(file)
            storage.remove(dir)
        }
    }
    override suspend fun readMetadata(key: String): String? = mutex.withLock {
        require(digestPattern.matches(key)) { "Invalid metadata key" }
        val path = "novel/metadata/$key.json"
        val bytes = storage.read(path, JSON_LIMIT + 1024) ?: return@withLock null
        val entry = json.decodeFromString(MetadataDocument.serializer(), bytes.decodeToString(throwOnInvalidSequence = true))
        if (now() - entry.accessed > METADATA_MAX_AGE) return@withLock null
        require(entry.value.toString().encodeToByteArray().size <= JSON_LIMIT) { "Metadata exceeds cache limit" }
        storage.write(path, json.encodeToString(MetadataDocument.serializer(), entry.copy(accessed = now())).encodeToByteArray())
        entry.value.toString()
    }
    override suspend fun writeMetadata(key: String, value: String, expectedGeneration: Long) = mutex.withLock {
        if (generation != expectedGeneration) return@withLock
        require(digestPattern.matches(key)) { "Invalid metadata key" }
        require(value.encodeToByteArray().size <= JSON_LIMIT) { "Metadata exceeds cache limit" }
        val path = "novel/metadata/$key.json"
        val entry = MetadataDocument(now(), Json.parseToJsonElement(value))
        storage.write(path, json.encodeToString(MetadataDocument.serializer(), entry).encodeToByteArray())
        val retained = mutableListOf<Pair<String, MetadataDocument>>()
        for (candidate in storage.list("novel/metadata")) {
            val bytes = storage.read(candidate, 2 * JSON_LIMIT + 1024) ?: continue
            val record = json.decodeFromString(MetadataDocument.serializer(), bytes.decodeToString(throwOnInvalidSequence = true))
            if (now() - record.accessed > METADATA_MAX_AGE) storage.remove(candidate)
            else retained += candidate to record
        }
        var total = 0L
        retained.sortedByDescending { it.second.accessed }.forEachIndexed { index, (candidate, record) ->
            total += record.value.toString().encodeToByteArray().size
            if (index >= 256 || total > 16L * 1024 * 1024) storage.remove(candidate)
        }
    }
    override suspend fun usage(): NovelCacheUsage = mutex.withLock {
        val volumes = temporaryVolumes()
        val metadataBytes = storage.list("novel/metadata").sumOf { storage.size(it) }
        val volumeBytes = volumes.values.sumOf { files -> files.sumOf { storage.size(it) } }
        NovelCacheUsage(metadataBytes + volumeBytes, volumes.size)
    }
    companion object {
        private const val METADATA_MAX_AGE = 30L * 24 * 60 * 60 * 1000
        const val JSON_LIMIT = 2 * 1024 * 1024
        const val TEXT_LIMIT = 16 * 1024 * 1024
        const val IMAGE_LIMIT = 16 * 1024 * 1024
    }
}
