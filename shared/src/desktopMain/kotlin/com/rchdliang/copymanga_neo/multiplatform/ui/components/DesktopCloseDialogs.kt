package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun DesktopTransferCloseDialog(
    trayAvailable: Boolean,
    onContinue: () -> Unit,
    onStop: () -> Unit,
    onReturn: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onReturn,
        title = { Text("下载或导出仍在进行") },
        text = {
            Text(if (trayAvailable) "可以继续在系统托盘中运行，稍后通过托盘打开或退出应用。退出会停止传输，下载队列会保留。"
                else "系统托盘暂不可用，可以最小化窗口继续传输。退出会停止传输，下载队列会保留。")
        },
        confirmButton = {
            DialogActionRow(Modifier.fillMaxWidth()) {
                DialogActionButton(if (trayAvailable) "后台继续" else "最小化继续", onContinue)
                DialogActionButton("返回", onReturn, DialogActionRole.Dismiss)
                DialogActionButton("停止并退出", onStop, DialogActionRole.Destructive)
            }
        }
    )
}

@Composable
fun DesktopSaveFailureDialog(
    message: String,
    failedQuit: Boolean,
    onRetryExit: () -> Unit,
    onDiscardExit: () -> Unit,
    onReturn: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onReturn,
        title = { Text(if (failedQuit) "阅读记录未能保存" else "窗口保持打开") },
        text = { Text(message + if (failedQuit)
            "\n可以重新读取原文件并重试保存，或明确选择不保存退出。后者可能丢失本次尚未保存的阅读进度；不会删除原有书库文件。" else "") },
        confirmButton = {
            if (failedQuit) {
                DialogActionRow(Modifier.fillMaxWidth()) {
                    DialogActionButton("重试保存并退出", onRetryExit)
                    DialogActionButton("返回应用", onReturn, DialogActionRole.Dismiss)
                    DialogActionButton("不保存本次阅读进度并退出", onDiscardExit, DialogActionRole.Destructive)
                }
            } else DialogActionButton("返回应用", onReturn)
        }
    )
}
