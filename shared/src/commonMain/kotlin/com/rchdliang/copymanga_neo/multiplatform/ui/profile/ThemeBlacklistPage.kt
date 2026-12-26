package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import com.rchdliang.copymanga_neo.multiplatform.ui.components.ConfirmationDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalComicPresentation
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyColumn
import com.rchdliang.copymanga_neo.multiplatform.ui.components.rememberPagerSelection
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText
import com.rchdliang.copymanga_neo.multiplatform.ui.components.mouseDragScroll
import com.rchdliang.copymanga_neo.multiplatform.ui.components.verticalScrollWithMouse
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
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
import com.rchdliang.copymanga_neo.domain.model.ComicLoadingMode
import com.rchdliang.copymanga_neo.domain.model.Theme
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ThemeBlacklistPage(
    uiState: ProfileUiState,
    onRemove: (Theme) -> Unit,
    onNavigateBack: () -> Unit,
    onRemoveBook: (String, Boolean) -> Unit = { _, _ -> },
    onHideChange: (Boolean) -> Unit = {},
    onEnabledChange: (Boolean) -> Unit = {},
    onComicClick: ((String) -> Unit)? = null,
    onNovelClick: ((String) -> Unit)? = null
) {
    var pendingRemoval by remember { mutableStateOf<Theme?>(null) }
    var pendingBook by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val pager = rememberPagerState { 3 }
    val selectPage = rememberPagerSelection(pager)
    val activeTab = pager.currentPage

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
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            if (!uiState.isBlacklistLoading && uiState.blacklistError == null) {
                Box(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    ProfileSwitchItem(
                        icon = Icons.Outlined.Block,
                        label = "完全隐藏命中的作品",
                        supportingText = if (uiState.hideBlocked) "从浏览和搜索列表移除，书架、历史和下载仍保留。"
                            else "仅模糊封面，保留作品卡片。",
                        index = 0,
                        count = 1,
                        checked = uiState.hideBlocked,
                        enabled = !uiState.isBlacklistSaving,
                        onChange = onHideChange
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            PrimaryTabRow(
                selectedTabIndex = activeTab,
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()
            ) {
                Tab(
                    selected = activeTab == 0,
                    onClick = { selectPage(0) },
                    text = { Text("标签 (${uiState.blockedThemes.size})") }
                )
                Tab(
                    selected = activeTab == 1,
                    onClick = { selectPage(1) },
                    text = { Text("漫画 (${uiState.blockedComics.size})") }
                )
                Tab(
                    selected = activeTab == 2,
                    onClick = { selectPage(2) },
                    text = { Text("轻小说 (${uiState.blockedNovels.size})") }
                )
            }
        }
        when {
            uiState.isBlacklistLoading -> Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                LoadingIndicator()
            }

            uiState.blacklistError != null -> Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "黑名单读取失败，请重启应用后重试。",
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(16.dp)
                )
            }

            else -> {
                val fling = PagerDefaults.flingBehavior(pager)
                HorizontalPager(
                    state = pager,
                    flingBehavior = fling,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .mouseDragScroll(pager, Orientation.Horizontal, flingBehavior = fling)
                ) { page ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        when (page) {
                            0 -> Column(
                                Modifier
                                    .widthIn(max = 720.dp)
                                    .fillMaxSize()
                                    .verticalScrollWithMouse(rememberScrollState())
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ProfileSwitchItem(
                                    icon = Icons.Outlined.Block,
                                    label = "启用标签黑名单",
                                    supportingText = when (LocalComicPresentation.current?.loading?.mode) {
                                        ComicLoadingMode.ON_DEMAND -> "按需加载仅过滤详情横卡，首页紧凑卡不受影响。"
                                        ComicLoadingMode.OFF -> "已关闭详情加载，标签过滤暂停。可在网络与连接中调整。"
                                        else -> "完整预载会过滤漫画和轻小说的所有卡片。"
                                    },
                                    index = 0,
                                    count = 1,
                                    checked = uiState.isBlacklistEnabled,
                                    enabled = !uiState.isBlacklistSaving,
                                    onChange = onEnabledChange
                                )
                                if (uiState.blockedThemes.isEmpty()) {
                                    EmptyContent(
                                        icon = Icons.Outlined.Block,
                                        title = "尚未屏蔽任何标签",
                                        description = "在漫画或轻小说详情页长按标签即可加入黑名单",
                                        modifier = Modifier.padding(top = 24.dp)
                                    )
                                } else {
                                    ProfileSectionTitle("已屏蔽标签")
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp)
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

                            else -> {
                                val isNovel = page == 2
                                val pageKind = if (isNovel) "轻小说" else "漫画"
                                val pageBooks = if (isNovel) uiState.blockedNovels else uiState.blockedComics
                                val openBook = if (isNovel) onNovelClick else onComicClick
                                val entries = remember(pageBooks) { pageBooks.entries.toList() }
                                if (entries.isEmpty()) {
                                    Box(
                                        Modifier
                                            .widthIn(max = 720.dp)
                                            .fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        EmptyContent(
                                            icon = if (isNovel) Icons.AutoMirrored.Outlined.MenuBook else Icons.Outlined.CollectionsBookmark,
                                            title = "尚未屏蔽任何$pageKind",
                                            description = "在${pageKind}详情页点击顶栏屏蔽按钮即可加入黑名单"
                                        )
                                    }
                                } else {
                                    MouseDragLazyColumn(
                                        modifier = Modifier
                                            .widthIn(max = 720.dp)
                                            .fillMaxSize(),
                                        contentPadding = PaddingValues(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(ProfileListDefaults.Gap)
                                    ) {
                                        itemsIndexed(entries, key = { _, entry -> entry.key }) { index, (path, rawTitle) ->
                                            val title = metadataText(rawTitle)
                                            ProfileListItem(
                                                icon = if (isNovel) Icons.AutoMirrored.Outlined.MenuBook else Icons.Outlined.CollectionsBookmark,
                                                label = title,
                                                supportingText = null,
                                                index = index,
                                                count = entries.size,
                                                enabled = !uiState.isBlacklistSaving,
                                                onClick = {
                                                    if (openBook != null) openBook(path)
                                                    else pendingBook = path to isNovel
                                                },
                                                trailingContent = {
                                                    IconButton(
                                                        onClick = { pendingBook = path to isNovel },
                                                        enabled = !uiState.isBlacklistSaving
                                                    ) {
                                                        Icon(Icons.Outlined.Close, "取消屏蔽$title")
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingBook?.let { (path, isNovel) ->
        val targetKind = if (isNovel) "轻小说" else "漫画"
        val targetBooks = if (isNovel) uiState.blockedNovels else uiState.blockedComics
        ConfirmationDialog(
            title = "取消屏蔽$targetKind",
            description = "是否将「${metadataText(targetBooks[path] ?: path)}」移出黑名单？",
            confirmLabel = "移除",
            onConfirm = { onRemoveBook(path, isNovel); pendingBook = null },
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
