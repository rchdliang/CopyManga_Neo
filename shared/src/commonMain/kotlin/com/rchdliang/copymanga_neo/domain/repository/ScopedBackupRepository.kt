package com.rchdliang.copymanga_neo.domain.repository

import kotlinx.serialization.Serializable

@Serializable
enum class BackupScope {
    PREFERENCES, BOOKMARKS, HISTORY, COMICS, NOVELS, ACCOUNTS
}

@Serializable
enum class RestoreMode { MERGE, REPLACE }

enum class BackupFormat { ARCHIVE, LEGACY_SETTINGS, LEGACY_USER_DATA }

data class BackupPreview(val id: String, val scopes: Set<BackupScope>, val format: BackupFormat = BackupFormat.ARCHIVE)
enum class BackupPending { NONE, RESTART, UNLOCK_ACCOUNTS }

/** A sequential source. An empty chunk signals EOF. */
fun interface BackupInput {
    suspend fun read(maxBytes: Int): ByteArray
}

interface ScopedBackupRepository {
    val unlockAfterRestart: Boolean
    suspend fun export(scopes: Set<BackupScope>, password: String, write: suspend (ByteArray) -> Unit)
    suspend fun inspect(input: BackupInput): BackupPreview
    suspend fun restore(input: BackupInput, preview: BackupPreview, choices: Map<BackupScope, RestoreMode>, password: String): BackupPending
    suspend fun pending(): BackupPending
    suspend fun cancel()
    suspend fun unlockAccounts(password: String)
}
