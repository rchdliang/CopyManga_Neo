package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.repository.*
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppSelectionMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ConfirmationDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive

internal val BackupScope.title get() = when (this) {
    BackupScope.PREFERENCES -> "偏好设置"
    BackupScope.BOOKMARKS -> "书签与标注"
    BackupScope.HISTORY -> "阅读记录"
    BackupScope.COMICS -> "已下载漫画"
    BackupScope.NOVELS -> "已下载轻小说"
    BackupScope.ACCOUNTS -> "账号登录状态"
}
private fun BackupScope.displayTitle(format: BackupFormat?) =
    if (this == BackupScope.BOOKMARKS && format == BackupFormat.LEGACY_SETTINGS) "书签" else title

private val BackupScope.icon get() = when (this) {
    BackupScope.PREFERENCES -> Icons.Outlined.Tune
    BackupScope.BOOKMARKS -> Icons.Outlined.Bookmarks
    BackupScope.HISTORY -> Icons.Outlined.History
    BackupScope.COMICS -> Icons.Outlined.Collections
    BackupScope.NOVELS -> Icons.AutoMirrored.Outlined.LibraryBooks
    BackupScope.ACCOUNTS -> Icons.Outlined.Key
}
private val BackupScope.detail get() = when (this) {
    BackupScope.PREFERENCES -> "应用、阅读器与内容黑名单"
    BackupScope.BOOKMARKS -> "漫画和小说书签、小说标注"
    BackupScope.HISTORY -> "历史、进度与书架阅读状态"
    BackupScope.COMICS -> "章节图片与已保存的评论"
    BackupScope.NOVELS -> "本地下载的分卷正文与插图"
    BackupScope.ACCOUNTS -> "用备份密码加密 Web 和 App 会话"
}
private fun choiceLabel(mode: RestoreMode?) = when (mode) {
    null -> "跳过"
    RestoreMode.MERGE -> "合并"
    RestoreMode.REPLACE -> "替换"
}

