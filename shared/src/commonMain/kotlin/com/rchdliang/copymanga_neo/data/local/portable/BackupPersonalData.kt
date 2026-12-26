package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.data.backup.backupJson
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.reading.ReadingContentHash
import com.rchdliang.copymanga_neo.domain.repository.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

internal const val libraryFile = "reading-library.json"
internal const val annotationsFile = "novel-annotations.json"
private const val progressFile = "reading-progress.json"
private const val shelfFile = "shelf-reading.json"
private const val appFile = "app-settings.json"
private const val comicFile = "comic-reader-settings.json"
private const val novelFile = "novel-reader-settings.json"
private const val blurFile = "novel-illustration-blur.json"
private const val toolsFile = "reader-tools.json"
private const val blacklistFile = "theme-blacklist.json"

internal val personalKeys = mapOf(
    BackupScope.PREFERENCES to setOf(appFile, comicFile, novelFile, blurFile, toolsFile, blacklistFile),
    BackupScope.BOOKMARKS to setOf(libraryFile, annotationsFile),
    BackupScope.HISTORY to setOf(libraryFile, progressFile, shelfFile)
)

private fun backupSchemaVersion(key: String) = when (key) {
    shelfFile -> PortableShelfReading.SCHEMA_VERSION
    appFile -> PortableAppSettings.SCHEMA_VERSION
    else -> 1
}

internal fun decodeBackupEnvelope(key: String, raw: String): DocumentEnvelope.Decoded {
    val migrations = when (key) {
        shelfFile -> PortableShelfReading.migrations
        appFile -> PortableAppSettings.migrations
        else -> emptyMap()
    }
    return DocumentEnvelope.decode(raw, "copymanga.document/$key", backupSchemaVersion(key), migrations)
}

internal inline fun <reified T> readBackupDocument(key: String, raw: String): T {
    val payload = decodeBackupEnvelope(key, raw).payload
    return backupJson.decodeFromJsonElement(payload)
}
internal inline fun <reified T> backupDocument(key: String, value: T): String = DocumentEnvelope.encode(
    "copymanga.document/$key", backupSchemaVersion(key),
    backupJson.encodeToJsonElement(value)
)

@Serializable
internal data class PersonalPart(val documents: Map<String, String?>, val settingsV2: Boolean = false, val hasReadingInfo: Boolean = true,
    val hasGlobalLayout: Boolean = true, val hasImageCutoutSetting: Boolean = true)

internal class BackupPersonalData(private val storage: DocumentStorage, private val old: PortableUserDataBackup) {
    suspend fun snapshot(scope: BackupScope): PersonalPart {
        val docs = personalKeys.getValue(scope).associateWith { storage.read(it) }
        return split(scope, docs).also { validate(scope, it, legacy = false) }
    }

    private fun split(scope: BackupScope, values: Map<String, String?>): PersonalPart {
        val docs = values.filterKeys { it in personalKeys.getValue(scope) }.toMutableMap()
        docs[libraryFile]?.let { raw ->
            val library = readBackupDocument<LocalReadingSnapshot>(libraryFile, raw)
            val part = if (scope == BackupScope.BOOKMARKS) LocalReadingSnapshot(bookmarks = library.bookmarks)
                else library.copy(bookmarks = emptyList())
            docs[libraryFile] = backupDocument(libraryFile, part)
        }
        return PersonalPart(docs)
    }

    fun validate(scope: BackupScope, part: PersonalPart, legacy: Boolean) {
        val allowed = personalKeys.getValue(scope)
        require(if (legacy) part.documents.isNotEmpty() && allowed.containsAll(part.documents.keys)
            else part.documents.keys == allowed && !part.settingsV2) { "备份项目清单无效" }
        old.validate(part.documents)
        part.documents[libraryFile]?.let {
            val v = readBackupDocument<LocalReadingSnapshot>(libraryFile, it)
            if (scope == BackupScope.BOOKMARKS) require(v == LocalReadingSnapshot(bookmarks = v.bookmarks))
            else require(v.bookmarks.isEmpty())
        }
    }

