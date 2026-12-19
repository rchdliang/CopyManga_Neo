package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.data.remote.portable.PortableNetworkState
import com.rchdliang.copymanga_neo.data.storage.CacheStorage
import com.rchdliang.copymanga_neo.domain.model.HomeComicsData
import com.rchdliang.copymanga_neo.domain.reading.ReadingContentHash
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 仅保留一份首页摘要，分页追加的内容留在内存，不下载封面。 */
class HomePageCache(private val storage: CacheStorage, private val network: PortableNetworkState) {
    @Serializable
    private data class Snapshot(val source: String, val audience: String, val period: String, val page: HomeComicsData)

    private val mutex = Mutex()
    private val path = "home/summary.json"
    private val limit = 2 * 1024 * 1024

    fun source(): String {
        val state = network.snapshot
        val key = listOf(state.settings.requestMode.name, state.settings.apiHosts().joinToString(), state.session().owner)
        return ReadingContentHash.sha256(key.joinToString("\n").encodeToByteArray())
    }

    suspend fun read(source: String, audience: String, period: String): HomeComicsData? = optional {
        val bytes = storage.read(path, limit) ?: return@optional null
        val saved = Json.decodeFromString(Snapshot.serializer(), bytes.decodeToString())
        if (saved.source != source) return@optional null
        if (saved.audience == audience && saved.period == period) saved.page
        else saved.page.copy(rankComics = emptyList(), rankNextOffset = 0)
    }

    suspend fun save(source: String, audience: String, period: String, page: HomeComicsData) {
        optional {
            val snapshot = Snapshot(source, audience, period, page)
            val bytes = Json.encodeToString(Snapshot.serializer(), snapshot).encodeToByteArray()
            if (bytes.size <= limit && source == this.source()) storage.write(path, bytes)
        }
    }

    suspend fun clear() = mutex.withLock { storage.remove(path) }

    private suspend fun <T> optional(block: suspend () -> T): T? = withContext(Dispatchers.Default) {
        try {
            mutex.withLock { block() }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // A missing, corrupt or unwritable cache must not replace the network result.
            null
        }
    }
}
