package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.domain.reading.ReadingMergePolicy
import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import com.rchdliang.copymanga_neo.domain.model.LocalReadingSnapshot
import com.rchdliang.copymanga_neo.domain.model.ShelfReadingRecord
import kotlinx.serialization.json.*

/** Each section contains named maps of independently replaceable records. JSON null deletes a record. */
internal object WebDavRows {
    const val BLACKLIST = "theme-blacklist.json"
    const val LIBRARY = "reading-library.json"
    const val NOTES = "novel-annotations.json"
    const val PROGRESS = "reading-progress.json"
    const val SHELF = "shelf-reading.json"
    private val groups = mapOf(
        BLACKLIST to setOf("blocked_themes", "blocked_comics", "blocked_novels", "versions"),
        LIBRARY to setOf("records", "bookmarks", "deleted", "deletedBooks", "clearedOwners"),
        NOTES to setOf("annotations"), PROGRESS to setOf("positions", "cleared"), SHELF to setOf("records")
    )
    val empty = JsonObject(groups.mapValues { (_, names) -> JsonObject(names.associateWith { JsonObject(emptyMap()) }) })

    /** A committed restore supersedes pending local replay only in the groups it replaced. */
    fun pendingOutsideRestore(patch: JsonObject?, replaced: Set<String>): JsonObject? {
        if (patch == null) return null
        return buildJsonObject {
            for ((section, values) in patch) {
                when (section) {
                    LIBRARY -> {
                        val retained = values.jsonObject.filterKeys { (if (it == "bookmarks") "bookmarks" else "history") !in replaced }
                        if (retained.isNotEmpty()) put(section, JsonObject(retained))
                    }
                    else -> if (section !in replaced) put(section, values)
                }
            }
        }.takeIf { it.isNotEmpty() }
    }

    fun shelfAfterHistory(rows: JsonObject, library: JsonObject): JsonObject {
        val owners = library.getValue("clearedOwners").jsonObject
        val books = library.getValue("deletedBooks").jsonObject
        if (owners.isEmpty() && books.isEmpty()) return rows
        val positions = library.getValue("records").jsonObject
        val records = rows.getValue("records").jsonObject
        val adjusted = buildJsonObject {
            for ((id, raw) in records) {
                val record = webDavJson.decodeFromJsonElement<ShelfReadingRecord>(raw)
                val key = record.key
                val cutoff = maxOf(owners[key.owner]?.jsonPrimitive?.long ?: -1L, books[key.bookKey]?.jsonPrimitive?.long ?: -1L)
                val current = record.afterHistoryCutoff(cutoff) {
                    val position = positions[ReadingMergePolicy.key(key.owner, key.kind, key.path, record.chapter)]?.jsonObject
                    position?.takeUnless { it["cloudImported"]?.jsonPrimitive?.booleanOrNull == true }?.get("updatedAt")?.jsonPrimitive?.long
                } ?: continue
                put(id, if (record === current) raw else webDavJson.encodeToJsonElement(current))
            }
        }
        return if (adjusted == records) rows else buildJsonObject { put("records", adjusted) }
    }

    private fun identity(record: JsonObject, vararg fields: String) =
        ReadingMergePolicy.key(*fields.map { record.getValue(it).jsonPrimitive.content }.toTypedArray())
    private fun position(value: JsonElement) = identity(value.jsonObject, "owner", "kind", "path", "chapter")
    private fun bookmark(value: JsonElement): String {
        val record = value.jsonObject
        return ReadingMergePolicy.key(
            record.getValue("owner").jsonPrimitive.content,
            record.getValue("kind").jsonPrimitive.content,
            record.getValue("path").jsonPrimitive.content,
            record.getValue("chapter").jsonPrimitive.content,
            record["page"]?.jsonPrimitive?.content ?: "0",
            record["section"]?.jsonPrimitive?.content ?: "",
            record["line"]?.jsonPrimitive?.content ?: "0",
            record["character"]?.jsonPrimitive?.content ?: "0"
        )
    }
    private fun annotation(value: JsonElement) = identity(value.jsonObject, "owner", "mode", "path", "volume", "id")
    private fun index(list: JsonArray, key: (JsonElement) -> String) =
        JsonObject(list.associateBy(key)).also { require(it.size == list.size) }
    private fun list(map: JsonElement, key: (JsonElement) -> String) =
        JsonArray(map.jsonObject.map { (id, record) -> require(id == key(record)); record })

    /** PortableLocalReading already validates and bounds this document on every disk commit.
     * Retain encoded rows for untouched chapters, even if a single page changed in a large library. */
    fun captureLibrary(now: LocalReadingSnapshot, old: LocalReadingSnapshot?, cached: JsonObject?): JsonObject {
        fun records(name: String, next: List<LocalReadingRecord>, previous: List<LocalReadingRecord>?,
            key: (LocalReadingRecord) -> String): JsonObject {
            val rows = cached?.get(name)?.jsonObject
            if (rows != null && next === previous) return rows
            val prior = previous?.associateBy(key)
            return buildJsonObject {
                for (record in next) {
                    val slim = portableReadingRecord(record)
                    val id = key(slim)
                    val existing = rows?.get(id)?.takeIf { prior?.get(id)?.let(::portableReadingRecord) == slim }
                    put(id, existing ?: webDavJson.encodeToJsonElement(slim))
                }
            }
        }
        fun times(name: String, next: Map<String, Long>, previous: Map<String, Long>?) =
            cached?.get(name)?.takeIf { next === previous } ?: webDavJson.encodeToJsonElement(next)
        return buildJsonObject {
            put("records", records("records", now.records, old?.records) { it.key })
            put("bookmarks", records("bookmarks", now.bookmarks, old?.bookmarks) {
                it.key + ReadingMergePolicy.key(it.page.toString(), it.section, it.line.toString(), it.character.toString())
            })
            put("deleted", times("deleted", now.deleted, old?.deleted))
            put("deletedBooks", times("deletedBooks", now.deletedBooks, old?.deletedBooks))
            put("clearedOwners", times("clearedOwners", now.clearedOwners, old?.clearedOwners))
        }
    }

