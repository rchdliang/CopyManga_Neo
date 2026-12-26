package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.domain.model.Theme
import com.rchdliang.copymanga_neo.domain.model.matches
import com.rchdliang.copymanga_neo.domain.repository.ThemeBlacklistRepository
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class BlockedTheme(val name: String, @SerialName("path_word") val path: String? = null) {
    fun model() = Theme(name, path)
}
@Serializable
internal data class BlacklistDocument(
    val enabled: Boolean = true,
    val hideBlocked: Boolean = false,
    val versions: Map<String, Long> = emptyMap(),
    @SerialName("blocked_themes") val themes: List<BlockedTheme> = emptyList(),
    @SerialName("blocked_comics") val comics: Map<String, String> = emptyMap(),
    @SerialName("blocked_novels") val novels: Map<String, String> = emptyMap()
) {
    val tags by lazy { themes.map { it.model() } }
}

/** Disabling filtering retains the saved tags; unknown or corrupt storage never gets overwritten. */
class PortableThemeBlacklist(storage: DocumentStorage, private val onChanged: () -> Unit = {}) : ThemeBlacklistRepository {
    private val document = DocumentStore(storage, WebDavRows.BLACKLIST, BlacklistDocument.serializer(), BlacklistDocument())
    internal val webDav = WebDavSection(
        document,
        portable = { it.copy(enabled = true, hideBlocked = false) },
        restoreLocal = { current, merged -> merged.copy(enabled = current.enabled, hideBlocked = current.hideBlocked) },
        mergeValues = { _, local, remote -> mergeBlacklists(local, remote) }
    )
    override val hideBlocked = document.state.map { it.hideBlocked }.distinctUntilChanged()
    override suspend fun setHideBlocked(hide: Boolean) = document.update { it.copy(hideBlocked = hide) }

    private suspend fun change(transform: (BlacklistDocument) -> BlacklistDocument) =
        document.update { old -> old.recordChanges(transform(old)) }.onSuccess { onChanged() }

    override val blockedComics = document.state.map { it.comics }.distinctUntilChanged()
    override val blockedNovels = document.state.map { it.novels }.distinctUntilChanged()

    override suspend fun setNovelBlocked(path: String, title: String, blocked: Boolean) = change {
        require(path.isNotBlank()) { "轻小说标识无效" }
        it.copy(novels = if (blocked) it.novels + (path to title.ifBlank { path }) else it.novels - path)
    }

    internal fun blocks(path: String, themes: List<Theme>?): Boolean {
        val saved = document.state.value
        return path in saved.comics || (saved.enabled && saved.themes.isNotEmpty() &&
            themes.orEmpty().any { tag -> saved.tags.any { it.matches(tag) } })
    }

    override suspend fun setComicBlocked(path: String, title: String, blocked: Boolean) = change {
        require(path.isNotBlank() && !path.startsWith("novel:")) { "漫画标识无效" }
        it.copy(comics = if (blocked) it.comics + (path to title.ifBlank { path }) else it.comics - path)
    }

    override val isEnabled = document.state.map { it.enabled }.distinctUntilChanged()
    override val blockedThemes = document.state.map { value -> value.tags }.distinctUntilChanged()
    val error = document.error
    suspend fun initialize() = document.load()
    override suspend fun setEnabled(enabled: Boolean) = document.update { it.copy(enabled = enabled) }
    override suspend fun setBlocked(theme: Theme, blocked: Boolean) = change {
        it.copy(themes = it.themes.changed(theme, blocked))
    }

    private fun List<BlockedTheme>.changed(theme: Theme, blocked: Boolean): List<BlockedTheme> {
        require(theme.name.isNotBlank()) { "标签名称不能为空" }
        val retained = filterNot { it.model().matches(theme) }
        return if (blocked) retained + BlockedTheme(theme.name, theme.pathWord) else retained
    }
}