    fun legacy(raw: String): Pair<BackupPreview, Map<BackupScope, PersonalPart>> {
        val root = backupJson.parseToJsonElement(raw).jsonObject
        val format = root["format"]?.jsonPrimitive?.content
        val parts = when (format) {
            "copymanga-neo-user-data" -> {
                val docs = old.decodeBackup(raw, preserveMissing = true)
                personalKeys.keys.associateWith { split(it, docs) }
            }
            "copymanga-neo-settings" -> {
                val backup = PortableBackupCodec.decode(raw)
                val lib = PortableBackupCodec.reading(backupJson.parseToJsonElement(backup.localReading).jsonObject)
                val rawTools = backupJson.parseToJsonElement(backup.readerTools).jsonObject
                val tools = PortableBackupCodec.tools(rawTools)
                val layout = root.getValue("readerDefaults").jsonObject["pageLayout"]?.jsonPrimitive?.content
                val global = layout?.let { backup.readerDefaults.copy(pageLayout = it) } ?: backup.readerDefaults
                require(global == global.normalized())
                val docs = mapOf(
                    appFile to backupDocument(appFile, AppPreferenceDocument(app = backup.settings, ranks = backup.homeRank)),
                    comicFile to backupDocument(comicFile, ComicPreferenceDocument(global, backup.comicPreferences)),
                    toolsFile to backupDocument(toolsFile, tools), libraryFile to backupDocument(libraryFile, lib)
                )
                personalKeys.keys.associateWith { split(it, docs).copy(settingsV2 = true,
                    hasReadingInfo = "readingInfo" in rawTools, hasGlobalLayout = layout != null, hasImageCutoutSetting = "avoidImageCutout" in rawTools) }
            }
            else -> error("无法识别备份文件")
        }
        parts.forEach { (scope, part) -> validate(scope, part, true) }
        val kind = if (format == "copymanga-neo-settings") BackupFormat.LEGACY_SETTINGS else BackupFormat.LEGACY_USER_DATA
        return BackupPreview(ReadingContentHash.sha256(raw.encodeToByteArray()), parts.keys, kind) to parts
    }

    /** Build each result from the live startup snapshot. Bookmarks and history can select different policies. */
    suspend fun resolve(parts: Map<BackupScope, PersonalPart>, choices: Map<BackupScope, RestoreMode>): Map<String, String?> {
        val result = mutableMapOf<String, String?>()
        for ((scope, part) in parts) {
            val mode = choices.getValue(scope)
            for ((key, incoming) in part.documents) {
                val local = if (key in result) result[key] else storage.read(key)
                result[key] = when {
                    key == blacklistFile -> {
                        val current = local?.let { readBackupDocument<BlacklistDocument>(key, it) } ?: BlacklistDocument()
                        val saved = incoming?.let { readBackupDocument<BlacklistDocument>(key, it) } ?: BlacklistDocument()
                        // 先合并双方的版本和解除记录。替换时仅对与合并结果不同的条目递增版本。
                        val merged = mergeBlacklists(current, saved)
                        val restored = if (mode == RestoreMode.REPLACE) {
                            merged.recordChanges(saved)
                        } else {
                            merged.copy(enabled = saved.enabled, hideBlocked = saved.hideBlocked)
                        }
                        backupDocument(key, restored)
                    }
                    key == libraryFile -> {
                        val a = local?.let { readBackupDocument<LocalReadingSnapshot>(key, it) } ?: LocalReadingSnapshot()
                        val b = incoming?.let { readBackupDocument<LocalReadingSnapshot>(key, it) } ?: LocalReadingSnapshot()
                        val combined = if (mode == RestoreMode.MERGE) mergeWebDavReading(LocalReadingSnapshot(), a, b) else b
                        val value = if (scope == BackupScope.BOOKMARKS) a.copy(bookmarks = combined.bookmarks)
                            else combined.copy(bookmarks = a.bookmarks)
                        backupDocument(key, value)
                    }
                    part.settingsV2 && scope == BackupScope.PREFERENCES && incoming != null -> legacyPreference(key, local, incoming, mode, part)
                    mode == RestoreMode.REPLACE || local == null -> incoming
                    incoming == null -> local
                    else -> merge(key, local, incoming)
                }
            }
        }
        old.validate(result)
        return result
    }

