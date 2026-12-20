package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import com.rchdliang.copymanga_neo.multiplatform.ui.components.rememberControlledSliderState
import com.rchdliang.copymanga_neo.multiplatform.ui.components.verticalScrollWithMouse
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil3.Image
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import androidx.compose.foundation.selection.selectableGroup
import com.rchdliang.copymanga_neo.domain.model.ReaderToolsSettings
import kotlin.math.roundToInt

internal enum class ReaderRestoreMode(val label: String) {
    OFF("关"), RESTORE("Restore"), SOFT("RestoreSoft")
}

internal enum class ReaderRestoreLevel { S, M, L, VL, UL }

internal data class ReaderRestoreSelection(val mode: ReaderRestoreMode, val level: ReaderRestoreLevel = ReaderRestoreLevel.M) {
    val modelId: Int get() = (mode.ordinal - 1) * 5 + level.ordinal
    val pack: String get() = (if (mode == ReaderRestoreMode.RESTORE) "restore_" else "soft_") + level.name.lowercase() + ".akv"
}

internal fun ReaderToolsSettings.restoreSelection(): ReaderRestoreSelection {
    val mode = ReaderRestoreMode.entries.firstOrNull { it.name == restorationMode } ?: ReaderRestoreMode.OFF
    val rememberedMode = if (mode == ReaderRestoreMode.OFF) restorationLastMode else mode.name
    val value = if (rememberedMode == ReaderRestoreMode.SOFT.name) restoreSoftLevel else restoreLevel
    return ReaderRestoreSelection(mode, ReaderRestoreLevel.entries.firstOrNull { it.name == value } ?: ReaderRestoreLevel.M)
}

internal fun ReaderToolsSettings.withRestoreMode(mode: ReaderRestoreMode) = copy(
    restorationMode = mode.name,
    restorationLastMode = if (mode == ReaderRestoreMode.OFF) restorationLastMode else mode.name
)

internal fun ReaderToolsSettings.withRestoreLevel(level: ReaderRestoreLevel): ReaderToolsSettings =
    if (restorationMode == ReaderRestoreMode.SOFT.name ||
        (restorationMode == ReaderRestoreMode.OFF.name && restorationLastMode == ReaderRestoreMode.SOFT.name)) {
        copy(restoreSoftLevel = level.name)
    } else copy(restoreLevel = level.name)

internal sealed interface ReaderRestoreStatus {
    data class Message(val text: String) : ReaderRestoreStatus
    data class Ready(val elapsedMillis: Long) : ReaderRestoreStatus
}
internal data class ReaderRestoreOutput(val image: ImageBitmap, val elapsedMillis: Long, val cacheHit: Boolean)
internal class ReaderRestoreUnavailable(message: String) : Exception(message)

/** 首版只处理有界的单张静态图，不改变输入尺寸，不把长图偷偷缩小。 */
internal fun readerRestoreSizeAllowed(width: Int, height: Int): Boolean =
    width in 1..16384 && height in 1..16384 && width.toLong() * height <= 4_194_304L

internal interface ReaderRestoreEngine {
    val unavailableReason: String?
    suspend fun restore(source: Image, selection: ReaderRestoreSelection, pageKey: String): ReaderRestoreOutput
    fun clear()
    fun close()
}

internal class UnsupportedReaderRestoreEngine(override val unavailableReason: String) : ReaderRestoreEngine {
    override suspend fun restore(source: Image, selection: ReaderRestoreSelection, pageKey: String): ReaderRestoreOutput =
        throw ReaderRestoreUnavailable(unavailableReason)
    override fun clear() = Unit
    override fun close() = Unit
}

@Composable
internal expect fun rememberReaderRestoreEngine(): ReaderRestoreEngine

internal val LocalReaderRestoreEngine = staticCompositionLocalOf<ReaderRestoreEngine?> { null }
internal val LocalReaderRestoreSelection = staticCompositionLocalOf { ReaderRestoreSelection(ReaderRestoreMode.OFF) }
internal val LocalReaderRestoreStatus = staticCompositionLocalOf<((String, ReaderRestoreStatus) -> Unit)?> { null }