private val BackupScope.mergeDetail get() = when (this) {
    BackupScope.PREFERENCES -> "应用备份偏好，合并逐书设置与标签"
    BackupScope.BOOKMARKS -> "相同位置去重，保留较新标注"
    BackupScope.HISTORY -> "合并历史，保留较新的阅读位置"
    BackupScope.COMICS -> "补齐本地缺少的章节"
    BackupScope.NOVELS -> "补齐本地缺少的分卷与插图"
    BackupScope.ACCOUNTS -> "补入尚未登录的请求模式"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ScopedBackupPage(
    state: SettingsBackupUiState, onBack: () -> Unit,
    selectExport: (BackupScope) -> Unit, selectRestore: (BackupScope, RestoreMode?) -> Unit,
    onExport: (String) -> Unit, onChooseFile: () -> Unit, onRestore: (String) -> Unit,
    onCancel: () -> Unit, onUnlock: (String) -> Unit
) {
    var importing by rememberSaveable { mutableStateOf(state.preview != null || state.pending != BackupPending.NONE) }
    val password = remember(importing, state.preview?.id, state.pending) { TextFieldState() }
    val repeatPassword = remember(importing) { TextFieldState() }
    var confirming by rememberSaveable { mutableStateOf(false) }
    val scopes = if (importing) BackupScope.entries.filter { it in state.preview?.scopes.orEmpty() } else BackupScope.entries
    val accounts = if (importing) BackupScope.ACCOUNTS in state.choices else BackupScope.ACCOUNTS in state.exportScopes
    LaunchedEffect(state.pending) { if (state.pending != BackupPending.NONE) importing = true }
    LaunchedEffect(accounts) { if (!accounts) { password.clearText(); repeatPassword.clearText() } }
    LaunchedEffect(state.message) { if (state.message != null) { password.clearText(); repeatPassword.clearText() } }

    ProfileSettingsScaffold("备份与恢复", onBack, belowTopBar = {
        if (state.busy) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.exporting) Text("正在导出备份…", style = MaterialTheme.typography.bodyMedium)
                LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("备份", "恢复").forEachIndexed { i, label ->
                SegmentedButton(selected = importing == (i == 1), enabled = !state.busy,
                    onClick = { importing = i == 1 }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
            }
        }
        val pending = importing && state.pending != BackupPending.NONE
        if (pending) {
            ProfileSectionTitle(if (state.pending == BackupPending.RESTART) "已安排恢复" else "解锁登录状态")
            if (state.pending == BackupPending.RESTART) {
                Text("完全退出并重新打开应用后生效。", style = MaterialTheme.typography.bodyMedium)
            } else {
                BackupPasswordField("备份密码", password, !state.busy)
                Button({ onUnlock(password.text.toString()) }, enabled = !state.busy && password.text.isNotBlank()) { Text("恢复登录状态") }
            }
            TextButton(onCancel, enabled = !state.busy) { Text(if (state.pending == BackupPending.RESTART) "取消待恢复项目" else "跳过登录状态") }
        } else {
            if (importing) {
                FilledTonalButton(onChooseFile, Modifier.padding(vertical = 8.dp), enabled = !state.busy) {
                    Icon(Icons.Outlined.FolderOpen, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.preview == null) "选择备份文件" else "重新选择文件")
                }
                val fileHint = when (state.preview?.format) {
                    null -> "支持本应用的 ZIP 备份和旧版 JSON 备份。"
                    BackupFormat.LEGACY_SETTINGS -> "旧版设置备份"
                    BackupFormat.LEGACY_USER_DATA -> "旧版用户数据备份"
                    BackupFormat.ARCHIVE -> null
                }
                if (fileHint != null) Text(fileHint,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (scopes.isNotEmpty()) ProfileSectionTitle(if (importing) "恢复范围" else "备份范围")
            scopes.forEachIndexed { i, scope -> key(scope) {
                var expanded by remember { mutableStateOf(false) }
                val mode = state.choices[scope]
                val checked = scope in state.exportScopes
                Box {
                    ProfileListItem(scope.icon, scope.displayTitle(if (importing) state.preview?.format else null),
                        if (!importing) scope.detail else when (mode) {
                            RestoreMode.MERGE -> if (scope == BackupScope.BOOKMARKS && state.preview?.format == BackupFormat.LEGACY_SETTINGS)
                                "合并书签，相同位置去重" else scope.mergeDetail
                            RestoreMode.REPLACE -> "用备份替换本地此项"
                            null -> null
                        }, i, scopes.size, enabled = !state.busy,
                        modifier = if (importing) Modifier else Modifier.semantics {
                            role = Role.Checkbox; toggleableState = ToggleableState(checked)
                        },
                        onClick = { if (importing) expanded = true else selectExport(scope) },
                        trailingContent = {
                            if (importing) {
                                Text(choiceLabel(mode), color = MaterialTheme.colorScheme.primary)
                            } else Checkbox(checked, onCheckedChange = null, enabled = !state.busy)
                        })
                    if (importing && LocalRouteActive.current) Box(Modifier.align(Alignment.CenterEnd)) {
                        AppSelectionMenu(expanded, { expanded = false }, listOf(null, RestoreMode.MERGE, RestoreMode.REPLACE),
                            mode, ::choiceLabel) { selectRestore(scope, it) }
                    }
                }
            } }
            if (accounts && scopes.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                BackupPasswordField("备份密码", password, !state.busy)
                if (!importing) BackupPasswordField("确认备份密码", repeatPassword, !state.busy)
            }
            if (scopes.isNotEmpty()) {
                val count = if (importing) state.choices.size else state.exportScopes.size
                val enabled = !state.busy && count > 0 && (!accounts || password.text.isNotBlank() && (importing || password.text.toString() == repeatPassword.text.toString()))
                if (importing && state.choices.keys.any { it != BackupScope.ACCOUNTS }) {
                    Text(if (accounts && state.unlockAfterRestart) "重启后恢复数据，再用备份密码解锁本次登录。"
                        else "重启后恢复，重启前可取消。", Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button({
                    if (!importing) onExport(password.text.toString())
                    else if (RestoreMode.REPLACE in state.choices.values) confirming = true
                    else onRestore(password.text.toString())
                }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), enabled = enabled) {
                    Text(if (importing) "恢复 $count 项" else "备份 $count 项")
                }
            }
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
    if (confirming) ConfirmationDialog(
        title = "替换所选数据？",
        description = state.choices.filterValues { it == RestoreMode.REPLACE }.keys.joinToString("、") { it.displayTitle(state.preview?.format) } +
            "将以备份为准，本地独有的条目会移除。",
        confirmLabel = "恢复",
        onConfirm = { confirming = false; onRestore(password.text.toString()) },
        onDismiss = { confirming = false },
        confirmEnabled = !state.busy && (!accounts || password.text.isNotBlank()),
        destructive = true
    )
}

@Composable
private fun BackupPasswordField(label: String, state: TextFieldState, enabled: Boolean) {
    OutlinedSecureTextField(state, Modifier.fillMaxWidth(), enabled = enabled,
        label = { Text(label) }, textObfuscationMode = TextObfuscationMode.Hidden,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
}
