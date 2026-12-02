package com.rchdliang.copymanga_neo.desktop

import com.rchdliang.copymanga_neo.multiplatform.platform.DesktopTransferNotice
import dev.nucleusframework.notification.windows.DismissalReason
import dev.nucleusframework.notification.windows.ToastNotificationListener
import dev.nucleusframework.notification.windows.WindowsNotificationCenter
import kotlinx.coroutines.delay
import java.util.UUID

/** Windows reports initialization separately from submission and can recover while the app is running. */
internal class WindowsTransferToastCenter(
    private val initialize: () -> Boolean = { WindowsNotificationCenter.initialize() },
    private val add: (ToastNotificationListener) -> Unit = WindowsNotificationCenter::addListener,
    private val remove: (ToastNotificationListener) -> Unit = WindowsNotificationCenter::removeListener,
    private val uninitialize: () -> Unit = WindowsNotificationCenter::uninitialize,
) {
    private val listeners = mutableSetOf<ToastNotificationListener>()

    @Synchronized fun attach(listener: ToastNotificationListener): Boolean {
        if (listener in listeners) return true
        if (listeners.isEmpty() && !initialize()) return false
        add(listener)
        listeners += listener
        return true
    }

    @Synchronized fun detach(listener: ToastNotificationListener) {
        if (!listeners.remove(listener)) return
        try { remove(listener) } finally { if (listeners.isEmpty()) uninitialize() }
    }
}

private val transferToastCenter = WindowsTransferToastCenter()

internal class WindowsTransferToasts(
    private val openDownloads: () -> Unit,
    private val warn: (String) -> Unit,
    private val center: WindowsTransferToastCenter = transferToastCenter,
    private val submit: (DesktopTransferNotice, String, String, (String?) -> Unit) -> Unit = { notice, tag, group, done ->
        WindowsNotificationCenter.showSimple(notice.title, notice.message, tag = tag, group = group, callback = done)
    },
) : ToastNotificationListener, AutoCloseable {
    private val groupId = UUID.randomUUID().toString().take(16)
    private var nextTag = 0L

    suspend fun send(notice: DesktopTransferNotice) {
        if (!center.attach(this)) {
            delay(500)
            check(center.attach(this)) { "Windows 通知服务尚未就绪" }
        }
        submit(notice, (++nextTag).toString(16), groupId) { error ->
            if (error != null) warn("系统通知不可用：$error")
        }
    }

    override fun onActivated(tag: String, group: String, arguments: String, userInputs: Map<String, String>) {
        if (group == groupId) openDownloads()
    }

    override fun onDismissed(tag: String, group: String, reason: DismissalReason) = Unit
    override fun onFailed(tag: String, group: String, errorCode: Int) {
        if (group == groupId) warn("系统通知显示失败（HRESULT ${errorCode.toUInt().toString(16)}）")
    }

    override fun close() = center.detach(this)
}
