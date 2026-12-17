package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brightness4
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.DesignServices
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.model.AppColorSpec
import com.rchdliang.copymanga_neo.domain.model.AppColorStyle
import com.rchdliang.copymanga_neo.domain.model.AppThemeMode
import com.rchdliang.copymanga_neo.domain.model.AppThemePalette
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AnchoredSelectionMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalUiPlatform
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyRow
import com.rchdliang.copymanga_neo.multiplatform.ui.components.SelectionMenuValue
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.appColorScheme

internal val AppThemeMode.label: String
    get() = when (this) {
        AppThemeMode.SYSTEM -> "跟随系统"
        AppThemeMode.LIGHT -> "浅色"
        AppThemeMode.DARK -> "深色"
    }

private val AppColorStyle.label: String
    get() = when (this) {
        AppColorStyle.TONAL_SPOT -> "柔和"
        AppColorStyle.VIBRANT -> "鲜明"
        AppColorStyle.EXPRESSIVE -> "表现力"
        AppColorStyle.NEUTRAL -> "低饱和"
        AppColorStyle.MONOCHROME -> "黑白"
    }

private val presetThemeColors = listOf(
    "默认" to null, "海蓝" to 0x2466BD, "松绿" to 0x267353, "青绿" to 0x007F83,
    "紫罗兰" to 0x7951B5, "玫红" to 0xAB476D, "珊瑚红" to 0xBF5044, "琥珀" to 0xAE6900
)

private val AppColorSpec.label: String
    get() = when (this) {
        AppColorSpec.DEFAULT -> "默认"
        AppColorSpec.SPEC_2021 -> "2021"
        AppColorSpec.SPEC_2025 -> "2025"
    }

