package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.ComicExportLocation
import com.rchdliang.copymanga_neo.domain.repository.StorageDirectories
import com.rchdliang.copymanga_neo.domain.repository.StorageFolder
import com.rchdliang.copymanga_neo.domain.repository.StorageKind
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppAlertDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.DialogActionButton
import com.rchdliang.copymanga_neo.multiplatform.ui.components.DialogActionRole
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MetadataPill
import com.rchdliang.copymanga_neo.multiplatform.ui.components.verticalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.export.LocalComicExportPlatform
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun StorageDirectorySection(directories: StorageDirectories) {
    ProfileSectionTitle("存储位置")
    for (kind in StorageKind.entries) {
        var folder by remember(directories, kind) { mutableStateOf(directories.folder(kind)) }
        var open by rememberSaveable(kind.name) { mutableStateOf(false) }
        val defaultPath = remember(directories, kind) { directories.destination(kind, null) }
        val badge = storageBadge(folder, directories.volumes)
        ProfileListItem(
            icon = Icons.Outlined.Folder,
            label = kind.title,
            supportingText = storageSubtitle(folder, defaultPath, directories.volumes),
            badgeContent = { StorageLocationBadge(badge) },
            index = kind.ordinal,
            count = StorageKind.entries.size,
            onClick = { open = true }
        )
        if (open && LocalRouteActive.current) {
            StorageDirectoryDialog(directories, kind) {
                folder = directories.folder(kind)
                open = false
            }
        }
    }
}

