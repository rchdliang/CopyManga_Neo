package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import com.rchdliang.copymanga_neo.multiplatform.ui.components.verticalScrollWithMouse
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalToastHost
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListGap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListHeading
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListRow

@Composable
fun ReaderSettingsDialog(
    readingDirection: ReadingDirection,
    pageScale: PageScale,
    screenOrientation: ScreenOrientationSetting,
    onReadingDirectionChange: (ReadingDirection) -> Unit,
    onPageScaleChange: (PageScale) -> Unit,
    onScreenOrientationChange: (ScreenOrientationSetting) -> Unit,
    onDismiss: () -> Unit,
    onResetPreferences: () -> Unit = {},
    leadingSettings: (@Composable () -> Unit)? = null,
    turnSettings: @Composable () -> Unit = {},
    loadingSettings: @Composable () -> Unit = {},
    pairingSettings: @Composable () -> Unit = {},
    helpSettings: @Composable () -> Unit = {},
    qualitySettings: (@Composable () -> Unit)? = null,
    onQualitySelected: (() -> Unit)? = null,
    qualityEnabled: Boolean = true,
    infoSettings: (@Composable () -> Unit)? = null,
    onResetReadingInfo: (() -> Unit)? = null,
    pageLayout: String? = null
) {
    var pages by remember { mutableStateOf<List<ReaderSettingsPage>>(emptyList()) }
    val section = pages.lastOrNull()
    val navigate: (ReaderSettingsPage?) -> Unit = { page ->
        pages = if (page == null) pages.dropLast(1) else pages + page
    }
    val back = { readerSettingsBack(pages.isNotEmpty(), { navigate(null) }, onDismiss) }
    // 子页始终消费最新状态，避免点击入口时捕获旧的设置快照。
    val displayContent by rememberUpdatedState<@Composable () -> Unit> {
        ReaderDisplaySettings(readingDirection, pageScale, screenOrientation,
            onReadingDirectionChange, onPageScaleChange, onScreenOrientationChange, onResetPreferences, leadingSettings)
    }
    val info by rememberUpdatedState(infoSettings)
    val resetInfo by rememberUpdatedState(onResetReadingInfo)
    val infoResetButton: (@Composable () -> Unit)? = if (onResetReadingInfo == null) null else {
        { TextButton(onClick = { resetInfo?.invoke() },
            modifier = Modifier.semantics { contentDescription = "重置全部阅读信息" }) { Text("重置全部") } }
    }
    val layoutLabel = when (pageLayout) {
        "AUTO" -> "自动布局"
        "DOUBLE" -> "双页"
        "SINGLE" -> "单页"
        else -> readingDirection.choiceLabel
    }
    val turns by rememberUpdatedState(turnSettings)
    val loading by rememberUpdatedState(loadingSettings)
    val quality by rememberUpdatedState(qualitySettings)
    if (!LocalRouteActive.current) return
    val title = section?.title ?: "阅读设置"
    val body: @Composable () -> Unit = {
        CompositionLocalProvider(LocalReaderSettingsNavigation provides navigate) {
            Column(Modifier.verticalScrollWithMouse(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(if (section?.grouped == false) 12.dp else 10.dp)) {
                if (section != null) section.content() else ReaderSettingsOverview(
                    qualitySettings != null || onQualitySelected != null,
                    display = { navigate(ReaderSettingsPage("显示设置", grouped = true) { displayContent() }) },
                    turns = { navigate(ReaderSettingsPage("翻页设置", grouped = true, titleWeight = FontWeight.Normal) { turns() }) },
                    quality = { if (onQualitySelected != null) onQualitySelected() else navigate(ReaderSettingsPage("画质增强") { quality?.invoke() }) },
                    loading = { navigate(ReaderSettingsPage("图片加载", grouped = true) { loading() }) },
                    pairing = pairingSettings, help = helpSettings, qualityEnabled = qualityEnabled,
                    displaySummary = "$layoutLabel · ${pageScale.choiceLabel}",
                    info = if (infoSettings == null) null else {
                        { navigate(ReaderSettingsPage("阅读信息", infoResetButton, grouped = true, titleWeight = FontWeight.Normal) { info?.invoke() }) }
                    })
            }
        }
    }
    val confirm: @Composable () -> Unit = {
        TextButton(onClick = back) { Text(if (section == null) "完成" else "返回") }
    }
    if (section == null || section.grouped) {
        GroupedListDialog(title, back, body, confirm, section?.secondaryAction,
            titleWeight = section?.titleWeight ?: FontWeight.Normal, containerColor = AlertDialogDefaults.containerColor)
    } else AlertDialog(
        onDismissRequest = back, title = { Text(title, color = MaterialTheme.colorScheme.onSurface) },
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(.94f),
        properties = DialogProperties(usePlatformDefaultWidth = false), text = body, confirmButton = confirm
    )
}

@Composable
fun ReaderImageActionDialog(
    title: String,
    currentImageUrl: String?,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
    viewModel: ReaderImageActionsViewModel,
    platform: ReaderPlatform
) {
    val toastHost = LocalToastHost.current
    val state by viewModel.uiState.collectAsState()
    val currentDismiss by rememberUpdatedState(onDismiss)
    ActiveRouteLaunchedEffect(state.pending, viewModel, platform) {
        viewModel.launchPending(platform)
    }
    ActiveRouteLaunchedEffect(state.dismissRequested) {
        if (state.dismissRequested) {
            viewModel.consumeDismissRequest()
            currentDismiss()
        }
    }
    ActiveRouteLaunchedEffect(state.message) {
        state.message?.let {
            toastHost.showToast(it)
            val close = state.closeAfterMessage
            viewModel.clearMessage()
            if (close) currentDismiss()
        }
    }

    if (LocalRouteActive.current) GroupedListDialog(
        onDismissRequest = { viewModel.cancel(); onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !state.busy,
            dismissOnClickOutside = !state.busy
        ),
        title = title,
        text = {
            Column(Modifier.verticalScrollWithMouse(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val imageAvailable = !state.busy && currentImageUrl != null
                Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
                    GroupedListRow(Icons.Default.Refresh, "刷新", last = false, enabled = !state.busy, onClick = onRefresh)
                    GroupedListRow(Icons.Default.Share, "分享图片", first = false, enabled = imageAvailable, onClick = {
                        viewModel.perform(ReaderImageAction.SHARE, currentImageUrl, title)
                    })
                }
                Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
                    GroupedListHeading("保存")
                    val target = platform.imageSaveTarget
                    GroupedListRow(Icons.Default.Save, target.label, target.destination, last = false, enabled = imageAvailable, onClick = {
                        viewModel.perform(ReaderImageAction.SAVE, currentImageUrl, title)
                    })
                    GroupedListRow(Icons.Default.SaveAlt, "另存为…", "选择保存位置", first = false, enabled = imageAvailable, onClick = {
                        viewModel.perform(ReaderImageAction.SAVE_AS, currentImageUrl, title)
                    })
                }
                if (state.busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        "正在准备或保存图片…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = { viewModel.cancel(); onDismiss() }) {
                Text("取消", color = MaterialTheme.colorScheme.primary)
            }
        }
    )
}
