package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.EmptyCoroutineContext

class ToastState internal constructor(
    private val scope: CoroutineScope,
    private val snackbarHostState: SnackbarHostState
) {
    private val pendingMessages = MutableStateFlow<Set<String>>(emptySet())

    fun showToast(message: String) {
        scope.launch {
            if (message in pendingMessages.getAndUpdate { it + message }) return@launch
            try {
                snackbarHostState.showSnackbar(
                    message = message,
                    withDismissAction = true,
                    duration = if (message.length > 24) SnackbarDuration.Long else SnackbarDuration.Short
                )
            } finally {
                pendingMessages.update { it - message }
            }
        }
    }

    fun showSnackbar(message: String, actionLabel: String, onAction: (() -> Unit)? = null) {
        scope.launch {
            val result = snackbarHostState.showSnackbar(message, actionLabel, withDismissAction = true,
                duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) onAction?.invoke()
        }
    }
}

val LocalToastHost: ProvidableCompositionLocal<ToastState> = compositionLocalOf {
    ToastState(CoroutineScope(EmptyCoroutineContext), SnackbarHostState())
}

@Composable
fun AppToastHost(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    val state = remember(scope, host) { ToastState(scope, host) }
    CompositionLocalProvider(LocalToastHost provides state) {
        Box(modifier.fillMaxSize()) {
            content()
            AppSnackbarHost(host, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 48.dp))
        }
    }
}

@Composable
fun AppSnackbarHost(host: SnackbarHostState, modifier: Modifier = Modifier) {
    val system = LocalAccessibilityManager.current
    val timeouts = remember(system) { SnackbarTimeouts(system) }
    CompositionLocalProvider(LocalAccessibilityManager provides timeouts) {
        SnackbarHost(host, modifier) { data ->
            // 仅转换展示文字，保留原始消息、去重键与操作回调。
            val message = metadataText(data.visuals.message)
            val label = data.visuals.actionLabel?.let { metadataText(it) }
            val display = remember(data, message, label) {
                if (message == data.visuals.message && label == data.visuals.actionLabel) data
                else object : SnackbarData by data {
                    override val visuals = object : SnackbarVisuals by data.visuals {
                        override val message = message
                        override val actionLabel = label
                    }
                }
            }
            Snackbar(snackbarData = display)
        }
    }
}

// Material 3 只提供时长枚举。在系统应用无障碍偏好前，仅替换 Snackbar 的默认时长。
internal class SnackbarTimeouts(private val system: AccessibilityManager?) : AccessibilityManager {
    override fun calculateRecommendedTimeoutMillis(
        originalTimeoutMillis: Long,
        containsIcons: Boolean,
        containsText: Boolean,
        containsControls: Boolean
    ): Long {
        val timeout = when (originalTimeoutMillis) {
            4_000L -> 2_500L
            10_000L -> 5_000L
            else -> originalTimeoutMillis
        }
        return system?.calculateRecommendedTimeoutMillis(timeout, containsIcons, containsText, containsControls)
            ?: timeout
    }
}
