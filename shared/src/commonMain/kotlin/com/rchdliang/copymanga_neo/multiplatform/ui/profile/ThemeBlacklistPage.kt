package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalAppHaptics

import com.rchdliang.copymanga_neo.multiplatform.ui.components.ConfirmationDialog

import com.rchdliang.copymanga_neo.multiplatform.ui.components.verticalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Switch
import androidx.compose.runtime.saveable.rememberSaveable
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalComicPresentation
import com.rchdliang.copymanga_neo.domain.model.ComicLoadingMode
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.Theme
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ThemeBlacklistPage(
    uiState: ProfileUiState,
    onRemove: (Theme) -> Unit,
    onNavigateBack: () -> Unit,
    onRemoveBook: (String, Boolean) -> Unit = { _, _ -> },
    onEnabledChange: (Boolean) -> Unit = {}
) {
    var pendingRemoval by remember { mutableStateOf<Theme?>(null) }
    var tab by rememberSaveable { mutableStateOf(0) }
    val feedback = LocalAppHaptics.current
    fun selectTab(target: Int) {
        if (tab != target) feedback.tab()
        tab = target
    }
    val novel = tab == 2
    val kind = if (novel) "轻小说" else "漫画"
    val books = if (novel) uiState.blockedNovels else uiState.blockedComics
    var pendingBook by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text("内容黑名单", style = MaterialTheme.typography.titleLarge)
            },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            },
            // 父级主页面已处理状态栏边距。
            windowInsets = WindowInsets(0, 0, 0, 0)
        )
        PrimaryTabRow(selectedTabIndex = tab) {
            Tab(tab == 0, { selectTab(0) }, text = { Text("标签 (${uiState.blockedThemes.size})") })
            Tab(tab == 1, { selectTab(1) }, text = { Text("漫画 (${uiState.blockedComics.size})") })
            Tab(tab == 2, { selectTab(2) }, text = { Text("轻小说 (${uiState.blockedNovels.size})") })
        }
        if (tab == 0 && !uiState.isBlacklistLoading && uiState.blacklistError == null) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("启用标签黑名单")
                    Text(when (LocalComicPresentation.current?.loading?.mode) {
                        ComicLoadingMode.ON_DEMAND -> "按需加载仅过滤详情横卡，首页紧凑卡不受影响。"
                        ComicLoadingMode.OFF -> "已关闭详情加载，标签过滤暂停。可在网络与连接中调整。"
                        else -> "完整预载会过滤漫画和轻小说的所有卡片。"
                    }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(uiState.isBlacklistEnabled, onEnabledChange, enabled = !uiState.isBlacklistSaving)
            }
        }
        when {
            uiState.isBlacklistLoading -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                LoadingIndicator()
            }

            uiState.blacklistError != null -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "黑名单读取失败，请重启应用后重试。",
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(16.dp)
                )
            }

            tab != 0 && books.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("在${kind}详情页点击屏蔽按钮即可加入黑名单")
            }
            tab != 0 -> LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(books.keys.toList(), key = { it }) { path ->
                    val title = metadataText(books.getValue(path))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        IconButton({ pendingBook = path }, enabled = !uiState.isBlacklistSaving) {
                            Icon(Icons.Outlined.Close, "取消屏蔽$title")
                        }
                    }
                }
            }
            uiState.blockedThemes.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.Block,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "尚未屏蔽任何标签",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "在漫画或轻小说详情页长按标签即可加入黑名单",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            else -> FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScrollWithMouse(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                uiState.blockedThemes.forEach { theme ->
                    key(theme.pathWord?.takeIf { it.isNotBlank() }?.let { "path:$it" }
                        ?: "name:${theme.name}") {
                        // 不使用 weight 或等宽网格；标签按内容宽度排列，放不下时换行。
                        InputChip(
                            selected = false,
                            enabled = !uiState.isBlacklistSaving,
                            onClick = { pendingRemoval = theme },
                            label = {
                                Text(
                                    metadataText(theme.name),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingIcon = {
                                Icon(Icons.Outlined.Close, contentDescription = "移除${metadataText(theme.name)}")
                            }
                        )
                    }
                }
            }
        }
    }

    pendingBook?.let { path ->
        ConfirmationDialog(
            title = "取消屏蔽$kind",
            description = "是否将「${metadataText(books[path] ?: path)}」移出黑名单？",
            confirmLabel = "移除",
            onConfirm = { onRemoveBook(path, novel); pendingBook = null },
            onDismiss = { pendingBook = null },
            confirmEnabled = !uiState.isBlacklistSaving
        )
    }
    pendingRemoval?.let { theme ->
        ConfirmationDialog(
            title = "取消屏蔽标签",
            description = "是否将「${metadataText(theme.name)}」移出黑名单？",
            confirmLabel = "移除",
            onConfirm = {
                onRemove(theme)
                pendingRemoval = null
            },
            onDismiss = { pendingRemoval = null },
            confirmEnabled = !uiState.isBlacklistSaving
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 740, name = "标签黑名单 - 手机")
@Preview(showBackground = true, widthDp = 840, heightDp = 700, name = "标签黑名单 - 平板")
@Composable
private fun ThemeBlacklistPreview() {
    CopyManga_NeoTheme {
        ThemeBlacklistPage(
            uiState = ProfileUiState(
                isBlacklistLoading = false,
                blockedThemes = listOf(
                    Theme("校园", "xiaoyuan"),
                    Theme("恐怖", "kongbu"),
                    Theme("科幻", "kehuan")
                )
            ),
            onRemove = {},
            onNavigateBack = {}
        )
    }
}
