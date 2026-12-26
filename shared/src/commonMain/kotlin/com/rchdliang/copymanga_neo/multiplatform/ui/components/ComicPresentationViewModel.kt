package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.repository.ComicMetadataRepository
import com.rchdliang.copymanga_neo.domain.repository.ComicLoadingSettings
import com.rchdliang.copymanga_neo.domain.repository.ThemeBlacklistRepository
import kotlinx.coroutines.flow.*

// 每次发射是独立快照。避免在主线程对整张元数据表做结构比较，展示字段由消费者按路径判等。
class ComicPresentationUiState(
    val metadata: Map<String, ComicCardMetadata> = emptyMap(),
    val blocked: List<Theme> = emptyList(),
    val ready: Boolean = false,
    val failures: Map<String, String> = emptyMap(),
    val cacheScope: String = "",
    val loading: ComicLoadingSettings = ComicLoadingSettings(ComicLoadingMode.FULL, ComicRefreshInterval.WEEKLY),
    val blockedComics: Set<String> = emptySet(),
    val blockedNovels: Set<String> = emptySet(),
    val hideBlocked: Boolean = false
) {
    internal fun visibleComics(books: List<ComicSummary>, detailed: Boolean) =
        if (!hideBlocked) books else books.filterNot { visibility(it.pathWord, detailed) == ComicCoverVisibility.BLURRED }

    internal fun visibleNovels(books: List<NovelBook>, detailed: Boolean, resolved: Map<String, NovelBook> = emptyMap()) =
        if (!hideBlocked) books else books.filterNot {
            visibility(novelCardKey(it.path), detailed, resolved[it.path]?.withFallback(it) ?: it) == ComicCoverVisibility.BLURRED
        }

    fun visibility(path: String?, detailed: Boolean = false, novel: NovelBook? = null): ComicCoverVisibility = when {
        path.isNullOrBlank() -> ComicCoverVisibility.VISIBLE
        !ready -> ComicCoverVisibility.PENDING
        path.startsWith("novel:") -> novelVisibility(path, detailed, novel)
        path in blockedComics -> ComicCoverVisibility.BLURRED
        loading.mode == ComicLoadingMode.FULL -> comicCoverVisibility(true, blocked, metadata[path])
        loading.mode == ComicLoadingMode.ON_DEMAND && detailed &&
            metadata[path]?.themes.orEmpty().any { blocked.blocks(it) } -> ComicCoverVisibility.BLURRED
        else -> ComicCoverVisibility.VISIBLE
    }

    private fun novelVisibility(key: String, detailed: Boolean, book: NovelBook?): ComicCoverVisibility {
        if (key.removePrefix("novel:") in blockedNovels) return ComicCoverVisibility.BLURRED
        val tags = blocked
        if (tags.isEmpty() || loading.mode == ComicLoadingMode.OFF ||
            (!detailed && loading.mode == ComicLoadingMode.ON_DEMAND)) return ComicCoverVisibility.VISIBLE
        val cached = metadata[key]?.themes
        val listed = book?.themes.orEmpty()
        return when {
            cached.orEmpty().any { tags.blocks(it) } || listed.any { tags.blocks(it.asTheme()) } -> ComicCoverVisibility.BLURRED
            cached == null && listed.isEmpty() && loading.mode == ComicLoadingMode.FULL -> ComicCoverVisibility.PENDING
            else -> ComicCoverVisibility.VISIBLE
        }
    }
}

class ComicPresentationViewModel(
    private val repository: ComicMetadataRepository,
    blacklist: ThemeBlacklistRepository
) : ViewModel() {
    init {
        // 即使关闭自动请求，也要恢复本地缓存供长按预览使用。
        repository.preload(emptyList())
    }

    val uiState = combine(
        repository.metadata, repository.failures, repository.cacheScope, repository.loadingSettings,
        combine(blacklist.blockedThemes, blacklist.isEnabled, blacklist.blockedComics, blacklist.blockedNovels, blacklist.hideBlocked) {
                themes, enabled, comics, novels, hide ->
            ComicPresentationUiState(blocked = if (enabled) themes else emptyList(), blockedComics = comics.keys,
                blockedNovels = novels.keys, hideBlocked = hide)
        }
    ) { metadata, failures, cacheScope, loading, blocked ->
        ComicPresentationUiState(metadata, blocked.blocked, cacheScope.isNotEmpty(), failures,
            cacheScope, loading, blocked.blockedComics, blocked.blockedNovels, blocked.hideBlocked)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ComicPresentationUiState())

    fun preload(paths: List<String>, preview: Boolean = false) = repository.preload(paths, preview)

    suspend fun loadCard(path: String) = repository.loadCard(path)

    fun retry(path: String) = repository.retry(path)
}
