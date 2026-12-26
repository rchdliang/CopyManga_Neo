package com.rchdliang.copymanga_neo.domain.repository

import com.rchdliang.copymanga_neo.domain.model.AppSettings
import com.rchdliang.copymanga_neo.domain.model.HapticSettings
import com.rchdliang.copymanga_neo.domain.model.AppThemeMode
import com.rchdliang.copymanga_neo.domain.model.AppThemePalette
import com.rchdliang.copymanga_neo.domain.model.HomeRankPreferences
import com.rchdliang.copymanga_neo.domain.model.FavoritesSort
import kotlinx.coroutines.flow.Flow

interface AppSettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun setAutoCheckUpdates(enabled: Boolean): Result<Unit>
    suspend fun setIgnoredUpdateBuild(build: Int): Result<Unit>
    suspend fun setThemeMode(mode: AppThemeMode): Result<Unit>
    suspend fun updateThemePalette(transform: (AppThemePalette) -> AppThemePalette): Result<Unit>
    suspend fun setPredictiveBackEnabled(enabled: Boolean): Result<Unit>
    suspend fun setWifiOnlyDownloads(enabled: Boolean): Result<Unit>
    suspend fun setHaptics(settings: HapticSettings): Result<Unit>
    suspend fun setBlurNovelIllustrationPreviews(enabled: Boolean): Result<Unit>
    suspend fun setSimplifyChinese(enabled: Boolean): Result<Unit>
    suspend fun setSimplifyNovelText(enabled: Boolean): Result<Unit>
    suspend fun setCommentsEnabled(enabled: Boolean): Result<Unit>
    suspend fun initializeChineseDefault(languageTag: String): Result<Unit>
    suspend fun setComicImageConcurrency(count: Int): Result<Unit>
    suspend fun setComicDownloadLimitKiB(limit: Int): Result<Unit>

    /** 仅保存是否包含密码的选择，不保存凭据内容。 */
    suspend fun setCredentialExportPassword(enabled: Boolean): Result<Unit>

    suspend fun getHomeRankPreferences(): Result<HomeRankPreferences>
    suspend fun setHomeRankPreferences(preferences: HomeRankPreferences): Result<Unit>

    /** 搜索结果与发现结果分别保存布局偏好。 */
    suspend fun getSearchCompactLayout(keywordSearch: Boolean): Result<Boolean>
    suspend fun setSearchCompactLayout(keywordSearch: Boolean, compact: Boolean): Result<Unit>
    suspend fun getFavoritesNovelSelected(): Result<Boolean>
    suspend fun setFavoritesNovelSelected(selected: Boolean): Result<Unit>
    /** 漫画与轻小说书架分别保存排序偏好。 */
    suspend fun getFavoritesSort(novel: Boolean = false): Result<FavoritesSort>
    suspend fun setFavoritesSort(sort: FavoritesSort, novel: Boolean = false): Result<Unit>
    suspend fun resetDefaults(): Result<Unit>
}
