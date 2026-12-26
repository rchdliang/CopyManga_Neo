@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalAppHaptics

import com.rchdliang.copymanga_neo.multiplatform.ui.components.LabelWithPill

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppSwitch
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme

/** 目前 Material 3 未提供对应公开 token 的列表尺寸。 */
internal object ProfileListDefaults {
    val MinHeight = 72.dp
    val Gap = 3.dp
    val NavigationGroupGap = 10.dp
}

@Composable
internal fun ProfileSwitchItem(
    icon: ImageVector, label: String, supportingText: String, index: Int, count: Int,
    checked: Boolean, enabled: Boolean, beforeSwitch: @Composable () -> Unit = {}, onChange: (Boolean) -> Unit
) {
    val feedback = LocalAppHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    ProfileListItem(icon, label, supportingText, index, count, enabled = enabled,
        interactionSource = interactionSource, onClick = {
        feedback.toggle(!checked)
        onChange(!checked)
    },
        modifier = Modifier.semantics { role = Role.Switch; toggleableState = ToggleableState(checked) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                beforeSwitch()
                AppSwitch(checked = checked, onCheckedChange = null, enabled = enabled, interactionSource = interactionSource)
            }
        })
}

/** 我的页面与黑名单管理共用的 Expressive 分组列表项。 */
@Composable
internal fun ProfileListItem(
    icon: ImageVector,
    label: String,
    supportingText: String?,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    verticalAlignment: Alignment.Vertical = ListItemDefaults.verticalAlignment(),
    badge: String? = null,
    badgeContent: (@Composable () -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val outer = MaterialTheme.shapes.extraLarge
    val inner = MaterialTheme.shapes.small
    val shape = inner.copy(
        topStart = if (index == 0) outer.topStart else inner.topStart,
        topEnd = if (index == 0) outer.topEnd else inner.topEnd,
        bottomStart = if (index == count - 1) outer.bottomStart else inner.bottomStart,
        bottomEnd = if (index == count - 1) outer.bottomEnd else inner.bottomEnd
    )
    SegmentedListItem(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        verticalAlignment = verticalAlignment,
        shapes = ListItemDefaults.shapes(shape = shape),
        colors = ListItemDefaults.colors(
            containerColor = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            supportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (supportingText == null) 56.dp else ProfileListDefaults.MinHeight),
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                contentColor = if (enabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                modifier = Modifier.size(IconButtonDefaults.smallContainerSize())
            ) {
                Box(contentAlignment = Alignment.Center) {
                    // Material 图标使用其默认的 24dp 固有尺寸。
                    Icon(icon, contentDescription = null)
                }
            }
        },
        supportingContent = supportingText?.let { supporting ->
            { Text(supporting, style = MaterialTheme.typography.bodyMedium, color = LocalContentColor.current) }
        },
        trailingContent = trailingContent ?: {
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null,
                tint = LocalContentColor.current
            )
        }
    ) {
        when {
            badgeContent != null -> FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(label, Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodyLarge, color = LocalContentColor.current)
                Box(Modifier.align(Alignment.CenterVertically)) { badgeContent() }
            }
            badge != null -> LabelWithPill(label, badge, style = MaterialTheme.typography.bodyLarge, compact = true)
            else -> Text(label, style = MaterialTheme.typography.bodyLarge, color = LocalContentColor.current)
        }
    }
}

@Preview(name = "组件 - 列表项 (浅色)", showBackground = true, widthDp = 360)
@Composable
private fun ProfileListItemPreview() {
    CopyManga_NeoTheme {
        Surface {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(ProfileListDefaults.Gap)
            ) {
                ProfileListItem(
                    icon = Icons.Outlined.Settings,
                    label = "设置",
                    supportingText = "网络与外观配置",
                    index = 0,
                    count = 3,
                    onClick = {}
                )
                ProfileListItem(
                    icon = Icons.Outlined.Palette,
                    label = "外观主题",
                    supportingText = "切换深色模式与动态色彩",
                    index = 1,
                    count = 3,
                    onClick = {}
                )
                ProfileListItem(
                    icon = Icons.Outlined.Info,
                    label = "关于",
                    supportingText = "版本信息与软件设置备份",
                    index = 2,
                    count = 3,
                    onClick = {}
                )
            }
        }
    }
}

@Preview(name = "组件 - 列表项 (深色)", showBackground = true, widthDp = 360)
@Composable
private fun ProfileListItemDarkPreview() {
    CopyManga_NeoTheme(darkTheme = true) {
        Surface {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(ProfileListDefaults.Gap)
            ) {
                ProfileListItem(
                    icon = Icons.Outlined.Settings,
                    label = "设置",
                    supportingText = "网络与外观配置",
                    index = 0,
                    count = 3,
                    onClick = {}
                )
                ProfileListItem(
                    icon = Icons.Outlined.Palette,
                    label = "外观主题",
                    supportingText = "切换深色模式与动态色彩",
                    index = 1,
                    count = 3,
                    onClick = {}
                )
                ProfileListItem(
                    icon = Icons.Outlined.Info,
                    label = "关于",
                    supportingText = "版本信息与软件设置备份",
                    index = 2,
                    count = 3,
                    onClick = {}
                )
            }
        }
    }
}
