package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import java.awt.datatransfer.StringSelection

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun rememberTextClipboard(): TextClipboard {
    val clipboard = LocalClipboard.current
    return remember(clipboard) {
        TextClipboard { clipboard.setClipEntry(ClipEntry(StringSelection(it.text))) }
    }
}

/** Tao 的 Windows 窗口用 HWND 读取文本，再交给 Compose 的标准粘贴命令处理选区与光标。 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ProvideWindowsTextPaste(
    readText: suspend () -> Result<String?>,
    content: @Composable () -> Unit
) {
    val inherited = LocalClipboard.current
    val clipboard = remember(inherited, readText) {
        object : Clipboard by inherited {
            override suspend fun getClipEntry(): ClipEntry? {
                val text = readText().getOrNull() ?: return inherited.getClipEntry()
                return ClipEntry(StringSelection(text))
            }
        }
    }
    CompositionLocalProvider(LocalWindowTextPasteClipboard provides clipboard, content = content)
}
