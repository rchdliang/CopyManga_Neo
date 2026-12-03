package com.rchdliang.copymanga_neo.multiplatform.ui.search

import com.rchdliang.copymanga_neo.multiplatform.ui.components.LabelWithPill

import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyVerticalGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText

import com.rchdliang.copymanga_neo.multiplatform.ui.components.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.SearchOff
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.ComicFilterDefaults
import com.rchdliang.copymanga_neo.domain.model.ComicFilterOption
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme

/** 全部题材作为独立页面展示；标签检索只过滤本地列表，不请求漫画搜索。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AllTagsScreen(
    tags: List<ComicFilterOption>,
    selectedPath: String?,
    onSelect: (ComicFilterOption?) -> Unit,
    onBack: () -> Unit,
    isLoading: Boolean = false,
    error: String? = null,
    onRefresh: (() -> Unit)? = null
) {
    var query by rememberSaveable { mutableStateOf("") }
    BackHandler(onBack = onBack)
    val displayNames = tags.associateWith { metadataText(it.name) }
    val keyword = query.trim()
    val visible = tags.filter {
        it.name.contains(keyword, ignoreCase = true) ||
                displayNames.getValue(it).contains(keyword, ignoreCase = true) ||
                it.pathWord.contains(keyword, ignoreCase = true)
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    val count = "${visible.size} 个"
                    LabelWithPill(
                        "全部题材", count.takeIf { tags.isNotEmpty() || (!isLoading && error == null) },
                        Modifier.fillMaxWidth().padding(end = 8.dp), style = MaterialTheme.typography.titleLarge, trailing = true
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack, "返回",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                actions = {
                    onRefresh?.let { refresh ->
                        IconButton(onClick = refresh, enabled = !isLoading) {
                            Icon(
                                Icons.Default.Refresh, "刷新题材数量",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier
            .fillMaxSize()
            .padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 1040.dp)
                    .fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isLoading) LoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
                error?.let {
                    TextButton(
                        onClick = { onRefresh?.invoke() },
                        enabled = onRefresh != null && !isLoading,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Text(
                            "题材数量更新失败，保留已有目录，点击重试",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = MaterialTheme.shapes.large,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    placeholder = {
                        Text(
                            "查找题材",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                            Icon(
                                Icons.Default.Clear,
                                "清除",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
                if (visible.isEmpty() && !isLoading && error == null) {
                    EmptyContent(
                        Icons.Outlined.SearchOff,
                        if (keyword.isBlank()) "暂无题材" else "没有匹配的题材",
                        modifier = Modifier.weight(1f),
                        description = if (keyword.isBlank()) null else "试试其他关键词。"
                    )
                } else MouseDragLazyVerticalGrid(
                    columns = GridCells.Adaptive(152.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (keyword.isEmpty() && tags.isNotEmpty()) item(key = "all") {
                        TagChoice(ComicFilterOption("全部", ""), selectedPath == null) {
                            onSelect(
                                null
                            )
                        }
                    }
                    items(visible, key = { it.pathWord }) { tag ->
                        TagChoice(tag, tag.pathWord == selectedPath) { onSelect(tag) }
                    }

                }
            }
        }
    }
}

@Composable
private fun TagChoice(
    tag: ComicFilterOption,
    selected: Boolean,
    onClick: () -> Unit
) {
    val color = when {
        !tag.enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        selected -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    FilterChip(
        selected = selected, enabled = tag.enabled, onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        leadingIcon = {
            if (selected) Icon(Icons.Default.Check, null, tint = color)
        },
        label = {
            LabelWithPill(
                metadataText(tag.name), tag.count?.let { "$it 部" },
                Modifier.fillMaxWidth().padding(vertical = 8.dp), style = MaterialTheme.typography.titleSmall,
                color = color, compact = true, enabled = tag.enabled, trailing = true,
                badgeContainerColor = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.secondaryContainer
            )
        }
    )
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800, name = "全部题材 - 手机")
@Composable
private fun AllTagsPreview() {
    CopyManga_NeoTheme { AllTagsScreen(ComicFilterDefaults.themes, "qihuan", {}, {}) }
}

@Preview(showBackground = true, widthDp = 1000, heightDp = 800, name = "全部题材 - 平板")
@Composable
private fun AllTagsWidePreview() {
    CopyManga_NeoTheme { AllTagsScreen(ComicFilterDefaults.themes, "qihuan", {}, {}) }
}
