package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import com.rchdliang.copymanga_neo.domain.repository.BackupPending
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.repository.WebDavSyncRepository
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ConfirmationDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalToastHost
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme

@Composable
internal fun DataSettingsScreen(
    onNavigateBack: () -> Unit,
    settings: SettingsViewModel,
    backup: SettingsBackupViewModel,
    webDav: WebDavSyncRepository,
    onManageDownloads: () -> Unit,
    onOpenLogs: () -> Unit
) {
    val state by settings.uiState.collectAsStateWithLifecycle()
    val backupState by backup.uiState.collectAsStateWithLifecycle()
    val toast = LocalToastHost.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { settings.refreshStorage() }
    ActiveRouteLaunchedEffect(state.message) { state.message?.let { toast.showToast(it); settings.clearMessage() } }
    ActiveRouteLaunchedEffect(backupState.message) { backupState.message?.let { toast.showToast(it); backup.clearMessage() } }
    var showBackup by rememberSaveable { mutableStateOf(false) }
    if (showBackup) {
        BackHandler { showBackup = false }
        ScopedBackupPage(backupState, { showBackup = false }, backup::selectExport, backup::selectRestore,
            backup::export, backup::chooseImport, backup::restore, backup::cancelRestore, backup::unlock)
        return
    }
    DataSettingsPage(
        state = state, onNavigateBack = onNavigateBack, onRefreshStorage = settings::refreshStorage,
        onManageDownloads = onManageDownloads,
        onClearCache = settings::clearImageCache, onResetDefaults = settings::resetGlobalDefaults,
        onOpenBackup = { showBackup = true }, backupPending = backupState.pending,
        onCredentialExportPasswordChange = settings::setCredentialExportPassword,
        onClearNovelCache = settings::clearNovelCache, onOpenLogs = onOpenLogs,
        directories = settings.directories,
        webDavSection = { WebDavSettingsSection(webDav) }
    )
}

private enum class DataSettingsAction { CLEAR_CACHE, CLEAR_NOVEL_CACHE, RESET_DEFAULTS }

