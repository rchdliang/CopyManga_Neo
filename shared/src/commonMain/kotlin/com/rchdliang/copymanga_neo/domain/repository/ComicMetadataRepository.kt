package com.rchdliang.copymanga_neo.domain.repository

import com.rchdliang.copymanga_neo.domain.model.ComicCardMetadata
import com.rchdliang.copymanga_neo.domain.model.ComicLoadingMode
import com.rchdliang.copymanga_neo.domain.model.ComicRefreshInterval
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class ComicLoadingSettings(val mode: ComicLoadingMode, val interval: ComicRefreshInterval)

interface ComicMetadataRepository {
    val loadingSettings: Flow<ComicLoadingSettings>
    val metadata: StateFlow<Map<String, ComicCardMetadata>>
    val failures: StateFlow<Map<String, String>>
    val cacheScope: StateFlow<String>
    fun preload(paths: List<String>, preview: Boolean = false)
    suspend fun loadCard(path: String)
    fun retry(path: String)
}
