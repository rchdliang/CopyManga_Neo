package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ConfirmationDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.DialogActionButton
import com.rchdliang.copymanga_neo.multiplatform.ui.components.DialogActionRole
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import com.rchdliang.copymanga_neo.multiplatform.ui.components.verticalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.components.groupedListShape
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ReadingAdjustmentRow
import kotlin.math.roundToInt

import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AnchoredSelectionMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.SelectionMenuValue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.ToggleOn
import com.rchdliang.copymanga_neo.domain.model.HapticSettings
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.model.AppThemeMode
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalToastHost
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalUiPlatform
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.PageScale
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.ReadingDirection
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.ScreenOrientationSetting

@Composable
internal fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onNavigateToAbout: () -> Unit = {},
    onNavigateToData: () -> Unit = {},
    onOpenTheme: () -> Unit = {},
    viewModel: SettingsViewModel,
    destination: SettingsDestination = SettingsDestination.OVERVIEW,
    embedded: Boolean = false,
    overviewLayout: (@Composable (
        readingAndDownloads: @Composable () -> Unit, appPreferences: @Composable () -> Unit
    ) -> Unit)? = null,
    onOpenDestination: (SettingsDestination) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val toast = LocalToastHost.current
    val platform = requireProfilePlatform()
    val scope = rememberCoroutineScope()
    ActiveRouteLaunchedEffect(state.message) {
        state.message?.let { toast.showToast(it); viewModel.clearMessage() }
    }
    SettingsPage(
        overviewLayout = overviewLayout,
        embedded = embedded,
        destination = destination,
        onOpenDestination = onOpenDestination,
        onOpenTheme = onOpenTheme,
        state = state,
        onSimplifyChineseChange = viewModel::setSimplifyChinese,
        onSimplifyNovelTextChange = viewModel::setSimplifyNovelText,
        onDictionaryUpdate = viewModel::updateChineseDictionary,
        onWifiOnlyChange = viewModel::setWifiOnlyDownloads,
        onHapticsChange = viewModel::setHaptics,
        onNovelIllustrationBlurChange = viewModel::setBlurNovelIllustrationPreviews,
        onCommentsEnabledChange = viewModel::setCommentsEnabled,
        onImageConcurrencyChange = viewModel::setComicImageConcurrency,
        onDownloadLimitChange = viewModel::setComicDownloadLimitKiB,
        onNavigateBack = onNavigateBack,
        onNavigateToAbout = onNavigateToAbout,
        onNavigateToData = onNavigateToData,
        onDirectionChange = viewModel::setReadingDirection,
        onScaleChange = viewModel::setPageScale,
        onOrientationChange = viewModel::setScreenOrientation,
        onFirstPageSingleChange = viewModel::setFirstPageSingle,
        onReaderReset = viewModel::resetReaderDefaults,
        notificationSettingsUnavailableReason = platform.notificationSettingsUnavailableReason,
        onNotificationSettings = {
            scope.launch {
                platform.openNotificationSettings().onFailure {
                    toast.showToast(it.message ?: "无法打开系统通知设置")
                }
            }
        }
    )
}

internal enum class SettingsDestination { OVERVIEW, READING, DOWNLOADS, HAPTICS }