@Composable
internal fun AppearanceThemeScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val enabled = !state.isLoading && !state.isSaving
    val settings = state.settings
    val palette = settings.themePalette
    val platform = LocalUiPlatform.current
    val dark = when (settings.themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    val supportsSystem = platform?.dynamicColorScheme(dark) != null
    val supportsBack = platform?.supportsPredictiveBack == true
    var editing by rememberSaveable { mutableStateOf(false) }

    fun selectColor(rgb: Int?) {
        viewModel.updateThemePalette { it.copy(seedRgb = rgb, followSystemColor = false) }
    }

    ProfileSettingsScaffold("主题设置", onBack, contentSpacing = 16.dp) {
        ThemePreview(MaterialTheme.colorScheme, Modifier.align(Alignment.CenterHorizontally))
        ThemeColors(
            palette, dark, supportsSystem, enabled,
            onSystem = { viewModel.updateThemePalette { it.copy(followSystemColor = true) } },
            onSelect = ::selectColor, onEdit = { editing = true }
        )
        ThemeModeButtons(settings.themeMode, enabled, viewModel::setThemeMode)
        Column(verticalArrangement = Arrangement.spacedBy(ProfileListDefaults.Gap)) {
            AnchoredSelectionMenu(
                AppColorStyle.entries, palette.style, { it.label },
                onSelect = { style -> viewModel.updateThemePalette { it.copy(style = style) } }, enabled = enabled
            ) { openMenu ->
                ProfileListItem(
                    Icons.Outlined.Style, "色彩风格", null, 0, 2, enabled = enabled, onClick = openMenu,
                    trailingContent = { SelectionMenuValue(palette.style.label, enabled) }
                )
            }
            AnchoredSelectionMenu(
                AppColorSpec.entries, palette.spec, { it.label },
                onSelect = { spec -> viewModel.updateThemePalette { it.copy(spec = spec) } }, enabled = enabled
            ) { openMenu ->
                ProfileListItem(
                    Icons.Outlined.DesignServices, "色彩标准", null, 1, 2, enabled = enabled, onClick = openMenu,
                    trailingContent = { SelectionMenuValue(palette.spec.label, enabled) }
                )
            }
        }
        ProfileSwitchItem(
            Icons.Outlined.DarkMode, "纯黑背景", "在深色模式下将页面背景设为纯黑",
            index = 0, count = 1, checked = palette.pureBlack, enabled = enabled,
            onChange = { checked -> viewModel.updateThemePalette { it.copy(pureBlack = checked) } }
        )
        if (supportsBack) {
            ProfileSwitchItem(
                Icons.Outlined.Swipe, "预测性返回手势", "从屏幕边缘滑动时预览上一页",
                index = 0, count = 1, checked = settings.predictiveBackEnabled, enabled = enabled,
                onChange = viewModel::setPredictiveBackEnabled
            )
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }

    if (editing && LocalRouteActive.current) {
        ThemeColorDialog(palette.seedRgb, onDismiss = { editing = false }) { rgb ->
            selectColor(rgb)
            editing = false
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemeModeButtons(mode: AppThemeMode, enabled: Boolean, select: (AppThemeMode) -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        AppThemeMode.entries.forEach { option ->
            ToggleButton(
                checked = mode == option,
                onCheckedChange = { if (it) select(option) },
                enabled = enabled,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { role = Role.RadioButton },
                shapes = when (option) {
                    AppThemeMode.SYSTEM -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    AppThemeMode.LIGHT -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    AppThemeMode.DARK -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                }
            ) {
                val icon = when (option) {
                    AppThemeMode.SYSTEM -> Icons.Filled.Brightness4
                    AppThemeMode.LIGHT -> Icons.Filled.LightMode
                    AppThemeMode.DARK -> Icons.Filled.DarkMode
                }
                Icon(icon, option.label)
            }
        }
    }
}

@Composable
private fun ThemeColors(
    palette: AppThemePalette, dark: Boolean, supportsSystem: Boolean, enabled: Boolean,
    onSystem: () -> Unit, onSelect: (Int?) -> Unit, onEdit: () -> Unit
) {
    val system = supportsSystem && palette.followSystemColor
    val presetIndex = presetThemeColors.indexOfFirst { it.second == palette.seedRgb }
    val custom = !system && presetIndex < 0
    val firstPreset = if (supportsSystem) 1 else 0
    val selectedIndex = when {
        system -> 0
        custom -> firstPreset + presetThemeColors.size
        else -> firstPreset + presetIndex
    }
    val scroll = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
    MouseDragLazyRow(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        state = scroll,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (supportsSystem) {
            item {
                ThemeSwatch("跟随系统配色", appColorScheme(dark, palette.copy(followSystemColor = true)),
                    system, enabled, onSystem)
            }
        }
        items(presetThemeColors) { (name, rgb) ->
            val scheme = appColorScheme(dark, palette.copy(followSystemColor = false, seedRgb = rgb))
            ThemeSwatch(name, scheme, !system && palette.seedRgb == rgb, enabled) { onSelect(rgb) }
        }
        item {
            FilledTonalIconButton(
                onClick = onEdit, enabled = enabled,
                modifier = Modifier.size(68.dp).semantics { selected = custom },
                shape = RoundedCornerShape(20.dp),
                colors = if (custom) IconButtonDefaults.filledIconButtonColors()
                    else IconButtonDefaults.filledTonalIconButtonColors()
            ) {
                Icon(Icons.Outlined.Colorize, "自定义主题色")
            }
        }
    }
}

@Composable
private fun ThemeSwatch(name: String, colors: ColorScheme, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val progress by animateFloatAsState(if (selected) 1f else 0f)
    Box(
        Modifier.size(68.dp).clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceContainer)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(46.dp)) {
            drawArc(colors.primaryContainer, 180f, 180f, true)
            drawArc(colors.tertiaryContainer, 0f, 180f, true)
            drawCircle(colors.primary, (10 + 3 * progress).dp.toPx())
            drawCircle(colors.primary, 28.dp.toPx(), alpha = progress, style = Stroke(2.dp.toPx()))
        }
        if (selected) Icon(Icons.Filled.Check, null, Modifier.size(17.dp), tint = colors.onPrimary)
    }
}

@Composable
private fun ThemePreview(colors: ColorScheme, modifier: Modifier) {
    Surface(
        modifier.width(164.dp).clearAndSetSemantics { contentDescription = "主题预览" },
        shape = RoundedCornerShape(24.dp), color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("CopyManga Neo", Modifier.padding(4.dp), style = MaterialTheme.typography.labelLarge)
            Row(
                Modifier.fillMaxWidth().background(colors.primaryContainer, CircleShape).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Search, null, Modifier.size(16.dp), tint = colors.onPrimaryContainer)
                Spacer(Modifier.width(6.dp))
                Box(Modifier.width(56.dp).height(5.dp).background(colors.onPrimaryContainer.copy(alpha = .35f), CircleShape))
            }
            Column(
                Modifier.fillMaxWidth().background(colors.surfaceContainer, MaterialTheme.shapes.medium).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                repeat(2) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val covers = listOf(colors.secondaryContainer, colors.tertiaryContainer, colors.primaryContainer)
                        repeat(3) { column ->
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.fillMaxWidth().aspectRatio(.72f)
                                    .background(covers[(column + row) % covers.size], MaterialTheme.shapes.extraSmall))
                                Box(Modifier.fillMaxWidth(.75f).height(4.dp)
                                    .background(colors.onSurfaceVariant.copy(alpha = .4f), CircleShape))
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Icon(Icons.Filled.Home, null, Modifier.background(colors.primary, CircleShape)
                    .padding(horizontal = 8.dp, vertical = 2.dp).size(16.dp), tint = colors.onPrimary)
                Icon(Icons.Filled.Bookmarks, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                Icon(Icons.Filled.Person, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            }
        }
    }
}