    private fun legacyPreference(key: String, local: String?, incoming: String, mode: RestoreMode, part: PersonalPart): String = when (key) {
        appFile -> {
            val a = local?.let { readBackupDocument<AppPreferenceDocument>(key, it) } ?: AppPreferenceDocument()
            val b = readBackupDocument<AppPreferenceDocument>(key, incoming)
            backupDocument(key, a.copy(ranks = b.ranks, app = b.app.copy(
                autoCheckUpdates = a.app.autoCheckUpdates, includePasswordInCredentialExport = a.app.includePasswordInCredentialExport)))
        }
        comicFile -> {
            val a = local?.let { readBackupDocument<ComicPreferenceDocument>(key, it) } ?: ComicPreferenceDocument()
            val b = readBackupDocument<ComicPreferenceDocument>(key, incoming)
            val rows = b.comics.mapValues { (id, prefs) -> prefs.copy(pageLayout = a.comics[id]?.pageLayout ?: prefs.pageLayout) }
            backupDocument(key, b.copy(global = if (part.hasGlobalLayout) b.global else b.global.copy(pageLayout = a.global.pageLayout),
                comics = if (mode == RestoreMode.MERGE) a.comics + rows else rows))
        }
        toolsFile -> {
            val a = local?.let { readBackupDocument<ReaderToolsSettings>(key, it) } ?: ReaderToolsSettings()
            val b = readBackupDocument<ReaderToolsSettings>(key, incoming)
            backupDocument(key, a.copy(inlineComments = b.inlineComments, continuousChapters = b.continuousChapters,
                volumeKeys = b.volumeKeys, autoIntervalSeconds = b.autoIntervalSeconds, imageRetries = b.imageRetries,
                imageTimeoutSeconds = b.imageTimeoutSeconds, preloadPages = b.preloadPages, sharpness = b.sharpness,
                sharpnessRestore = b.sharpnessRestore, restorationMode = b.restorationMode, restorationLastMode = b.restorationLastMode,
                restoreLevel = b.restoreLevel, restoreSoftLevel = b.restoreSoftLevel, readingInfo = if (part.hasReadingInfo) b.readingInfo else a.readingInfo,
                avoidImageCutout = if (part.hasImageCutoutSetting) b.avoidImageCutout else a.avoidImageCutout))
        }
        else -> error("旧版偏好项目无效")
    }

    private fun merge(key: String, local: String, incoming: String): String = when (key) {
        comicFile -> {
            val a = readBackupDocument<ComicPreferenceDocument>(key, local)
            val b = readBackupDocument<ComicPreferenceDocument>(key, incoming)
            backupDocument(key, b.copy(comics = a.comics + b.comics))
        }
        blurFile -> backupDocument(key, readBackupDocument<Map<String, Boolean>>(key, local) +
            readBackupDocument<Map<String, Boolean>>(key, incoming))
        toolsFile -> {
            val a = readBackupDocument<ReaderToolsSettings>(key, local)
            val b = readBackupDocument<ReaderToolsSettings>(key, incoming)
            backupDocument(key, b.copy(pairingRestarts = a.pairingRestarts + b.pairingRestarts))
        }
        annotationsFile -> backupDocument(key, mergeWebDavAnnotations(emptyList(), readBackupDocument(key, local), readBackupDocument(key, incoming)))
        progressFile -> backupDocument(key, mergeWebDavProgress(ProgressDocument(), readBackupDocument(key, local), readBackupDocument(key, incoming)))
        shelfFile -> backupDocument(key, mergeWebDavShelf(ShelfReadingSnapshot(), readBackupDocument(key, local), readBackupDocument(key, incoming)))
        else -> incoming
    }
}