/** 首页只呈现分类；阅读和下载进入各自页面，通知直接交给系统设置。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsPage(
    state: SettingsUiState = SettingsUiState(isLoading = false),
    onOpenTheme: () -> Unit = {},
    onSimplifyChineseChange: (Boolean) -> Unit = {},
    onSimplifyNovelTextChange: (Boolean) -> Unit = {},
    onDictionaryUpdate: () -> Unit = {},
    onWifiOnlyChange: (Boolean) -> Unit = {},
    onHapticsChange: (HapticSettings) -> Unit = {},
    onNovelIllustrationBlurChange: (Boolean) -> Unit = {},
    onCommentsEnabledChange: (Boolean) -> Unit = {},
    onImageConcurrencyChange: (Int) -> Unit = {},
    onDownloadLimitChange: (Int) -> Unit = {},
    onNavigateBack: () -> Unit,
    onNavigateToAbout: () -> Unit = {},
    onNavigateToData: () -> Unit = {},
    onDirectionChange: (String) -> Unit = {},
    onScaleChange: (String) -> Unit = {},
    onOrientationChange: (String) -> Unit = {},
    onFirstPageSingleChange: (Boolean) -> Unit = {},
    onReaderReset: () -> Unit = {},
    onNotificationSettings: () -> Unit = {},
    notificationSettingsUnavailableReason: String? = null,
    destination: SettingsDestination = SettingsDestination.OVERVIEW,
    embedded: Boolean = false,
    overviewLayout: (@Composable (
        readingAndDownloads: @Composable () -> Unit, appPreferences: @Composable () -> Unit
    ) -> Unit)? = null,
    onOpenDestination: (SettingsDestination) -> Unit = {}
) {
    var resetReader by rememberSaveable { mutableStateOf(false) }
    val enabled = !state.isLoading && !state.isSaving
    val reader = state.readerDefaults
    val content: @Composable ColumnScope.() -> Unit = {
        when (destination) {
            SettingsDestination.OVERVIEW -> {
                val direction = ReadingDirection.entries.firstOrNull { it.name == reader.readingDirection }?.label ?: "默认"
                val scale = PageScale.entries.firstOrNull { it.name == reader.pageScale }?.label ?: "默认"
                val readingAndDownloads: @Composable () -> Unit = {
                    ProfileNavigationGroup("阅读与下载") {
                        ProfileListItem(
                            Icons.AutoMirrored.Outlined.MenuBook, "阅读设置",
                            "$direction · $scale", index = 0, count = 2,
                            onClick = { onOpenDestination(SettingsDestination.READING) })
                        ProfileListItem(
                            Icons.Outlined.Download, "下载设置",
                            if (state.settings.wifiOnlyDownloads) "仅 Wi-Fi 下载 · 并发数与限速" else "下载网络、并发数与限速",
                            index = 1, count = 2,
                            onClick = { onOpenDestination(SettingsDestination.DOWNLOADS) })
                    }
                }
                val appPreferences: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(ProfileListDefaults.NavigationGroupGap)) {
                        val showHaptics = LocalUiPlatform.current?.supportsHaptics == true
                        ProfileNavigationGroup(if (showHaptics) "外观与交互" else "外观") {
                            val appearanceCount = if (showHaptics) 4 else 3
                            ProfileListItem(
                                Icons.Outlined.Palette, "主题", state.settings.themeMode.label,
                                index = 0, count = appearanceCount, enabled = enabled, onClick = onOpenTheme
                            )
                            ProfileListItem(
                                Icons.Outlined.SwapHoriz, "繁体简化",
                                "由OpenCC提供简化能力",
                                index = 1, count = appearanceCount, enabled = enabled,
                                onClick = { onSimplifyChineseChange(!state.settings.simplifyChinese || !state.dictionaryReady) },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = onDictionaryUpdate,
                                            enabled = enabled && !state.dictionaryWorking && !state.isDictionaryDownloading
                                        ) {
                                            if (state.dictionaryWorking || state.isDictionaryDownloading) {
                                                LoadingIndicator(Modifier.size(20.dp))
                                            } else Icon(
                                                Icons.Outlined.Refresh,
                                                contentDescription = state.dictionaryVersion?.let { "更新词典，当前版本 $it" }
                                                    ?: "下载或更新词典",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = state.settings.simplifyChinese,
                                            onCheckedChange = onSimplifyChineseChange,
                                            enabled = enabled
                                        )
                                    }
                                }
                            )
                            val novelTextEnabled = enabled && state.settings.simplifyChinese
                            val novelTextChecked = state.settings.simplifyChinese && state.settings.simplifyNovelText
                            ProfileListItem(
                                Icons.AutoMirrored.Outlined.MenuBook, "小说正文简化", "阅读和搜索轻小说时使用简体正文",
                                index = 2, count = appearanceCount, enabled = novelTextEnabled,
                                onClick = { onSimplifyNovelTextChange(!novelTextChecked) },
                                modifier = Modifier.semantics {
                                    role = Role.Switch
                                    toggleableState = ToggleableState(novelTextChecked)
                                },
                                trailingContent = { Switch(novelTextChecked, onCheckedChange = null, enabled = novelTextEnabled) }
                            )
                            if (showHaptics) {
                                ProfileListItem(
                                    Icons.Outlined.Vibration, "触感反馈",
                                    hapticSettingsSummary(state.settings.haptics),
                                    index = 3, count = appearanceCount, enabled = enabled,
                                    onClick = { onOpenDestination(SettingsDestination.HAPTICS) }
                                )
                            }
                        }
                        ProfileNavigationGroup("应用管理") {
                            ProfileListItem(
                                Icons.Outlined.Storage, "存储与数据", "空间占用、缓存清理、WebDAV 同步与备份",
                                index = 0, count = 3, onClick = onNavigateToData
                            )
                            ProfileListItem(
                                Icons.Outlined.Notifications,
                                "系统通知设置",
                                notificationSettingsUnavailableReason ?: "前往系统通知设置",
                                index = 1,
                                count = 3,
                                onClick = onNotificationSettings,
                                enabled = notificationSettingsUnavailableReason == null
                            )
                            ProfileListItem(
                                Icons.Outlined.Info, "关于 CopyManga Neo", "版本与应用信息",
                                index = 2, count = 3, onClick = onNavigateToAbout
                            )
                        }
                        state.error?.let {
                            Text(
                                it,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }
                if (overviewLayout != null) {
                    overviewLayout(readingAndDownloads, appPreferences)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(ProfileListDefaults.NavigationGroupGap)) {
                        readingAndDownloads()
                        appPreferences()
                    }
                }
            }

            SettingsDestination.HAPTICS -> {
                val h = state.settings.haptics
                val active = enabled && h.enabled
                ProfileSwitchItem(Icons.Outlined.Vibration, "启用触感反馈", "实际效果取决于设备和系统设置",
                    0, 1, h.enabled, enabled) { onHapticsChange(h.copy(enabled = it)) }
                ProfileSectionTitle("阅读与滚动")
                ProfileSwitchItem(Icons.Outlined.ArrowDownward, "滚动触底", "滚动到页面或列表末尾",
                    0, 4, h.boundary, active) { onHapticsChange(h.copy(boundary = it)) }
                ProfileSwitchItem(Icons.Outlined.PhotoLibrary, "漫画翻页", "手动翻页或切换章节",
                    1, 4, h.comicPage, active) { onHapticsChange(h.copy(comicPage = it)) }
                ProfileSwitchItem(Icons.AutoMirrored.Outlined.MenuBook, "小说翻页", "正文或插图翻页",
                    2, 4, h.novelPage, active) { onHapticsChange(h.copy(novelPage = it)) }
                ProfileSwitchItem(Icons.Outlined.Tune, "阅读进度条", "拖动时按页或百分比反馈",
                    3, 4, h.slider, active) { onHapticsChange(h.copy(slider = it)) }
                ProfileSectionTitle("导航与操作")
                ProfileSwitchItem(Icons.Outlined.Tab, "切换标签页", "切换主导航和内容标签页",
                    0, 5, h.tabs, active) { onHapticsChange(h.copy(tabs = it)) }
                ProfileSwitchItem(Icons.Outlined.Layers, "页面跳转", "打开页面或返回上一级",
                    1, 5, h.routes, active) { onHapticsChange(h.copy(routes = it)) }
                ProfileSwitchItem(Icons.Outlined.Refresh, "刷新与加载", "下拉刷新或手动加载更多",
                    2, 5, h.loading, active) { onHapticsChange(h.copy(loading = it)) }
                ProfileSwitchItem(Icons.Outlined.TouchApp, "长按", "长按标签、封面、章节或漫画图片",
                    3, 5, h.longPress, active) { onHapticsChange(h.copy(longPress = it)) }
                ProfileSwitchItem(Icons.Outlined.ToggleOn, "按钮与开关", "确认对话框或切换设置项",
                    4, 5, h.buttons, active) { onHapticsChange(h.copy(buttons = it)) }
            }
            SettingsDestination.READING -> {
//                Text(
//                    "全局阅读默认值，漫画单独保存的设置优先",
//                    Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
//                    color = MaterialTheme.colorScheme.onSurfaceVariant,
//                    style = MaterialTheme.typography.bodyMedium
//                )
                val showOrientation = LocalUiPlatform.current?.supportsScreenOrientation != false
                val defaultCount = if (showOrientation) 4 else 3
                ProfileSectionTitle("全局漫画默认值")
                ReadingDefaultMenu(
                    Icons.Outlined.SwapHoriz, "阅读方向", 0, defaultCount, reader.readingDirection,
                    ReadingDirection.entries, ReadingDirection::label, enabled, onDirectionChange
                )
                ReadingDefaultMenu(
                    Icons.Outlined.AspectRatio, "页面缩放", 1, defaultCount, reader.pageScale,
                    PageScale.entries, PageScale::label, enabled, onScaleChange
                )
                if (showOrientation) ReadingDefaultMenu(
                    Icons.Outlined.ScreenRotation, "屏幕方向", 2, defaultCount, reader.screenOrientation,
                    ScreenOrientationSetting.entries, ScreenOrientationSetting::label, enabled, onOrientationChange,
                    fallbackLabel = ScreenOrientationSetting.fromName(reader.screenOrientation).label
                )
                ProfileListItem(
                    Icons.Outlined.ViewWeek, "每章首张单页", "双页布局下，每章第一张图单独显示",
                    index = defaultCount - 1, count = defaultCount, enabled = enabled,
                    onClick = { onFirstPageSingleChange(!reader.keepFirstPageSingle) },
                    trailingContent = { Switch(reader.keepFirstPageSingle, onCheckedChange = null, enabled = enabled) }
                )
                ProfileSectionTitle("轻小说插图")
                ProfileSwitchItem(Icons.Outlined.VisibilityOff, "模糊插图预览", "预览防剧透", 0, 1,
                    checked = state.settings.blurNovelIllustrationPreviews, enabled = enabled, onChange = onNovelIllustrationBlurChange)
                ProfileSectionTitle("评论")
                ProfileSwitchItem(
                    Icons.AutoMirrored.Outlined.Comment,
                    "开启评论功能",
                    if (state.settings.commentsEnabled) "详情页、阅读器与评论请求已开启" else "已关闭，隐藏全部评论界面且不请求评论",
                    0, 1,
                    checked = state.settings.commentsEnabled,
                    enabled = enabled,
                    onChange = onCommentsEnabledChange
                )
                ProfileSectionTitle("恢复")
                ProfileListItem(
                    Icons.Outlined.Restore, "恢复阅读默认值", "仅恢复全局默认值",
                    index = 0, count = 1, enabled = enabled, onClick = { resetReader = true })
            }

            SettingsDestination.DOWNLOADS -> {
                ProfileSwitchItem(Icons.Outlined.Wifi, "仅 Wi-Fi 下载",
                    if (state.settings.wifiOnlyDownloads) "等待 Wi-Fi 连接后继续任务" else "允许使用当前网络下载",
                    0, 3, checked = state.settings.wifiOnlyDownloads, enabled = enabled, onChange = onWifiOnlyChange)
                val concurrency = state.settings.comicImageConcurrency
                var draft by remember(concurrency) { mutableStateOf<Int?>(null) }
                ReadingAdjustmentRow(
                    icon = Icons.Outlined.PhotoLibrary, label = "图片并发数", valueLabel = "${draft ?: concurrency} 张",
                    value = (draft ?: concurrency).toFloat(), range = 1f..10f, steps = 8,
                    shape = groupedListShape(first = false, last = false), enabled = enabled,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
//                    supportingText = "下一章节或暂停后继续时生效。",
                    onValueChange = { draft = it.roundToInt() },
                    onValueChangeFinished = {
                        draft?.takeIf { it != concurrency }?.let(onImageConcurrencyChange)
                        draft = null
                    }
                )
                DownloadLimitMenu(state.settings.comicDownloadLimitKiB, enabled, onDownloadLimitChange)
//                Text(
//                    "所有图片下载共用此上限。",
//                    Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
//                    color = MaterialTheme.colorScheme.onSurfaceVariant,
//                    style = MaterialTheme.typography.bodyMedium
//                )
            }
        }
        if (destination != SettingsDestination.OVERVIEW) {
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(8.dp))
            }
        }
    }

    if (embedded) {
        Column(
            verticalArrangement = Arrangement.spacedBy(ProfileListDefaults.Gap),
            content = content
        )
    } else {
        ProfileSettingsScaffold(
            title = when (destination) {
                SettingsDestination.OVERVIEW -> "设置"
                SettingsDestination.HAPTICS -> "触感反馈"
                SettingsDestination.READING -> "阅读设置"
                SettingsDestination.DOWNLOADS -> "下载设置"
            },
            onNavigateBack = onNavigateBack,
            content = content
        )
    }

    if (resetReader) ConfirmationDialog(
        title = "恢复阅读默认值？",
        description = "已阅读漫画的设置不变。",
        confirmLabel = "恢复",
        onConfirm = { resetReader = false; onReaderReset() },
        onDismiss = { resetReader = false },
        confirmEnabled = enabled,
        destructive = true
    )
}

@Composable
private fun <T : Enum<T>> ReadingDefaultMenu(
    icon: ImageVector,
    title: String,
    index: Int,
    count: Int,
    selected: String,
    choices: List<T>,
    label: (T) -> String,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    fallbackLabel: String = "默认"
) {
    val labels = choices.associate { it.name to label(it) }
    AnchoredSelectionMenu(
        choices = labels.keys.toList(), selected = selected, label = labels::getValue,
        enabled = enabled, onSelect = onSelect
    ) { openMenu ->
        ProfileListItem(
            icon, title, supportingText = null, index = index, count = count, enabled = enabled, onClick = openMenu,
            trailingContent = { SelectionMenuValue(labels[selected] ?: fallbackLabel, enabled) }
        )
    }
}

private val downloadLimitChoicesKiB = listOf(0, 512, 1024, 5 * 1024, 10 * 1024, null)

private fun downloadLimitLabel(limitKiB: Int?): String = when (limitKiB) {
    null -> "自定义"
    0 -> "不限速"
    else -> "${formatDownloadLimitMiB(limitKiB)} MiB/s"
}

@Composable
private fun DownloadLimitMenu(limitKiB: Int, enabled: Boolean, onSave: (Int) -> Unit) {
    var customInput by rememberSaveable { mutableStateOf<String?>(null) }
    AnchoredSelectionMenu(
        choices = downloadLimitChoicesKiB, selected = limitKiB.takeIf { it in downloadLimitChoicesKiB },
        label = ::downloadLimitLabel, enabled = enabled,
        onSelect = { choice ->
            if (choice == null) customInput = if (limitKiB == 0) "" else formatDownloadLimitMiB(limitKiB)
            else if (choice != limitKiB) onSave(choice)
        }
    ) { openMenu ->
        ProfileListItem(
            Icons.Outlined.Speed, "漫画下载总限速", supportingText = null,
            index = 2, count = 3, enabled = enabled, onClick = openMenu,
            trailingContent = { SelectionMenuValue(downloadLimitLabel(limitKiB), enabled) }
        )
    }

    val input = customInput ?: return
    if (!LocalRouteActive.current) return
    val value = parseDownloadLimitKiB(input, limitKiB)
    val dismiss = { customInput = null }
    val save = {
        if (enabled && value != null) {
            if (value != limitKiB) onSave(value)
            dismiss()
        }
    }
    GroupedListDialog(
        title = "自定义下载限速", onDismissRequest = dismiss,
        text = {
            Column(Modifier.verticalScrollWithMouse(rememberScrollState())) {
                OutlinedTextField(
                    value = input, onValueChange = { customInput = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = enabled,
                    isError = value == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    label = { Text("速度上限（MiB/s）") }, placeholder = { Text("不限速") },
                    supportingText = if (value == null) {
                        { Text("请输入有效的正数，最多保留三位小数。") }
                    } else null
                )
            }
        },
        confirmButton = { DialogActionButton("保存", save, enabled = enabled && value != null) },
        dismissButton = { DialogActionButton("取消", dismiss, DialogActionRole.Dismiss) }
    )
}

/** 展示使用 MiB/s，保留已有 KiB/s 偏好的精度与持久化格式。 */
internal fun formatDownloadLimitMiB(limitKiB: Int): String {
    val rounded = (limitKiB.toLong() * 1000 + 512) / 1024
    val whole = rounded / 1000
    val remainder = rounded % 1000
    return if (remainder == 0L) whole.toString() else
        "$whole.${remainder.toString().padStart(3, '0').trimEnd('0')}"
}