    private fun themeKey(value: JsonElement) = webDavJson.decodeFromJsonElement<BlockedTheme>(value).syncKey()

    fun index(section: String, value: JsonElement): JsonObject = when (section) {
        LIBRARY -> {
            val obj = value.jsonObject
            buildJsonObject {
                put("records", index(obj["records"]?.jsonArray ?: JsonArray(emptyList()), ::position))
                put("bookmarks", index(obj["bookmarks"]?.jsonArray ?: JsonArray(emptyList()), ::bookmark))
                put("deleted", obj["deleted"]?.jsonObject ?: JsonObject(emptyMap()))
                put("deletedBooks", obj["deletedBooks"]?.jsonObject ?: JsonObject(emptyMap()))
                put("clearedOwners", obj["clearedOwners"]?.jsonObject ?: JsonObject(emptyMap()))
            }
        }
        BLACKLIST -> buildJsonObject {
            val obj = value.jsonObject
            for (name in groups.getValue(BLACKLIST)) {
                if (name == "blocked_themes") put(name, index(obj[name]?.jsonArray ?: JsonArray(emptyList()), ::themeKey))
                else put(name, obj[name]?.jsonObject ?: JsonObject(emptyMap()))
            }
        }
        NOTES -> buildJsonObject { put("annotations", index(value.jsonArray, ::annotation)) }
        PROGRESS -> {
            val obj = value.jsonObject
            buildJsonObject {
                put("cleared", obj["cleared"]?.jsonObject ?: JsonObject(emptyMap()))
                put("positions", buildJsonObject {
                    for ((owner, books) in (obj["owners"]?.jsonObject ?: JsonObject(emptyMap()))) {
                        for ((path, record) in books.jsonObject) put(ReadingMergePolicy.key(owner, path),
                            buildJsonArray { add(owner); add(path); add(record) })
                    }
                })
            }
        }
        SHELF -> {
            val obj = value.jsonObject
            buildJsonObject { put("records", obj["records"]?.jsonObject ?: JsonObject(emptyMap())) }
        }
        else -> error("未知同步分区")
    }

    fun document(section: String, rows: JsonObject): JsonElement {
        require(rows.keys == groups.getValue(section))
        rows.values.forEach { require(it is JsonObject) }
        return when (section) {
            LIBRARY -> JsonObject(rows + mapOf("records" to list(rows.getValue("records"), ::position),
                "bookmarks" to list(rows.getValue("bookmarks"), ::bookmark)))
            NOTES -> list(rows.getValue("annotations"), ::annotation)
            PROGRESS -> {
                val owners = mutableMapOf<String, MutableMap<String, JsonElement>>()
                for ((id, entry) in rows.getValue("positions").jsonObject) {
                    val row = entry.jsonArray
                    require(row.size == 3)
                    val owner = row[0].jsonPrimitive.content
                    val path = row[1].jsonPrimitive.content
                    require(id == ReadingMergePolicy.key(owner, path))
                    owners.getOrPut(owner) { mutableMapOf() }[path] = row[2]
                }
                buildJsonObject {
                    put("owners", JsonObject(owners.mapValues { JsonObject(it.value) }))
                    put("cleared", rows.getValue("cleared"))
                }
            }
            BLACKLIST -> JsonObject(rows + ("blocked_themes" to list(rows.getValue("blocked_themes"), ::themeKey)))
            SHELF -> rows
            else -> error("未知同步分区")
        }
    }

    fun diff(before: JsonObject, after: JsonObject): JsonObject = buildJsonObject {
        for ((section, next) in after) {
            val previous = before.getValue(section).jsonObject
            if (previous === next) continue
            val changes = buildJsonObject {
                for ((name, values) in next.jsonObject) {
                    val old = previous.getValue(name).jsonObject
                    val now = values.jsonObject
                    if (old === now) continue
                    val edits = buildJsonObject {
                        for ((key, value) in now) if (value != old[key]) put(key, value)
                        for (key in old.keys) if (key !in now) put(key, JsonNull)
                    }
                    if (edits.isNotEmpty()) put(name, edits)
                }
            }
            if (changes.isNotEmpty()) put(section, changes)
        }
    }

    fun apply(base: JsonObject, patch: JsonObject): JsonObject {
        if (patch.isEmpty()) return base
        val result = base.toMutableMap()
        for ((section, changes) in patch) {
            val updated = base.getValue(section).jsonObject.toMutableMap()
            for ((name, values) in changes.jsonObject) {
                val records = updated.getValue(name).jsonObject.toMutableMap()
                for ((key, value) in values.jsonObject) {
                    if (value == JsonNull) records.remove(key) else records[key] = value
                }
                updated[name] = JsonObject(records)
            }
            result[section] = JsonObject(updated)
        }
        return JsonObject(result)
    }
}
