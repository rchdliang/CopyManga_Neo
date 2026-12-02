package com.rchdliang.copymanga_neo.data.local.portable

import kotlinx.serialization.json.*
import okio.utf8Size

internal val webDavJson = Json { encodeDefaults = true }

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

    fun fromLegacy(value: JsonElement): JsonObject = encode(webDavJson.decodeFromJsonElement(store.serializer, value))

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
        val limit = if (key == WebDavRows.LIBRARY) PortableBackupCodec.MAX_READING_BYTES else 16 * 1024 * 1024
        if (value.toString().utf8Size() > limit) {
            throw WebDavFailure(if (key == WebDavRows.LIBRARY) "阅读历史和书签超过 8 MiB，请清理部分记录后重试"
                else "单项阅读数据超过 16 MiB，请清理部分记录后重试")
        }
        val model = webDavJson.decodeFromJsonElement(store.serializer, value)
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

    fun merge(base: JsonObject, local: JsonObject, remote: JsonObject) = JsonObject(sections.associate {
        it.key to it.merged(base.getValue(it.key).jsonObject, local.getValue(it.key).jsonObject, remote.getValue(it.key).jsonObject)
    })

    suspend fun apply(captured: JsonObject, result: JsonObject) {
        validate(result)
        sections.forEach { it.apply(captured.getValue(it.key).jsonObject, result.getValue(it.key).jsonObject) }
    }

    fun validate(data: JsonObject) {
        require(data.keys == WebDavRows.empty.keys)
        sections.forEach { it.validate(data.getValue(it.key).jsonObject) }
    }

    fun fromLegacy(data: JsonObject) = JsonObject(sections.associate { it.key to it.fromLegacy(data.getValue(it.key)) }).also(::validate)

    fun pack(data: JsonObject) = JsonObject(sections.associate {
        it.key to WebDavRows.document(it.key, data.getValue(it.key).jsonObject)
    })

    fun unpack(data: JsonObject): JsonObject {
        require(data.keys == WebDavRows.empty.keys)
        return fromLegacy(data)
    }

    fun readLegacy(raw: String): Pair<JsonObject, Map<String, String>> {
        try {
            val root = webDavJson.parseToJsonElement(raw).jsonObject
            require(root.keys - "receipts" == setOf("format", "version", "data"))
            require(root["format"] == JsonPrimitive("copymanga-neo-webdav") && root["version"] == JsonPrimitive(1))
            val data = root.getValue("data").jsonObject
            require(data.keys == WebDavRows.empty.keys + setOf("app-settings.json", "comic-reader-settings.json",
                "novel-reader-settings.json", "novel-illustration-blur.json", "reader-tools.json", "theme-blacklist.json"))
            val receipts = root["receipts"]?.let { webDavJson.decodeFromJsonElement<Map<String, String>>(it) }.orEmpty()
            validateWebDavReceipts(receipts)
            return fromLegacy(data) to receipts
        } catch (_: Exception) {
            throw WebDavFailure("旧版 WebDAV 同步文件无效，请检查文件后重试")
        }
    }
}