/** 使用十进制逐位乘法，所有平台保持 HALF_UP，避免浮点在边界处舍入不同。 */
internal fun parseDownloadLimitKiB(input: String, initialValue: Int? = null): Int? {
    val normalized = input.trim().replace(',', '.')
    if (normalized.isEmpty()) return 0
    if (normalized.length > 24 || !normalized.matches(Regex("[0-9]*([.][0-9]{0,3})?"))) return null
    if (initialValue != null && initialValue > 0 && normalized == formatDownloadLimitMiB(
            initialValue
        )
    ) return initialValue
    val digits = normalized.replace(".", "")
    if (digits.isEmpty()) return null
    val decimals = if ('.' in normalized) normalized.substringAfter('.').length else 0
    var carry = 0
    val reversed = StringBuilder()
    for (digit in digits.reversed()) {
        val product = digit.digitToInt() * 1024 + carry
        reversed.append(product % 10); carry = product / 10
    }
    while (carry > 0) {
        reversed.append(carry % 10); carry /= 10
    }
    val scaled = reversed.reverse().toString().padStart(decimals + 1, '0')
    val whole =
        scaled.dropLast(decimals).trimStart('0').ifEmpty { "0" }.toLongOrNull() ?: return null
    val fraction = scaled.takeLast(decimals)
    if (whole > Int.MAX_VALUE || whole == Int.MAX_VALUE.toLong() && fraction.any { it != '0' }) return null
    val rounded = whole + if (fraction.firstOrNull()?.let { it >= '5' } == true) 1 else 0
    return rounded.takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt()
}

internal fun hapticSettingsSummary(haptics: HapticSettings): String {
    if (!haptics.enabled) return "已关闭"
    val activeLabels = buildList {
        if (haptics.comicPage || haptics.novelPage) add("翻页")
        if (haptics.boundary) add("滚动触底")
        if (haptics.slider) add("进度条")
        if (haptics.tabs) add("切换标签页")
        if (haptics.routes) add("页面跳转")
        if (haptics.loading) add("刷新与加载")
        if (haptics.longPress) add("长按")
        if (haptics.buttons) add("按钮与开关")
    }
    return when {
        activeLabels.isEmpty() -> "已开启（未勾选具体场景）"
        activeLabels.size <= 3 -> activeLabels.joinToString("、")
        else -> "${activeLabels.take(3).joinToString("、")}等"
    }
}
