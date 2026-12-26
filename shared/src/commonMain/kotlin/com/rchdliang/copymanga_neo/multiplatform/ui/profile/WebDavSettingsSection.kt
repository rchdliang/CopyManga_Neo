package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.repository.WebDavSettings
import com.rchdliang.copymanga_neo.domain.repository.WebDavSyncRepository
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppAlertDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.DialogActionButton
import com.rchdliang.copymanga_neo.multiplatform.ui.components.DialogActionRole
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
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
        if (configured) settings.directory else "同步阅读进度、书签、标注和内容黑名单",
        index = 0, count = 2, enabled = !state.syncing,
        onClick = { scope.launch { if (repository.load().isSuccess) editing = true } })
    val status = when {
        !configured -> "未配置 WebDAV 服务器"
        state.syncing -> "正在同步…"
        state.lastSuccessAt > 0 -> {
            val time = Instant.fromEpochMilliseconds(state.lastSuccessAt).toLocalDateTime(TimeZone.currentSystemDefault())
            "上次同步 ${time.date} ${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"
        }
        else -> "尚未完成首次同步"
    }
    ProfileSwitchItem(
        Icons.Outlined.CloudSync, "自动同步", status,
        index = 1, count = 2, checked = configured && settings.automatic, enabled = configured,
        beforeSwitch = {
            IconButton(onClick = { scope.launch { repository.sync() } }, enabled = configured && !state.syncing) {
                Icon(Icons.Outlined.Refresh, contentDescription = "立即同步")
            }
        },
        onChange = { automatic -> scope.launch { repository.setAutomatic(automatic) } }
    )
    if (state.syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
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
    val password = remember { TextFieldState() }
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
    AppAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("WebDAV 连接") },
        text = {
            Column(Modifier.verticalScrollWithMouse(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("各设备填写同一可写目录，阅读数据和内容黑名单会同步到其中的「CopyManga Neo」文件夹。",
                    style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(directory, { directory = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                    label = { Text("WebDAV 目录地址") }, placeholder = { Text("https://example.com/dav/") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                if (directory.trimStart().startsWith("http://", true)) {
                    Text("HTTP 会明文传输阅读数据、黑名单和密码。Android 版需要 HTTPS 地址。", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(username, { username = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                    label = { Text("用户名") }, placeholder = { Text("匿名访问可留空") })
                OutlinedSecureTextField(password, Modifier.fillMaxWidth(), enabled = !busy,
                    label = { Text("密码或应用密码") }, textObfuscationMode = TextObfuscationMode.Hidden,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    placeholder = { if (settings.hasPassword && repository.persistentPassword &&
                        username == settings.username && directory.trimEnd('/') == settings.directory.trimEnd('/')) Text("留空沿用已保存的密码") })
                if (!repository.persistentPassword) Text("此平台的 WebDAV 密码仅保留到应用关闭。", style = MaterialTheme.typography.bodySmall)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                if (!first) DialogActionButton("移除本机连接", { submit(repository::disconnect) }, DialogActionRole.Destructive, enabled = !busy)
            }
        },
        confirmButton = {
            DialogActionButton(if (first) "保存并开启同步" else "保存", {
                submit { repository.configure(directory, username, password.text.toString().ifEmpty { null }, first || settings.automatic) }
            }, enabled = !busy && directory.isNotBlank())
        },
        dismissButton = { DialogActionButton("取消", onDismiss, DialogActionRole.Dismiss, enabled = !busy) }
    )
}