@Composable
internal fun DataSettingsPage(
    state: SettingsUiState = SettingsUiState(isLoading = false, storageLoading = false),
    onNavigateBack: () -> Unit = {},
    onRefreshStorage: () -> Unit = {},
    onManageDownloads: () -> Unit = {},
    onClearCache: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    onResetDefaults: () -> Unit = {},
    onClearNovelCache: () -> Unit = {},
    onCredentialExportPasswordChange: (Boolean) -> Unit = {},
    backupPending: BackupPending = BackupPending.NONE,
    directories: com.rchdliang.copymanga_neo.domain.repository.StorageDirectories? = null,
    onOpenLogs: () -> Unit = {},
    webDavSection: @Composable () -> Unit = {}
) {
    var confirmation by rememberSaveable { mutableStateOf<DataSettingsAction?>(null) }
    val cache =
        state.storageUsage?.imageCacheBytes?.let { formatStorageBytes(it) }
            ?: if (state.storageLoading) "正在统计" else "暂不可用"
    val enabled = !state.isLoading && !state.isSaving
    val novelCache =
        state.storageUsage?.novelCacheBytes?.let { formatStorageBytes(it) }
            ?: if (state.storageLoading) "正在统计" else "暂不可用"
    ProfileSettingsScaffold(
        "存储与数据", onNavigateBack, state.storageLoading,
        onRefresh = { if (!state.storageLoading && !state.clearingCache) onRefreshStorage() }
    ) {
        StorageUsageCard(state.storageUsage, state.storageLoading)
        ProfileSectionTitle("下载与缓存")
        ProfileListItem(
            Icons.Outlined.Download, "管理已下载作品", "查看漫画、小说和下载任务",
            index = 0, count = 3, onClick = onManageDownloads,
            badge = state.storageUsage?.let { formatStorageBytes(it.downloadBytes) }
        )
        ProfileListItem(
            Icons.Outlined.DeleteSweep, "清理图片缓存",
            if (state.clearingCache && !state.clearingNovelCache) "正在清理" else cache,
            index = 1, count = 3,
            enabled = !state.clearingCache && !state.storageLoading && state.storageUsage != null,
            onClick = { confirmation = DataSettingsAction.CLEAR_CACHE })
        ProfileListItem(
            Icons.Outlined.DeleteSweep, "清理小说缓存",
            if (state.clearingNovelCache) "正在清理" else novelCache,
            index = 2, count = 3,
            badge = state.storageUsage?.let { "${it.novelCachedVolumes} 卷" },
            enabled = !state.clearingCache && !state.storageLoading && state.storageUsage != null,
            onClick = { confirmation = DataSettingsAction.CLEAR_NOVEL_CACHE }
        )
        state.storageError?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(8.dp)
            )
        }
        directories?.let { StorageDirectorySection(it) }
        webDavSection()
        ProfileSectionTitle("数据迁移")
        ProfileListItem(Icons.Outlined.FileDownload, "备份与恢复", when (backupPending) {
            BackupPending.RESTART -> "已安排恢复，重启后生效"
            BackupPending.UNLOCK_ACCOUNTS -> "登录状态等待解锁"
            BackupPending.NONE -> "选择要保存或恢复的数据"
        }, index = 0, count = 1, onClick = onOpenBackup)
        ProfileSectionTitle("登录凭据")
        ProfileListItem(
            Icons.Outlined.Key, "复制凭据时包含密码", "用于「我的」中的登录凭据导出",
            index = 0, count = 1, enabled = !state.isLoading && !state.isSaving,
            onClick = { onCredentialExportPasswordChange(!state.settings.includePasswordInCredentialExport) },
            trailingContent = {
                Switch(
                    checked = state.settings.includePasswordInCredentialExport,
                    onCheckedChange = onCredentialExportPasswordChange,
                    enabled = !state.isLoading && !state.isSaving
                )
            }
        )
        ProfileSectionTitle("维护")
        ProfileListItem(
            Icons.Outlined.Description, "诊断日志", "导出错误、崩溃与网络请求日志",
            index = 0, count = 2, onClick = onOpenLogs)
        ProfileListItem(
            Icons.Outlined.Restore, "恢复默认偏好", "恢复主题、下载和全局阅读默认值",
            index = 1, count = 2, enabled = enabled,
            onClick = { confirmation = DataSettingsAction.RESET_DEFAULTS })
        state.error?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(8.dp)
            )
        }
    }
    confirmation?.let { action ->
        val clear = action != DataSettingsAction.RESET_DEFAULTS
        val clearNovel = action == DataSettingsAction.CLEAR_NOVEL_CACHE
        ConfirmationDialog(
            title = if (clearNovel) "清理小说阅读缓存？" else if (clear) "清理图片缓存？" else "恢复默认偏好？",
            description = if (clearNovel) "将清理浏览和阅读小说时产生的临时缓存。手动下载的正文和插图会保留，可前往「下载」页删除。"
                else if (clear) "已下载漫画和小说不受影响。"
                else "账号、下载和漫画独立设置不变。",
            confirmLabel = if (clear) "清理" else "恢复",
            onConfirm = {
                confirmation = null
                when (action) {
                    DataSettingsAction.CLEAR_CACHE -> onClearCache()
                    DataSettingsAction.CLEAR_NOVEL_CACHE -> onClearNovelCache()
                    DataSettingsAction.RESET_DEFAULTS -> onResetDefaults()
                }
            },
            onDismiss = { confirmation = null },
            confirmEnabled = enabled && !state.clearingCache,
            destructive = action != DataSettingsAction.CLEAR_CACHE
        )
    }
}

@Preview(name = "存储与数据 · 手机", showBackground = true)
@Composable
private fun DataSettingsPreview() {
    CopyManga_NeoTheme { DataSettingsPage() }
}
