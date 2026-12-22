package com.rchdliang.copymanga_neo.data.repository.portable

import com.rchdliang.copymanga_neo.data.local.portable.DocumentStorage
import com.rchdliang.copymanga_neo.data.local.portable.DocumentStore
import com.rchdliang.copymanga_neo.domain.model.ComicCardMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** 仅保存公开展示字段和禁评开关，沿用各平台的原子文档存储。损坏文件不覆盖。 */
class PortableComicCardCache(storage: DocumentStorage) {
    private val store = DocumentStore(storage, "comic-card-metadata",
        MapSerializer(String.serializer(), ComicCardMetadata.serializer()), emptyMap(),
        validate = { values -> require(values.values.all { it.pathWord.isNotBlank() }) })
    suspend fun read(): Map<String, ComicCardMetadata> {
        store.ensureLoaded()
        return store.state.value
    }
    private val writes = Mutex()
    private val pending = mutableMapOf<String, ComicCardMetadata>()
    private var scheduled: Job? = null

    // 预载只合并落盘，不推迟内存发布。窗口从第一条开始计时，连续加载也会定期写入。
    suspend fun enqueue(scope: CoroutineScope, key: String, value: ComicCardMetadata) = writes.withLock {
        pending[key] = value
        if (scheduled?.isActive != true) {
            scheduled = scope.launch {
                delay(2_000)
                writes.withLock {
                    scheduled = null
                    flushLocked()
                }
            }
        }
    }

    suspend fun save(key: String, value: ComicCardMetadata) = writes.withLock {
        pending[key] = value
        flushLocked()
    }

    suspend fun flush() = writes.withLock { flushLocked() }

    private suspend fun flushLocked() {
        if (pending.isEmpty()) return
        if (store.update { it + pending }.isSuccess) pending.clear()
    }
}
