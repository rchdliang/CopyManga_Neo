package com.rchdliang.copymanga_neo.multiplatform.ui.search

import com.rchdliang.copymanga_neo.multiplatform.ui.components.LabelWithPill

import com.rchdliang.copymanga_neo.multiplatform.ui.components.horizontalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBarDefaults
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ExpressivePullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.QueryType
import com.rchdliang.copymanga_neo.domain.model.ShareTarget
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ShareAction
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ShelfGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.isWideTopLevelPane

/** 漫画和轻小说共用的搜索页；嵌入小说导航时由外层处理系统边距。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchPage(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
    shareTarget: ShareTarget?,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    placeholder: String = "搜索漫画",
    applySystemInsets: Boolean = true,
    pullToRefreshState: PullToRefreshState = rememberPullToRefreshState(),
    content: @Composable () -> Unit
) {
    val noInsets = WindowInsets(0, 0, 0, 0)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = if (applySystemInsets)
            ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal) else noInsets,
        topBar = {
            val insets = if (applySystemInsets) TopAppBarDefaults.windowInsets else noInsets
            // 先消费系统边距，确保顶栏与正文按同一可用宽度判定宽屏边距基准线。
            BoxWithConstraints(Modifier.fillMaxWidth().windowInsetsPadding(insets)) {
                val wide = isWideTopLevelPane(maxWidth)
                val horizontalPadding = ShelfGrid.horizontalPadding(wide)
                val edgeIconInset = (horizontalPadding - 12.dp).coerceAtLeast(0.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = edgeIconInset,
                            end = if (shareTarget != null) edgeIconInset else horizontalPadding,
                            top = 4.dp,
                            bottom = 4.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    SearchInput(
                        query = query,
                        onChange = onQueryChange,
                        onSearch = onSearch,
                        onClear = onClear,
                        placeholder = placeholder,
                        modifier = Modifier.weight(1f)
                    )
                    shareTarget?.let { ShareAction(it) }
                }
            }
        }
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
        ) {
            ExpressivePullToRefreshBox(
                isRefreshing = isRefreshing, onRefresh = onRefresh,
                state = pullToRefreshState, modifier = Modifier.fillMaxSize()
            ) { content() }
        }
    }
}

/** 各内容类型只声明其支持的查询字段，共用按钮形态与单选语义。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SearchCategorySelector(
    selected: QueryType?,
    onSelected: (QueryType?) -> Unit,
    queryTypes: List<QueryType> = listOf(QueryType.NAME, QueryType.AUTHOR, QueryType.LOCAL)
) {
    val choices = listOf("全部" to null) + queryTypes.map { type ->
        when (type) {
            QueryType.NAME -> "名称"
            QueryType.AUTHOR -> "作者"
            QueryType.LOCAL -> "汉化组"
        } to type
    }
    Row(
        Modifier
            .horizontalScrollWithMouse(rememberScrollState())
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        choices.forEachIndexed { index, (label, type) ->
            ToggleButton(
                checked = selected == type,
                onCheckedChange = { if (it) onSelected(type) },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    choices.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                modifier = Modifier.semantics { role = Role.RadioButton }
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = LocalContentColor.current
                )
            }
        }
    }
}

/** 结果数量来自服务端总数；发现模式才提供排序。 */
@Composable
internal fun SearchResultsHeader(
    searchMode: Boolean,
    total: Int?,
    compactLayout: Boolean,
    onLayoutToggle: () -> Unit,
    ordering: String? = null,
    onOrdering: (String) -> Unit = {},
    allowAscending: Boolean = true,
    title: String? = null
) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        LabelWithPill(
            metadataText(title ?: if (searchMode) "搜索结果" else "发现"), total?.let { "$it 部" },
            modifier = Modifier.align(Alignment.CenterVertically).padding(end = 8.dp),
            style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface
        )
        FlowRow(Modifier.align(Alignment.CenterVertically), horizontalArrangement = Arrangement.End) {
            if (!searchMode && ordering != null) DiscoveryOrdering(ordering, onOrdering, allowAscending)
            SearchToolButton(
                if (compactLayout) "切换为列表布局" else "切换为紧凑布局",
                if (compactLayout) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                onLayoutToggle
            )
        }
    }
}
