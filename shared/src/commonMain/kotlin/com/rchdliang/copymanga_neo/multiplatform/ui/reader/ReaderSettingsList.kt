package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.multiplatform.ui.components.GroupedListGap
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalUiPlatform
import com.rchdliang.copymanga_neo.multiplatform.ui.profile.ProfileListItem

@Composable
internal fun ReaderSettingsLink(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String? = null, index: Int = 0, count: Int = 1,
    enabled: Boolean = true, onClick: () -> Unit) {
    ProfileListItem(icon, label, null, index, count, onClick, enabled = enabled,
        modifier = if (value == null) Modifier else Modifier.semantics { stateDescription = value })
}

@Composable
internal fun ReaderSettingsOverview(qualityAvailable: Boolean, display: () -> Unit, turns: () -> Unit,
    quality: () -> Unit, loading: () -> Unit, pairing: @Composable () -> Unit, help: @Composable () -> Unit,
    qualityEnabled: Boolean = true, info: (() -> Unit)? = null, displaySummary: String? = null) {
    val count = 3 + (if (qualityAvailable) 1 else 0) + (if (info != null) 1 else 0)
    Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
        ReaderSettingsLink(Icons.Outlined.DisplaySettings, "显示设置", displaySummary, index = 0, count = count, onClick = display)
        ReaderSettingsLink(Icons.Outlined.Swipe, "翻页设置", index = 1, count = count, onClick = turns)
        if (qualityAvailable) ReaderSettingsLink(Icons.Outlined.AutoAwesome, "画质增强", index = 2, count = count, enabled = qualityEnabled, onClick = quality)
        ReaderSettingsLink(Icons.Outlined.CloudDownload, "图片加载", index = if (qualityAvailable) 3 else 2, count = count, onClick = loading)
        if (info != null) ReaderSettingsLink(Icons.Outlined.Info, "阅读信息", index = count - 1, count = count, onClick = info)
    }
    Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) { pairing(); help() }
}

@Composable
internal fun ReaderDisplaySettings(direction: ReadingDirection, scale: PageScale, orientation: ScreenOrientationSetting,
    directionChange: (ReadingDirection) -> Unit, scaleChange: (PageScale) -> Unit,
    orientationChange: (ScreenOrientationSetting) -> Unit, reset: () -> Unit, layout: (@Composable () -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(GroupedListGap)) {
        layout?.invoke()
        ReaderDisplayChoice(Icons.Outlined.SwapHoriz, "阅读方向", direction, ReadingDirection.entries,
            { it.label }, first = layout == null, last = false, onSelect = directionChange)
        if (LocalUiPlatform.current?.supportsScreenOrientation != false) {
            ReaderDisplayChoice(Icons.Outlined.ScreenRotation, "屏幕方向", orientation, ScreenOrientationSetting.entries,
                { it.label }, first = false, last = false, onSelect = orientationChange)
        }
        ReaderDisplayChoice(Icons.Outlined.AspectRatio, "页面缩放", scale, PageScale.entries,
            { it.label }, first = false, onSelect = scaleChange)
    }
    TextButton(onClick = reset) { Text("重置显示设置", color = MaterialTheme.colorScheme.primary) }
}

@Composable
internal fun ReaderQualitySection(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

internal val ReadingDirection.choiceLabel: String get() = when(this) {
    ReadingDirection.LEFT_TO_RIGHT -> "左→右"; ReadingDirection.RIGHT_TO_LEFT -> "右→左"; ReadingDirection.TOP_TO_BOTTOM -> "向下"
}
internal val PageScale.choiceLabel: String get() = when(this) {
    PageScale.FIT_SCREEN -> "整页"; PageScale.FIT_HEIGHT -> "等高"; PageScale.FIT_WIDTH -> "等宽"
}