@Composable
internal fun StorageDirectoryDialog(
    directories: StorageDirectories,
    kind: StorageKind,
    initialSelectedParent: String? = null,
    dismiss: () -> Unit
) {
    val picker = LocalComicExportPlatform.current
    val scope = rememberCoroutineScope()
    val folder = directories.folder(kind)
    val volumes = directories.volumes
    val defaultPath = remember(directories, kind) { directories.destination(kind, null) }

    val currentVolume = remember(folder, volumes) {
        if (volumes == null || folder.isDefault) null else matchVolumePath(folder.current, volumes)
    }
    var selectedVolume by remember(folder, volumes, initialSelectedParent) {
        mutableStateOf(initialSelectedParent ?: currentVolume)
    }
    var pickedParent by remember(folder, initialSelectedParent) {
        mutableStateOf(if (volumes == null) initialSelectedParent else null)
    }
    var resetToDefault by remember(folder) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val nextParent = when {
        volumes != null -> selectedVolume
        resetToDefault -> null
        else -> pickedParent
    }
    val hasSelection = when {
        volumes != null -> selectedVolume != currentVolume || (selectedVolume == null && !folder.isDefault)
        else -> resetToDefault || pickedParent != null
    }
    val target = when {
        folder.pending != null -> folder.pending
        !hasSelection -> null
        else -> directories.destination(kind, nextParent)
    }

    fun perform(action: suspend () -> Unit) {
        busy = true
        error = null
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "无法设置目录，请检查存储权限和剩余空间"
            } finally {
                busy = false
            }
        }
    }

    AppAlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text(kind.title) },
        text = {
            Column(
                Modifier.verticalScrollWithMouse(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when {
                    folder.pending != null -> {
                        PathSummaryCard(
                            label = "当前位置",
                            value = displayLocation(folder.current, folder.isDefault, defaultPath, volumes)
                        )
                        PathSummaryCard(
                            label = "待迁移至",
                            value = displayLocation(folder.pending, folder.pending == defaultPath, defaultPath, volumes),
                            highlighted = true
                        )
                        Text(
                            "重启应用后自动迁移文件。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    volumes != null -> {
                        Column(
                            Modifier.selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StorageVolumeOption(
                                title = "默认位置",
                                subtitle = "应用内部存储",
                                selected = selectedVolume == null,
                                isCurrent = folder.isDefault,
                                enabled = !busy,
                                onClick = { selectedVolume = null; error = null }
                            )
                            volumes.forEachIndexed { index, path ->
                                StorageVolumeOption(
                                    title = volumeLabel(index, volumes.size),
                                    subtitle = volumeSubtitle(index, path),
                                    selected = selectedVolume == path,
                                    isCurrent = !folder.isDefault && currentVolume == path,
                                    enabled = !busy,
                                    onClick = { selectedVolume = path; error = null }
                                )
                            }
                        }
                        if (volumes.isEmpty()) {
                            Text(
                                "当前设备没有可用的外部存储位置。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                "重启应用后自动迁移，卸载时文件会一并删除。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    else -> {
                        PathSummaryCard(
                            label = if (folder.isDefault) "当前位置（默认）" else "当前位置",
                            value = folder.current
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                enabled = !busy,
                                onClick = {
                                    perform {
                                        val location = ComicExportLocation(true, kind.title, "vnd.android.document/directory")
                                        checkNotNull(picker) { "无法打开文件夹选择器" }.pickDestination(location)
                                            .getOrThrow()?.let {
                                                pickedParent = it
                                                resetToDefault = false
                                            }
                                    }
                                }
                            ) {
                                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("选择文件夹")
                            }
                            if (!folder.isDefault) {
                                TextButton(
                                    enabled = !busy && !resetToDefault,
                                    onClick = {
                                        resetToDefault = true
                                        pickedParent = null
                                        error = null
                                    }
                                ) {
                                    Text("恢复默认")
                                }
                            }
                        }
                        if (target != null && target != folder.current) {
                            PathSummaryCard(
                                label = if (resetToDefault) "将恢复为默认位置" else "将迁移至",
                                value = target,
                                highlighted = true
                            )
                            Text(
                                "重启应用后自动迁移，请预留足够空间。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (folder.pending != null) {
                DialogActionButton(
                    label = "取消迁移",
                    onClick = { perform { directories.cancel(kind); dismiss() } },
                    role = DialogActionRole.Destructive,
                    enabled = !busy
                )
            } else {
                DialogActionButton(
                    label = "确认迁移",
                    onClick = { perform { directories.schedule(kind, nextParent); dismiss() } },
                    role = DialogActionRole.Confirm,
                    enabled = !busy && target != null && target != folder.current
                )
            }
        },
        dismissButton = {
            DialogActionButton(
                label = if (folder.pending != null) "关闭" else "取消",
                onClick = dismiss,
                role = DialogActionRole.Dismiss,
                enabled = !busy
            )
        }
    )
}

@Composable
private fun StorageVolumeOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    isCurrent: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val border = if (selected) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
    } else {
        null
    }
    Surface(
        shape = shape,
        color = containerColor,
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RadioButton(selected = selected, onClick = null, enabled = enabled)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (isCurrent) {
                        Text(
                            "当前",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PathSummaryCard(label: String, value: String, highlighted: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private enum class StorageBadgeTone { Default, Custom, Pending }

private data class StorageBadge(val text: String, val tone: StorageBadgeTone)

@Composable
private fun StorageLocationBadge(badge: StorageBadge) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (badge.tone) {
        StorageBadgeTone.Default -> colors.secondaryContainer to colors.onSecondaryContainer
        StorageBadgeTone.Custom -> colors.primary to colors.onPrimary
        StorageBadgeTone.Pending -> colors.tertiary to colors.onTertiary
    }
    MetadataPill(
        text = badge.text,
        compact = true,
        shape = MaterialTheme.shapes.extraSmall,
        containerColor = container,
        contentColor = content
    )
}

private fun storageBadge(folder: StorageFolder, volumes: List<String>?): StorageBadge {
    if (folder.pending != null) return StorageBadge("待迁移", StorageBadgeTone.Pending)
    if (folder.isDefault) return StorageBadge("默认", StorageBadgeTone.Default)
    if (volumes == null) return StorageBadge("自定义", StorageBadgeTone.Custom)
    val index = volumes.indexOfFirst { folder.current == it || folder.current.startsWith("$it/") || folder.current.startsWith("$it\\") }
    val label = when {
        index == 0 -> "外部"
        index > 0 -> "存储卡"
        else -> "自定义"
    }
    return StorageBadge(label, StorageBadgeTone.Custom)
}

private fun volumeLabel(index: Int, total: Int): String = when {
    index == 0 -> "外部存储"
    total == 2 -> "外置存储卡"
    else -> "外置存储卡 $index"
}

private fun volumeSubtitle(index: Int, path: String): String {
    if (index == 0) return "共享存储 · Android/data"
    val parts = path.split('/', '\\').filter { it.isNotEmpty() }
    val storageIndex = parts.indexOf("storage")
    val volumeId = if (storageIndex >= 0 && storageIndex + 1 < parts.size) parts[storageIndex + 1] else null
    return if (volumeId != null && volumeId != "emulated") "存储卷 $volumeId" else "外置存储应用目录"
}

private fun matchVolumePath(path: String, volumes: List<String>): String? =
    volumes.firstOrNull { path == it || path.startsWith("$it/") || path.startsWith("$it\\") }

private fun matchVolumeLabel(path: String, volumes: List<String>?): String? {
    if (volumes == null) return null
    val index = volumes.indexOfFirst { path == it || path.startsWith("$it/") || path.startsWith("$it\\") }
    return if (index >= 0) volumeLabel(index, volumes.size) else null
}

private fun shortPath(path: String): String {
    val parts = path.split('/', '\\').filter { it.isNotEmpty() }
    return if (parts.size <= 2) path else "…/${parts.takeLast(2).joinToString("/")}"
}

private fun displayLocation(
    path: String,
    isDefault: Boolean,
    defaultPath: String,
    volumes: List<String>?
): String = when {
    isDefault || path == defaultPath -> if (volumes != null) "默认位置（应用内部存储）" else path
    volumes != null -> {
        val index = volumes.indexOfFirst { path == it || path.startsWith("$it/") || path.startsWith("$it\\") }
        if (index >= 0) "${volumeLabel(index, volumes.size)}（${volumeSubtitle(index, volumes[index])}）" else path
    }
    else -> path
}

private fun storageSubtitle(
    folder: StorageFolder,
    defaultPath: String,
    volumes: List<String>?
): String {
    val pending = folder.pending
    if (pending != null) {
        if (pending == defaultPath) return "重启后恢复应用内部存储"
        val label = matchVolumeLabel(pending, volumes) ?: shortPath(pending)
        return "重启后迁移至 $label"
    }
    if (folder.isDefault) return "应用内部存储"
    if (volumes != null) {
        val index = volumes.indexOfFirst { folder.current == it || folder.current.startsWith("$it/") || folder.current.startsWith("$it\\") }
        if (index >= 0) return volumeSubtitle(index, volumes[index])
    }
    return shortPath(folder.current)
}

private class PreviewStorageDirectories(
    override val volumes: List<String>?,
    private val cache: StorageFolder,
    private val download: StorageFolder,
    private val defaultRoot: String
) : StorageDirectories {
    override fun folder(kind: StorageKind): StorageFolder =
        if (kind == StorageKind.CACHE) cache else download

    override fun destination(kind: StorageKind, parent: String?): String {
        if (parent == null) return defaultRoot
        val suffix = if (kind == StorageKind.CACHE) "CopyMangaNeo-Cache" else "CopyMangaNeo-Downloads"
        return "$parent/$suffix"
    }

    override suspend fun schedule(kind: StorageKind, parent: String?) = Unit
    override suspend fun cancel(kind: StorageKind) = Unit
}

@Preview(name = "存储位置 · 列表分组", widthDp = 412, showBackground = true)
@Composable
private fun StorageDirectorySectionPreview() {
    val androidDirs = PreviewStorageDirectories(
        volumes = listOf(
            "/storage/emulated/0/Android/data/com.rchdliang.copymanga_neo/files",
            "/storage/1234-5678/Android/data/com.rchdliang.copymanga_neo/files"
        ),
        cache = StorageFolder(
            current = "/data/user/0/com.rchdliang.copymanga_neo/files/shared-data/content",
            isDefault = true
        ),
        download = StorageFolder(
            current = "/storage/emulated/0/Android/data/com.rchdliang.copymanga_neo/files/CopyMangaNeo-Downloads",
            isDefault = false
        ),
        defaultRoot = "/data/user/0/com.rchdliang.copymanga_neo/files/shared-data/content"
    )
    val mixedDirs = PreviewStorageDirectories(
        volumes = null,
        cache = StorageFolder(
            current = "D:/Comics/CopyMangaNeo-Cache",
            isDefault = false
        ),
        download = StorageFolder(
            current = "C:/Users/Richard/AppData/Local/CopyMangaNeo/cache",
            pending = "E:/MangaArchive/CopyMangaNeo-Downloads",
            isDefault = true
        ),
        defaultRoot = "C:/Users/Richard/AppData/Local/CopyMangaNeo/cache"
    )
    CopyManga_NeoTheme(dynamicColor = false) {
        Surface {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(ProfileListDefaults.Gap)
            ) {
                StorageDirectorySection(androidDirs)
                StorageDirectorySection(mixedDirs)
            }
        }
    }
}

@Preview(name = "存储位置 · Android 单选弹窗", widthDp = 412, heightDp = 640, showBackground = true)
@Composable
private fun StorageDirectoryAndroidDialogPreview() {
    val sdCard = "/storage/1234-5678/Android/data/com.rchdliang.copymanga_neo/files"
    val dirs = PreviewStorageDirectories(
        volumes = listOf(
            "/storage/emulated/0/Android/data/com.rchdliang.copymanga_neo/files",
            sdCard
        ),
        cache = StorageFolder(
            current = "/data/user/0/com.rchdliang.copymanga_neo/files/shared-data/content",
            isDefault = true
        ),
        download = StorageFolder(
            current = "/data/user/0/com.rchdliang.copymanga_neo/files/shared-data/content",
            isDefault = true
        ),
        defaultRoot = "/data/user/0/com.rchdliang.copymanga_neo/files/shared-data/content"
    )
    CopyManga_NeoTheme(dynamicColor = false) {
        Surface(Modifier.fillMaxSize()) {
            StorageDirectoryDialog(dirs, StorageKind.DOWNLOAD, initialSelectedParent = sdCard) {}
        }
    }
}

@Preview(name = "存储位置 · 桌面选择弹窗", widthDp = 412, heightDp = 640, showBackground = true)
@Composable
private fun StorageDirectoryDesktopDialogPreview() {
    val dirs = PreviewStorageDirectories(
        volumes = null,
        cache = StorageFolder(
            current = "C:/Users/Richard/AppData/Local/CopyMangaNeo/cache",
            isDefault = true
        ),
        download = StorageFolder(
            current = "D:/Comics/CopyMangaNeo-Downloads",
            isDefault = false
        ),
        defaultRoot = "C:/Users/Richard/AppData/Local/CopyMangaNeo/cache"
    )
    CopyManga_NeoTheme(dynamicColor = false) {
        Surface(Modifier.fillMaxSize()) {
            StorageDirectoryDialog(dirs, StorageKind.DOWNLOAD, initialSelectedParent = "E:/MangaArchive") {}
        }
    }
}

@Preview(name = "存储位置 · 待迁移状态弹窗", widthDp = 412, heightDp = 640, showBackground = true)
@Composable
private fun StorageDirectoryPendingDialogPreview() {
    val dirs = PreviewStorageDirectories(
        volumes = listOf(
            "/storage/emulated/0/Android/data/com.rchdliang.copymanga_neo/files",
            "/storage/1234-5678/Android/data/com.rchdliang.copymanga_neo/files"
        ),
        cache = StorageFolder(
            current = "/data/user/0/com.rchdliang.copymanga_neo/files/shared-data/content",
            isDefault = true
        ),
        download = StorageFolder(
            current = "/data/user/0/com.rchdliang.copymanga_neo/files/shared-data/content",
            pending = "/storage/1234-5678/Android/data/com.rchdliang.copymanga_neo/files/CopyMangaNeo-Downloads",
            isDefault = true
        ),
        defaultRoot = "/data/user/0/com.rchdliang.copymanga_neo/files/shared-data/content"
    )
    CopyManga_NeoTheme(dynamicColor = false) {
        Surface(Modifier.fillMaxSize()) {
            StorageDirectoryDialog(dirs, StorageKind.DOWNLOAD) {}
        }
    }
}
