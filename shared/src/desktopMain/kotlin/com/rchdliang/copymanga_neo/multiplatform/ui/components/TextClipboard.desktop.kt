package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.BasicAlertDialogOverride
import androidx.compose.material3.BasicAlertDialogOverrideScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ComponentOverrideApi
import androidx.compose.material3.LocalBasicAlertDialogOverride
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.asAwtTransferable
import androidx.compose.ui.platform.awtClipboard
import androidx.compose.ui.text.AnnotatedString
import com.rchdliang.copymanga_neo.multiplatform.platform.desktopMouseNavigation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun rememberTextClipboard(): TextClipboard {
    val clipboard = LocalWindowLayerInput.current?.clipboard ?: LocalClipboard.current
    return remember(clipboard) {
        clipboard as? TextClipboard ?: TextClipboard { clipboard.setClipEntry(ClipEntry(StringSelection(it.text))) }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
internal class WindowsTextClipboard(
    private val inherited: Clipboard,
    private val readText: suspend () -> Result<String?>,
    private val writeText: suspend (String?) -> Unit,
    private val sequence: () -> Int,
    private val hasText: () -> Boolean,
    private val warn: (String) -> Unit,
) : Clipboard by inherited, TextClipboard {
    private val lock = Mutex()
    // Compose removes cut text before calling setClipEntry. Keep it recoverable if Windows is busy.
    @Volatile private var recovery: Pair<Int, String>? = null

    private fun recoverableText(): String? = recovery?.takeIf { it.first == sequence() }?.second

    @Suppress("OVERRIDE_DEPRECATION") // Compose desktop queries AWT flavors when building the text context menu.
    override val nativeClipboard = object : java.awt.datatransfer.Clipboard("Windows") {
        override fun isDataFlavorAvailable(flavor: DataFlavor): Boolean =
            if (flavor == DataFlavor.stringFlavor) recoverableText() != null || hasText()
            else inherited.awtClipboard?.isDataFlavorAvailable(flavor) == true
    }

    override suspend fun getClipEntry(): ClipEntry? = lock.withLock {
        recoverableText()?.let { return@withLock ClipEntry(StringSelection(it)) }
        recovery = null
        readText().fold(
            onSuccess = { text -> text?.let { ClipEntry(StringSelection(it)) } ?: inherited.getClipEntry() },
            onFailure = { error ->
                if (error is CancellationException) throw error
                warn("无法读取系统剪贴板")
                null
            },
        )
    }

    // Explicit copy commands show their own error and keep their selection on failure.
    override suspend fun setText(text: AnnotatedString) = lock.withLock {
        writeText(text.text)
        recovery = null
    }

    override suspend fun setClipEntry(clipEntry: ClipEntry?) = lock.withLock {
        val transferable = clipEntry?.asAwtTransferable
        if (clipEntry != null && transferable?.isDataFlavorSupported(DataFlavor.stringFlavor) != true) {
            inherited.setClipEntry(clipEntry)
            recovery = null
            return@withLock
        }
        val text = transferable?.getTransferData(DataFlavor.stringFlavor) as? String
        try {
            writeText(text)
            recovery = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            recovery = text?.let { sequence() to it }
            warn(if (text == null) "无法清空系统剪贴板" else "系统剪贴板写入失败，文字可在本窗口粘贴恢复")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ComponentOverrideApi::class)
@Composable
internal fun ProvideWindowsWindowInput(clipboard: WindowsTextClipboard, content: @Composable () -> Unit) {
    val input = remember(clipboard) { WindowLayerInput(clipboard) { onBack -> desktopMouseNavigation(onBack) } }
    val original = LocalBasicAlertDialogOverride.current
    val dialogs = remember(original) { WindowsAlertDialogOverride(original) }
    CompositionLocalProvider(LocalWindowLayerInput provides input, LocalClipboard provides clipboard,
        LocalBasicAlertDialogOverride provides dialogs, content = content)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ComponentOverrideApi::class)
private class WindowsAlertDialogOverride(private val original: BasicAlertDialogOverride) : BasicAlertDialogOverride {
    @Composable
    override fun BasicAlertDialogOverrideScope.BasicAlertDialog() {
        CompositionLocalProvider(LocalBasicAlertDialogOverride provides original) {
            BasicAlertDialog(onDismissRequest, modifier.windowLayerBack {
                if (properties.dismissOnBackPress) onDismissRequest()
            }, properties) {
                CompositionLocalProvider(LocalBasicAlertDialogOverride provides this@WindowsAlertDialogOverride) {
                    WindowLayerClipboard(content)
                }
            }
        }
    }
}
