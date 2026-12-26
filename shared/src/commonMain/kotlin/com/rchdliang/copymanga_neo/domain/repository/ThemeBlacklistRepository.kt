package com.rchdliang.copymanga_neo.domain.repository

import com.rchdliang.copymanga_neo.domain.model.Theme
import kotlinx.coroutines.flow.Flow

/** 漫画和轻小说共用标签名单，作品按类型和路径单独屏蔽。 */
interface ThemeBlacklistRepository {
    val blockedNovels: Flow<Map<String, String>>
    suspend fun setNovelBlocked(path: String, title: String, blocked: Boolean): Result<Unit>
    val blockedThemes: Flow<List<Theme>>
    val blockedComics: Flow<Map<String, String>>
    suspend fun setComicBlocked(path: String, title: String, blocked: Boolean): Result<Unit>
    val hideBlocked: Flow<Boolean>
    suspend fun setHideBlocked(hide: Boolean): Result<Unit>
    val isEnabled: Flow<Boolean>
    suspend fun setEnabled(enabled: Boolean): Result<Unit>
    suspend fun setBlocked(theme: Theme, blocked: Boolean): Result<Unit>
}
