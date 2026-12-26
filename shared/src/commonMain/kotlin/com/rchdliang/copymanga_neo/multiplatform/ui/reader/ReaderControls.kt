package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalAppHaptics
import com.rchdliang.copymanga_neo.multiplatform.ui.components.buttonAction
import com.rchdliang.copymanga_neo.multiplatform.ui.components.loadingAction

import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyColumn
import com.rchdliang.copymanga_neo.multiplatform.ui.components.horizontalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText

import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalCommentsEnabled
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Description
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CommentsDisabled
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material3.Badge
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListGap
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListHeading
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListRow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.ReaderBookmark
import com.rchdliang.copymanga_neo.domain.model.ReaderToolsSettings
import com.rchdliang.copymanga_neo.domain.model.ShareTarget
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ShareAction
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

@Composable
fun ReaderTopBar(
    chapterName: String, bookmarked: Boolean, onBack: () -> Unit,
    onBookmark: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier,
    shareTarget: ShareTarget? = null,
    onAdjustPairing: (() -> Unit)? = null,
    pairingEnabled: Boolean = false,
    pairingUndo: Boolean = false
) {
    Surface(modifier, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    "返回",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                metadataText(chapterName),
                Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            shareTarget?.let { ShareAction(it) }
            if (onAdjustPairing != null) TextButton(
                onClick = onAdjustPairing,
                enabled = pairingEnabled,
                modifier = Modifier.heightIn(min = 48.dp).testTag("reader-quick-pairing")
            ) {
                val color = if (pairingEnabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                Icon(Icons.Outlined.ViewWeek, contentDescription = null, tint = color, modifier = Modifier.padding(end = 6.dp))
                Text(if (pairingUndo) "撤销配页" else "调整配页", color = color)
            }
            IconButton(onClick = buttonAction(onBookmark)) {
                Icon(
                    if (bookmarked) Icons.Filled.BookmarkAdded else Icons.Outlined.BookmarkAdd,
                    if (bookmarked) "移除本页书签" else "添加本页书签",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = buttonAction(onSettings)) {
                Icon(
                    Icons.Default.Settings,
                    "阅读设置",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/** 每一页对应一个吸附点；拖动只预览，松手后一次跳转。 */
@Composable
fun ReaderBottomBar(
    totalPages: Int, sliderValue: Float,
    onSliderValueChange: (Float) -> Unit, onSliderValueChangeFinished: () -> Unit,
    onPrevious: () -> Unit, onNext: () -> Unit, onCatalog: () -> Unit,
    onBookmarks: () -> Unit, onComments: () -> Unit, commentsEnabled: Boolean,
    commentCount: Int?,
    autoRunning: Boolean, onAuto: () -> Unit, modifier: Modifier = Modifier, visiblePageLabel: String? = null,
    previewRangeLabel: String? = null,
    showCommentsAction: Boolean = true
) {
    val pageLabel = visiblePageLabel ?: (sliderValue.roundToInt() + 1).coerceAtMost(totalPages).toString()
    val viewport = LocalWindowInfo.current.containerSize
    val navigationInsets = WindowInsets.navigationBars
    Surface(
        modifier,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        tonalElevation = 3.dp
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(if (viewport.width > viewport.height) navigationInsets.only(WindowInsetsSides.Horizontal) else navigationInsets)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    pageLabel,
                    modifier = Modifier.widthIn(min = 28.dp),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    style = MaterialTheme.typography.labelLarge.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr)
                )
                ReaderPageSlider(sliderValue, totalPages, previewRangeLabel ?: pageLabel, Modifier.weight(1f),
                    onChange = onSliderValueChange, onFinished = onSliderValueChangeFinished)
                Text(
                    totalPages.toString(),
                    modifier = Modifier.widthIn(min = 28.dp),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                ReaderControlButton(Icons.Default.SkipPrevious, "上一章", onPrevious)
                ReaderControlButton(Icons.AutoMirrored.Filled.List, "目录", buttonAction(onCatalog))
                ReaderControlButton(
                    if (autoRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (autoRunning) "暂停" else "自动", buttonAction(onAuto)
                )
                ReaderControlButton(Icons.Default.Bookmarks, "书签", buttonAction(onBookmarks))
                // 角标作为按钮的兄弟组件，避免被 IconButton 的圆形边界裁切。
                if (showCommentsAction) Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    IconButton(
                        onClick = onComments, enabled = commentsEnabled,
                        modifier = Modifier.align(Alignment.CenterStart)
                    ) {
                        Icon(
                            if (commentsEnabled) Icons.AutoMirrored.Filled.Comment else Icons.Filled.CommentsDisabled,
                            if (!commentsEnabled) "章节评论已关闭" else commentCount?.let { "章节评论，共 $it 条" }
                                ?: "章节评论",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (commentsEnabled) 1f else 0.38f)
                        )
                    }
                    if (commentsEnabled && commentCount != null) Badge(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 2.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ) {
                        Text(
                            commentCount.coerceAtLeast(0).toString(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                ReaderControlButton(Icons.Default.SkipNext, "下一章", onNext)
            }
        }
    }
}

@Composable
private fun ReaderControlButton(
    icon: ImageVector,
    label: String,
    action: () -> Unit
) {
    IconButton(onClick = action) {
        Icon(
            icon,
            label,
            tint = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun ReaderToolsOptions(
    settings: ReaderToolsSettings,
    onChange: ((ReaderToolsSettings) -> ReaderToolsSettings) -> Unit
) {
    val showCommentsOption = LocalCommentsEnabled.current
    Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
        ReaderSettingSwitch(Icons.Outlined.Animation, "翻页动画", settings.pageAnimation, last = false) { value ->
            onChange { it.copy(pageAnimation = value) }
        }
        ReaderSettingSwitch(Icons.AutoMirrored.Outlined.MenuBook, "跨章阅读", settings.continuousChapters, first = false, last = false) { value ->
            onChange { it.copy(continuousChapters = value) }
        }
        ReaderSettingSwitch(Icons.AutoMirrored.Outlined.VolumeUp, "音量键翻页", settings.volumeKeys, first = false, last = false) { value ->
            onChange { it.copy(volumeKeys = value) }
        }
        if (showCommentsOption) ReaderSettingSwitch(Icons.AutoMirrored.Filled.Comment, "章末评论区", settings.inlineComments, first = false, last = false) { value ->
            onChange { it.copy(inlineComments = value) }
        }
        val intervals = setOf(3, 5, 8, 12, 20, settings.autoIntervalSeconds).sorted()
        ReaderGroupedChoice(Icons.Outlined.Timer, "自动阅读间隔", settings.autoIntervalSeconds, intervals,
            { "$it 秒" }, first = false) { value -> onChange { it.copy(autoIntervalSeconds = value) } }
    }
}

@Composable
fun ReaderLoadingOptions(settings: ReaderToolsSettings, onChange: ((ReaderToolsSettings) -> ReaderToolsSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
        ReaderGroupedChoice(Icons.Outlined.CloudDownload, "预加载", settings.preloadPages, listOf(0, 1, 2, 3),
            { if (it == 0) "关闭" else "$it 页" }, last = false) { value -> onChange { it.copy(preloadPages = value) } }
        ReaderGroupedChoice(Icons.Outlined.Replay, "失败重试", settings.imageRetries, listOf(0, 1, 2, 3),
            { if (it == 0) "不重试" else "$it 次" }, first = false, last = false) { value -> onChange { it.copy(imageRetries = value) } }
        ReaderGroupedChoice(Icons.Outlined.HourglassEmpty, "图片超时", settings.imageTimeoutSeconds,
            setOf(10, 15, 30, 60, settings.imageTimeoutSeconds).sorted(), { "$it 秒" }, first = false) { value ->
            onChange { it.copy(imageTimeoutSeconds = value) }
        }
    }
}

@Composable
internal fun ReaderSettingSwitch(icon: ImageVector, label: String, checked: Boolean,
    first: Boolean = true, last: Boolean = true, useReadingSettingsRow: Boolean = true, change: (Boolean) -> Unit) {
    val modifier = Modifier.testTag("reader-setting-$label").semantics {
        role = Role.Switch
        toggleableState = ToggleableState(checked)
    }
    val feedback = LocalAppHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val toggle = {
        feedback.toggle(!checked)
        change(!checked)
    }
    val control: @Composable () -> Unit = {
        AppSwitch(checked = checked, onCheckedChange = null, interactionSource = interactionSource)
    }
    if (useReadingSettingsRow) {
        ReaderSettingsRow(icon, label, modifier, first, last, onClick = toggle, interactionSource = interactionSource, trailing = control)
    } else {
        GroupedListRow(icon, label, first = first, last = last, modifier = modifier, onClick = toggle, interactionSource = interactionSource, trailing = control)
    }
}

@Composable
private fun ReaderChoiceRow(
    choices: List<Int>,
    selected: Int,
    unit: String,
    change: (Int) -> Unit
) {
    Row(
        Modifier.horizontalScrollWithMouse(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        choices.forEach { value ->
            FilterChip(
                selected = value == selected, onClick = { change(value) },
                label = {
                    Text(
                        "$value$unit",
                        color = if (value == selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                })
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReaderCatalogDialog(
    state: ReaderCatalogUiState, current: String, onSelect: (String) -> Unit,
    onRetry: () -> Unit, onDismiss: () -> Unit
) {
    if (LocalRouteActive.current) GroupedListDialog(
        onDismissRequest = onDismiss,
        title = "章节目录",
        titleWeight = FontWeight.Normal,
        text = {
            val listState = rememberLazyListState()
            var userScrolled by rememberSaveable { mutableStateOf(false) }
            // 下载目录可能先于完整目录到达。用户自行浏览后，后续数据只更新列表。
            LaunchedEffect(state.chapters, current) {
                if (userScrolled || state.chapters.isEmpty()) return@LaunchedEffect
                snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it == state.chapters.size }
                if (!listState.isScrollInProgress) {
                    val index = state.chapters.indexOfFirst { it.uuid == current }
                    if (index >= 0) listState.scrollToItem(index, -listState.layoutInfo.viewportSize.height / 3)
                    val firstIndex = listState.firstVisibleItemIndex
                    val firstOffset = listState.firstVisibleItemScrollOffset
                    snapshotFlow {
                        listState.isScrollInProgress || listState.firstVisibleItemIndex != firstIndex ||
                            listState.firstVisibleItemScrollOffset != firstOffset
                    }.first { it }
                }
                userScrolled = true
            }
            Column {
                if (state.loading) LoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
                state.error?.let { message ->
                    TextButton(onClick = loadingAction(onRetry)) {
                        Text(
                            message,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                MouseDragLazyColumn(Modifier.heightIn(max = 440.dp), state = listState,
                    verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
                    itemsIndexed(state.chapters, key = { _, chapter -> chapter.uuid }) { index, chapter ->
                        val isCurrent = chapter.uuid == current
                        GroupedListRow(
                            Icons.Outlined.Description, metadataText(chapter.name),
                            labelWeight = FontWeight.Normal,
                            labelColor = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            first = index == 0, last = index == state.chapters.lastIndex,
                            onClick = { onSelect(chapter.uuid) },
                            modifier = Modifier.semantics { selected = isCurrent }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    "关闭",
                    color = MaterialTheme.colorScheme.primary
                )
            }
        })
}

@Composable
fun ReaderBookmarksDialog(
    bookmarks: List<ReaderBookmark>,
    onSelect: (ReaderBookmark) -> Unit,
    onDismiss: () -> Unit,
    isCurrentPage: (ReaderBookmark) -> Boolean = { false }
) {
    if (LocalRouteActive.current) GroupedListDialog(
        onDismissRequest = onDismiss,
        title = "本漫画的书签",
        titleWeight = FontWeight.Normal,
        text = {
            if (bookmarks.isEmpty()) EmptyContent(
                icon = Icons.Outlined.BookmarkBorder,
                title = "还没有书签",
                description = "点击顶栏书签图标收藏当前页。"
            )
            else MouseDragLazyColumn(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
                itemsIndexed(bookmarks) { index, mark ->
                    val first = !mark.sameChapterAs(bookmarks.getOrNull(index - 1))
                    val last = !mark.sameChapterAs(bookmarks.getOrNull(index + 1))
                    val chapterTitle = metadataText(mark.chapterName).ifBlank { "未命名章节" }
                    val pageLabel = "第 ${mark.page + 1} 页"
                    val current = isCurrentPage(mark)
                    Column {
                        if (first) {
                            if (index > 0) Spacer(Modifier.height(8.dp))
                            GroupedListHeading(chapterTitle, FontWeight.Normal)
                        }
                        GroupedListRow(Icons.Outlined.BookmarkBorder, pageLabel, first = first, last = last,
                            labelWeight = FontWeight.Normal,
                            labelColor = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.semantics {
                                selected = current
                                onClick(label = "跳转至$chapterTitle · $pageLabel", action = null)
                            },
                            onClick = { onSelect(mark) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    "关闭",
                    color = MaterialTheme.colorScheme.primary
                )
            }
        })
}

private fun ReaderBookmark.sameChapterAs(other: ReaderBookmark?): Boolean =
    other != null && comicPathWord == other.comicPathWord && chapterUuid == other.chapterUuid && group == other.group

internal fun readerPageRangeLabel(rawPages: List<Int>): String? = if (rawPages.isEmpty()) null else
    "${rawPages.minOrNull()}" + (if (rawPages.size > 1) "–${rawPages.maxOrNull()}" else "")
