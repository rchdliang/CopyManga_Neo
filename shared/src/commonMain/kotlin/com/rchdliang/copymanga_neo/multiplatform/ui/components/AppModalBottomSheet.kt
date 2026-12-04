package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalWithHostDefaultOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.NavigationEventDispatcherOwnerHostDefaultKey
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.launch

// The NavHost supplies its own owner. The dialog window receives system gestures on its host owner.
private val LocalSheetWindowOwner = compositionLocalWithHostDefaultOf(NavigationEventDispatcherOwnerHostDefaultKey)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppModalBottomSheet(
    onDismissRequest: () -> Unit,
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.modalWindowInsets },
    visible: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val commitOnly = LocalUiPlatform.current?.supportsPredictiveBack == true &&
        !LocalPredictiveBackEnabled.current && LocalSheetWindowOwner.current != null
    val scope = rememberCoroutineScope()
    val latestDismiss by rememberUpdatedState(onDismissRequest)
    var closing by remember { mutableStateOf(false) }
    val closeOnCommit = {
        if (!closing) {
            closing = true
            scope.launch {
                try {
                    sheetState.hide()
                    if (!sheetState.isVisible) latestDismiss()
                } finally {
                    if (sheetState.isVisible) closing = false
                }
            }
        }
    }
    BackHandler(isTransient = true, onBack = closeOnCommit)
    // Material installs its predictive handler above the sheet content. Bind it to the
    // dialog's own dispatcher once its window exists, so it receives the system gesture.
    var windowOwner by remember { mutableStateOf<NavigationEventDispatcherOwner?>(null) }
    val owners = windowOwner?.let { arrayOf(LocalNavigationEventDispatcherOwner provides it) } ?: emptyArray()
    CompositionLocalProvider(*owners) {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = Modifier.graphicsLayer { alpha = if (visible) 1f else 0f }.windowLayerBack(closeOnCommit),
            scrimColor = if (visible) BottomSheetDefaults.ScrimColor else Color.Transparent,
            sheetState = sheetState,
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !commitOnly),
            contentWindowInsets = contentWindowInsets,
        ) {
            val owner = LocalSheetWindowOwner.current
            SideEffect { windowOwner = owner }
            if (commitOnly && windowOwner != null) {
                NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = closeOnCommit)
            }
            WindowLayerClipboard { content() }
        }
    }
}
