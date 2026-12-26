package com.rchdliang.copymanga_neo.data.local.portable

import kotlinx.serialization.json.*
import okio.utf8Size

internal val webDavJson = Json { encodeDefaults = false }

/** These caches are confined to the synchroniser's mutex. Repeated foreground checks reuse the live store's immutable state. */
internal class WebDavSection<T : Any>(
    private val store: DocumentStore<T>,
    private val prepare: suspend () -> Unit = { store.ensureLoaded().getOrThrow() },
    private val update: suspend ((T) -> T) -> Result<Unit> = store::update,
    private val portable: (T) -> T = { it },
    private val restoreLocal: (current: T, merged: T) -> T = { _, merged -> merged },
    private val captureValidated: ((T, T?, JsonObject?) -> JsonObject)? = null,
    private val mergeValues: (base: T, local: T, remote: T) -> T
) {
    val key get() = store.key
    private var capturedValue: T? = null
    private var capturedRows: JsonObject? = null
    private var validated: JsonObject? = null
    private fun encode(value: T) = WebDavRows.index(key, webDavJson.encodeToJsonElement(store.serializer, portable(value)))
    private fun decode(rows: JsonObject) = webDavJson.decodeFromJsonElement(store.serializer, WebDavRows.document(key, rows))

    fun unpack(value: JsonElement): JsonObject = encode(webDavJson.decodeFromJsonElement(store.serializer, value))

    suspend fun snapshot(): JsonObject {
        prepare()
        val value = store.state.value
        if (value !== capturedValue) {
            val rows = captureValidated?.invoke(value, capturedValue, capturedRows) ?: encode(value).also(::validate)
            capturedRows = rows
            capturedValue = value
        }
        return requireNotNull(capturedRows)
    }

    fun validate(rows: JsonObject) {
        if (rows === validated || rows === capturedRows) return
        val value = WebDavRows.document(key, rows)
        if (key != WebDavRows.LIBRARY && value.toString().utf8Size() > 16 * 1024 * 1024) {
            throw WebDavFailure("单项阅读数据超过 16 MiB，请清理部分记录后重试")
        }
        val model = webDavJson.decodeFromJsonElement(store.serializer, value)
        if (key == WebDavRows.LIBRARY && !store.fitsDiskEnvelope(model)) {
            throw WebDavFailure("阅读历史和书签超过 8 MiB，请清理部分记录后重试")
        }
        validateUserDataValue(key, model)
        if (model is ProgressDocument) {
            require(model.cleared.values.all { it in 0..253402300799999L })
            require(model.owners.all { (owner, books) -> owner.isNotBlank() && books.all { (path, position) ->
                path.isNotBlank() && position.chapterUuid.isNotBlank() && position.version in 0..253402300799999L && !position.pendingSync
            } })
        }
        validated = rows
    }

    fun merged(base: JsonObject, local: JsonObject, remote: JsonObject): JsonObject = when {
        remote === base || local == remote -> local
        // Even a peer that has seen our snapshot may have no blacklist support.
        key == WebDavRows.BLACKLIST -> encode(mergeValues(decode(base), decode(local), decode(remote)))
        local == base -> remote
        remote == base -> local
        else -> encode(mergeValues(decode(base), decode(local), decode(remote)))
    }

    suspend fun apply(captured: JsonObject, result: JsonObject) {
        if (captured == result) return
        prepare()
        update { current ->
            val rows = if (current === capturedValue) requireNotNull(capturedRows) else encode(current)
            val next = merged(captured, rows, result)
            validate(next)
            restoreLocal(current, decode(next))
        }.getOrThrow()
    }
}

internal class WebDavDocuments(private val sections: List<WebDavSection<*>>) {
    suspend fun snapshot() = JsonObject(sections.associate { it.key to it.snapshot() })

    fun merge(base: JsonObject, local: JsonObject, remote: JsonObject): JsonObject {
        if (remote === base || local == remote) return local
        val librarySection = sections.single { it.key == WebDavRows.LIBRARY }
        val library = librarySection.merged(base.getValue(WebDavRows.LIBRARY).jsonObject,
            local.getValue(WebDavRows.LIBRARY).jsonObject, remote.getValue(WebDavRows.LIBRARY).jsonObject)
        return JsonObject(sections.associate { section ->
            fun rows(snapshot: JsonObject): JsonObject {
                val value = snapshot.getValue(section.key).jsonObject
                return if (section.key == WebDavRows.SHELF) WebDavRows.shelfAfterHistory(value, library) else value
            }
            section.key to if (section === librarySection) library else section.merged(rows(base), rows(local), rows(remote))
        })
    }

    suspend fun apply(captured: JsonObject, result: JsonObject) {
        validate(result)
        sections.forEach { it.apply(captured.getValue(it.key).jsonObject, result.getValue(it.key).jsonObject) }
    }

    fun validate(data: JsonObject) {
        require(data.keys == WebDavRows.empty.keys)
        sections.forEach { it.validate(data.getValue(it.key).jsonObject) }
    }

    fun pack(data: JsonObject) = JsonObject(sections.associate {
        it.key to WebDavRows.document(it.key, (data[it.key] ?: WebDavRows.empty.getValue(it.key)).jsonObject)
    })

    fun unpack(data: JsonObject): JsonObject {
        require(data.keys + WebDavRows.BLACKLIST == WebDavRows.empty.keys)
        return JsonObject(sections.associate { it.key to it.unpack(data[it.key] ?: JsonObject(emptyMap())) }).also(::validate)
    }

    fun normalize(data: JsonObject): JsonObject = unpack(pack(data))
}
