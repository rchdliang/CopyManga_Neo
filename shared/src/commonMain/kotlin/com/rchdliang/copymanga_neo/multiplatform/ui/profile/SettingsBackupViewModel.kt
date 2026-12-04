package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.repository.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

internal val defaultBackupScopes = setOf(BackupScope.PREFERENCES, BackupScope.BOOKMARKS, BackupScope.HISTORY)

data class SettingsBackupUiState(
    val exportScopes: Set<BackupScope> = defaultBackupScopes,
    val preview: BackupPreview? = null,
    val choices: Map<BackupScope, RestoreMode> = emptyMap(),
    val pending: BackupPending = BackupPending.NONE,
    val unlockAfterRestart: Boolean = false,
    val busy: Boolean = false,
    val exporting: Boolean = false,
    val message: String? = null,
    val error: String? = null
)

class SettingsBackupViewModel(
    repository: SettingsBackupRepository, private val platform: ProfilePlatform,
    private val savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {
    private val archive = repository.scoped
    private val state = MutableStateFlow(SettingsBackupUiState(
        unlockAfterRestart = archive.unlockAfterRestart,
        exportScopes = savedState.get<String>("backup_scope_names")?.split(',')?.mapNotNull {
            value -> BackupScope.entries.find { it.name == value }
        }?.toSet() ?: defaultBackupScopes))
    val uiState = state.asStateFlow()
    private var source: String? = savedState["backup_source"]

    init {
        runOperation {
            val pending = withContext(Dispatchers.Default) { archive.pending() }
            state.update { it.copy(pending = pending) }
            if (pending == BackupPending.NONE) {
                when (savedState.get<String>("backup_picker")) {
                    "open" -> pickImport()
                    "save" -> {
                        // An OS picker can outlive its Activity. The password never enters saved state.
                        val target = platform.createDocument("CopyManga-Neo-backup.zip", "application/zip").getOrThrow()
                        if (target != null) savedState["backup_destination"] = target
                        savedState.remove<String>("backup_picker")
                    }
                    else -> source?.let { inspect(it, restoreChoices = true) }
                }
            }
        }
    }

    fun clearMessage() { state.update { it.copy(message = null) } }
    fun selectExport(scope: BackupScope) {
        if (state.value.busy) return
        state.update { it.copy(exportScopes = if (scope in it.exportScopes) it.exportScopes - scope else it.exportScopes + scope) }
        savedState["backup_scope_names"] = state.value.exportScopes.joinToString(",") { it.name }
    }
    fun selectRestore(scope: BackupScope, mode: RestoreMode?) {
        if (state.value.busy || scope !in state.value.preview?.scopes.orEmpty()) return
        state.update { it.copy(choices = if (mode == null) it.choices - scope else it.choices + (scope to mode)) }
        saveChoices()
    }
    private fun saveChoices() {
        savedState["backup_choices"] = state.value.choices.entries.joinToString(",") { "${it.key.name}=${it.value.name}" }
    }

    fun export(password: String) = runOperation {
        val selected = state.value.exportScopes
        require(selected.isNotEmpty())
        savedState["backup_picker"] = "save"
        val target = try {
            savedState.get<String>("backup_destination") ?: platform.createDocument("CopyManga-Neo-backup.zip", "application/zip").getOrThrow()
        } finally { savedState.remove<String>("backup_picker") }
        if (target != null) {
            savedState.remove<String>("backup_destination")
            state.update { it.copy(exporting = true) }
            withContext(Dispatchers.Default) {
                platform.writeBackup(target) { write -> archive.export(selected, password, write) }
            }
            state.update { it.copy(message = "已备份 ${selected.size} 项") }
        }
    }
    fun chooseImport() = runOperation { pickImport() }
    private suspend fun pickImport() {
        savedState["backup_picker"] = "open"
        val ref = try { platform.openDocument(listOf("application/zip", "application/json", "text/plain", "application/octet-stream")).getOrThrow() }
        finally { savedState.remove<String>("backup_picker") }
        if (ref != null) inspect(ref, restoreChoices = false)
    }
    private suspend fun inspect(ref: String, restoreChoices: Boolean) {
        val preview = withContext(Dispatchers.Default) { platform.readBackup(ref, archive::inspect) }
        val previous = if (restoreChoices && savedState.get<String>("backup_id") == preview.id)
            savedState.get<String>("backup_choices") else null
        val choices = if (previous == null) preview.scopes.filterNot { it == BackupScope.ACCOUNTS }.associateWith { RestoreMode.MERGE }
            else preview.scopes.mapNotNull { scope ->
                previous.split(',').firstOrNull { it.startsWith(scope.name + "=") }?.substringAfter('=')?.let {
                    mode -> RestoreMode.entries.find { it.name == mode }?.let { scope to it }
                }
            }.toMap()
        source = ref
        savedState["backup_source"] = ref
        savedState["backup_id"] = preview.id
        state.update { it.copy(preview = preview, choices = choices) }
        saveChoices()
    }
    fun restore(password: String) = runOperation {
        val current = state.value
        val preview = requireNotNull(current.preview)
        val ref = requireNotNull(source)
        val status = withContext(Dispatchers.Default) {
            platform.readBackup(ref) { input -> archive.restore(input, preview, current.choices, password) }
        }
        source = null
        savedState.remove<String>("backup_source")
        savedState.remove<String>("backup_id")
        savedState.remove<String>("backup_choices")
        state.update { it.copy(pending = status, preview = null, choices = emptyMap(),
            message = if (status == BackupPending.RESTART) "已安排恢复，重启应用后生效" else "登录状态已恢复") }
    }
    fun cancelRestore() = runOperation {
        withContext(Dispatchers.Default) { archive.cancel() }
        state.update { it.copy(pending = BackupPending.NONE, message = "已取消待恢复项目") }
    }
    fun unlock(password: String) = runOperation {
        withContext(Dispatchers.Default) { archive.unlockAccounts(password) }
        state.update { it.copy(pending = BackupPending.NONE, message = "登录状态已恢复") }
    }

    private fun runOperation(block: suspend () -> Unit) {
        if (state.value.busy) return
        state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try { block() }
            catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) {
                val message = if (error is SerializationException) null else error.message?.takeIf { value ->
                    value.length <= 96 && value.any { it in '\u4e00'..'\u9fff' } && value.none { it in "\r\n{}" }
                }
                val pending = try { withContext(Dispatchers.Default) { archive.pending() } }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { state.value.pending }
                state.update { it.copy(pending = pending, error = message ?: "无法完成备份操作，请检查文件、密码和可用空间") }
            } finally { state.update { it.copy(busy = false, exporting = false) } }
        }
    }
}
