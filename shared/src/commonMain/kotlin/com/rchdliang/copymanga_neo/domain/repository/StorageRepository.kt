package com.rchdliang.copymanga_neo.domain.repository

import com.rchdliang.copymanga_neo.domain.model.StorageUsage

interface StorageRepository {
    val directories: StorageDirectories? get() = null
    suspend fun getUsage(): Result<StorageUsage>
    suspend fun clearImageCache(): Result<Unit>
    suspend fun clearNovelCache(): Result<Unit>
}

enum class StorageKind(val title: String) { CACHE("缓存目录"), DOWNLOAD("下载目录") }

data class StorageFolder(val current: String, val pending: String? = null, val isDefault: Boolean)

interface StorageDirectories {
    /** 桌面使用原生选择器，Android 提供系统可写的应用专属目录。 */
    val volumes: List<String>?
    fun folder(kind: StorageKind): StorageFolder
    fun destination(kind: StorageKind, parent: String?): String
    suspend fun schedule(kind: StorageKind, parent: String?)
    suspend fun cancel(kind: StorageKind)
}