/** 原图先显示；请求失效后拒收旧结果。翻页与切换模型不会修改原图、下载或历史记录。 */
@Composable
internal fun readerRestorePainter(original: Painter, source: Image, pageKey: String, active: Boolean): Painter {
    val engine = LocalReaderRestoreEngine.current
    val selection = LocalReaderRestoreSelection.current
    val mode = selection.mode
    val report = LocalReaderRestoreStatus.current
    var output by remember(engine, source, pageKey, selection) { mutableStateOf<ReaderRestoreOutput?>(null) }
    var status by remember(engine, source, pageKey, selection) {
        mutableStateOf<ReaderRestoreStatus>(ReaderRestoreStatus.Message("原图"))
    }
    LaunchedEffect(engine, source, pageKey, selection, active) {
        if (!active || mode == ReaderRestoreMode.OFF || engine == null) return@LaunchedEffect
        output = null
        engine.unavailableReason?.let {
            status = ReaderRestoreStatus.Message(it)
            return@LaunchedEffect
        }
        status = ReaderRestoreStatus.Message("修复中，先显示原图")
        try {
            // 拖动档位时合并短时间内的请求，只处理最后选中的模型。
            delay(150)
            val result = engine.restore(source, selection, pageKey)
            currentCoroutineContext().ensureActive()
            output = result
            status = ReaderRestoreStatus.Ready(result.elapsedMillis)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: ReaderRestoreUnavailable) {
            status = ReaderRestoreStatus.Message(error.message ?: "修复不可用，显示原图")
        } catch (_: Exception) {
            status = ReaderRestoreStatus.Message("修复失败，显示原图")
        }
    }
    // 在组合中读取，确保测量或异步状态改变时重新报告。
    val currentStatus = status
    DisposableEffect(pageKey, source, engine, selection, active) {
        onDispose {
            if (active && mode != ReaderRestoreMode.OFF) {
                report?.invoke(pageKey, ReaderRestoreStatus.Message("等待原图"))
            }
        }
    }
    SideEffect { if (active && mode != ReaderRestoreMode.OFF) report?.invoke(pageKey, currentStatus) }
    val result = output
    return if (active && mode != ReaderRestoreMode.OFF && result != null) {
        remember(result.image) { BitmapPainter(result.image) }
    } else original
}


/** 模式与档位直接作用于阅读画面；两种模式的档位由调用者分别持久化。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderRestoreControls(
    selection: ReaderRestoreSelection,
    unavailableReason: String?,
    statuses: List<ReaderRestoreStatus>,
    onMode: (ReaderRestoreMode) -> Unit,
    onLevel: (ReaderRestoreLevel) -> Unit,
    enabled: Boolean = true,
) {
    val canAdjust = enabled && selection.mode != ReaderRestoreMode.OFF && unavailableReason == null
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("画质修复", modifier = Modifier.align(Alignment.CenterVertically),
            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        if (canAdjust) statuses.filterIsInstance<ReaderRestoreStatus.Ready>().forEach { result ->
            Surface(
                modifier = Modifier.align(Alignment.CenterVertically),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Text("${result.elapsedMillis} ms", modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        ReaderRestoreMode.entries.forEachIndexed { index, option ->
            ToggleButton(
                checked = selection.mode == option,
                onCheckedChange = { if (it && selection.mode != option) onMode(option) },
                enabled = option == ReaderRestoreMode.OFF || (enabled && unavailableReason == null),
                modifier = Modifier.weight(when (option) { ReaderRestoreMode.OFF -> .7f; ReaderRestoreMode.RESTORE -> 1f; ReaderRestoreMode.SOFT -> 1.3f })
                    .testTag("reader-restore-${option.name}"),
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    2 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
            ) { Text(option.label, color = LocalContentColor.current, maxLines = 1) }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("模型档位", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(selection.level.name, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge)
    }
    Slider(
        state = rememberControlledSliderState(selection.level.ordinal.toFloat(), 0f..4f, steps = 3),
        onValueChange = {
            val level = ReaderRestoreLevel.entries[it.roundToInt().coerceIn(0, 4)]
            if (level != selection.level) onLevel(level)
        },
        enabled = canAdjust,
        modifier = Modifier.fillMaxWidth().testTag("reader-restore-level")
    )
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        ReaderRestoreLevel.entries.forEach { level ->
            Text(level.name, color = if (canAdjust && selection.level == level) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        }
    }
    val message = unavailableReason ?: if (!enabled) "返回图片页后可调节" else
        statuses.filterIsInstance<ReaderRestoreStatus.Message>().joinToString("\n") { it.text }
    if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun ReaderQualityControls(
    tools: ReaderToolsSettings,
    unavailableReason: String?,
    statuses: List<ReaderRestoreStatus>,
    onToolsChange: ((ReaderToolsSettings) -> ReaderToolsSettings) -> Unit,
    sharpnessStatus: String? = null,
) {
    val selection = tools.restoreSelection()
    val sharpeningEnabled = selection.mode == ReaderRestoreMode.OFF
    ReaderQualitySection {
        ReaderRestoreControls(selection, unavailableReason, statuses,
            onMode = { mode -> onToolsChange { it.withRestoreMode(mode) } },
            onLevel = { level -> onToolsChange { it.withRestoreLevel(level) } })
    }
    ReaderQualitySection {
        ReaderSharpnessOptions(tools.sharpness, tools.sharpnessRestore,
            onReset = { onToolsChange { it.copy(sharpness = READER_SHARPNESS_DEFAULT, sharpnessRestore = READER_SHARPNESS_RESTORE) } },
            enabled = sharpeningEnabled,
            supportingText = if (!sharpeningEnabled) "画质修复开启时暂停锐化" else sharpnessStatus
        ) { value ->
            onToolsChange { it.copy(sharpness = normalizedReaderSharpness(value), sharpnessRestore = if (value > 0f) value else it.sharpnessRestore) }
        }
    }
}

/** 预览直接复用完整画质设置，画面可在面板之外继续缩放与拖动。 */
@Composable
internal fun ReaderQualityPreviewPanel(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("画质增强", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Column(Modifier.weight(1f, fill = false).verticalScrollWithMouse(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onBack, modifier = Modifier.testTag("reader-quality-back")) {
                    Text("返回", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
