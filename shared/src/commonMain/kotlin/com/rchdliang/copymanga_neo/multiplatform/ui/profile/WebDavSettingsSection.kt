package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.repository.WebDavSettings
import com.rchdliang.copymanga_neo.domain.repository.WebDavSyncRepository
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalWindowTextPasteClipboard
import com.rchdliang.copymanga_neo.multiplatform.ui.components.verticalScrollWithMouse
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

@Composable
internal fun WebDavSettingsSection(repository: WebDavSyncRepository) {
    val state by repository.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var editing by rememberSaveable { mutableStateOf(false) }
    ActiveRouteLaunchedEffect(repository) { repository.load() }
    val settings = state.settings
    val configured = settings.directory.isNotEmpty()
    ProfileSectionTitle("WebDAV 同步")
    ProfileListItem(Icons.Outlined.Cloud, "连接设置",
        if (configured) settings.directory else "在多台设备间同步阅读进度、书签和标注",
        index = 0, count = if (configured) 3 else 1, enabled = !state.syncing,
        onClick = { scope.launch { if (repository.load().isSuccess) editing = true } })
    if (configured) {
        ProfileListItem(Icons.Outlined.CloudSync, "自动同步", "切换章节或分卷、退出阅读器、编辑书签和标注时同步",
            index = 1, count = 3,
            onClick = { scope.launch { repository.setAutomatic(!settings.automatic) } },
            trailingContent = { Switch(checked = settings.automatic, onCheckedChange = null) })
        val last = if (state.lastSuccessAt > 0) {
            val time = Instant.fromEpochMilliseconds(state.lastSuccessAt).toLocalDateTime(TimeZone.currentSystemDefault())
            "上次同步 ${time.date} ${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"
        } else "尚未完成首次同步"
        ProfileListItem(Icons.Outlined.Sync, "立即同步", if (state.syncing) "正在同步…" else last,
            index = 2, count = 3, enabled = !state.syncing, onClick = { scope.launch { repository.sync() } })
        if (state.syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    state.error?.let { Text(it, Modifier.padding(8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
    if (editing && LocalRouteActive.current) {
        WebDavConnectionDialog(repository, settings, onDismiss = { editing = false })
    }
}

@Composable
private fun WebDavConnectionDialog(repository: WebDavSyncRepository, settings: WebDavSettings, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var directory by rememberSaveable { mutableStateOf(settings.directory) }
    var username by rememberSaveable { mutableStateOf(settings.username) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val first = settings.directory.isEmpty()
    fun submit(action: suspend () -> Result<Unit>) {
        if (busy) return
        busy = true
        scope.launch {
            try { action().onSuccess { onDismiss() }.onFailure { error = it.message } }
            finally { busy = false }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("WebDAV 连接") },
        text = {
            val clipboard = LocalWindowTextPasteClipboard.current ?: LocalClipboard.current
            CompositionLocalProvider(LocalClipboard provides clipboard) {
                Column(Modifier.verticalScrollWithMouse(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("各设备填写同一可写目录，同步历史、进度、书签、小说标注和书架阅读状态。所有设置由本机单独保存。",
                        style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(directory, { directory = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                        label = { Text("WebDAV 目录地址") }, placeholder = { Text("https://example.com/dav/") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    if (directory.trimStart().startsWith("http://", true)) {
                        Text("HTTP 会明文传输阅读数据和密码。Android 版需要 HTTPS 地址。", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedTextField(username, { username = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                        label = { Text("用户名") }, placeholder = { Text("匿名访问可留空") })
                    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                        label = { Text("密码或应用密码") }, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        placeholder = { if (settings.hasPassword && repository.persistentPassword &&
                            username == settings.username && directory.trimEnd('/') == settings.directory.trimEnd('/')) Text("留空沿用已保存的密码") })
                    if (!repository.persistentPassword) Text("此平台的 WebDAV 密码仅保留到应用关闭。", style = MaterialTheme.typography.bodySmall)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                    if (!first) TextButton(onClick = { submit(repository::disconnect) }, enabled = !busy) { Text("移除本机连接") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { submit { repository.configure(directory, username, password.ifEmpty { null }, first || settings.automatic) } },
                enabled = !busy && directory.isNotBlank()) { Text(if (first) "保存并开启同步" else "保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") } }
    )
}
