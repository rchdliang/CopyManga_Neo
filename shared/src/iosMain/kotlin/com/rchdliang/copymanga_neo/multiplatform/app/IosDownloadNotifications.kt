package com.rchdliang.copymanga_neo.multiplatform.app

import com.rchdliang.copymanga_neo.domain.model.DownloadProgressInfo
import com.rchdliang.copymanga_neo.domain.model.DownloadTaskStatus.*
import com.rchdliang.copymanga_neo.domain.text.TraditionalChineseConverter
import com.rchdliang.copymanga_neo.domain.text.displayText
import kotlinx.coroutines.*
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationState
import platform.UserNotifications.*

/** Main queue only. Keep a single passive snapshot and a separate final result per book. */
internal class IosDownloadNotifications(private val scope: CoroutineScope) {
    private val center = UNUserNotificationCenter.currentNotificationCenter()
    private val progressId = "downloads.progress"
    private var requesting = false
    private var checked = false
    private var previous = emptyMap<String, DownloadProgressInfo>()
    private val deferred = mutableMapOf<String, DownloadProgressInfo>()
    private var latest: IosDownloadState? = null
    private var converter: TraditionalChineseConverter? = null
    private var lastUpdate = Double.NEGATIVE_INFINITY
    private var lastTask: String? = null
    private var suspended = false

    fun update(state: IosDownloadState, converter: TraditionalChineseConverter?) {
        if (this.converter !== converter) lastTask = null
        this.converter = converter
        latest = state
        state.pending.forEach { deferred.remove(it.taskId) }
        state.results.forEach { (id, item) ->
            if (previous[id]?.status != item.status) deferred[id] = item
        }
        previous = state.results
        refresh()
    }

    fun refresh() {
        val state = latest ?: return
        if (requesting) return
        if (!checked && (state.current != null || deferred.isNotEmpty()) &&
            UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive
        ) {
            // iOS remembers the decision. Keep even very short downloads until the first prompt closes.
            requesting = true
            center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { granted, error ->
                scope.launch {
                    checked = error == null
                    requesting = false
                    if (granted) refresh() else deferred.clear()
                }
            }
            return
        }
        val item = state.current
        if (item == null) clearProgress() else if (!suspended) {
            val now = NSProcessInfo.processInfo.systemUptime
            if (lastTask != item.taskId || now - lastUpdate >= 15.0) {
                lastTask = item.taskId
                lastUpdate = now
                post(progressId, "正在下载 · ${item.name}", state.detail, passive = true)
            }
        }
        deferred.values.forEach { result ->
            val title = when (result.status) {
                COMPLETED -> "下载完成"
                PAUSED_BY_RISK -> "下载已因风控暂停"
                else -> "下载失败"
            }
            post("downloads.result.${result.taskId}", title, "${result.name} · ${result.statusText}")
        }
        deferred.clear()
    }

    fun setExecutionAllowed(allowed: Boolean) {
        if (suspended == !allowed) return
        suspended = !allowed
        lastTask = null
        if (allowed) refresh()
        else if (latest?.current != null) {
            post(progressId, "下载等待继续", "等待系统调度，返回应用也可以继续", passive = true)
        }
    }

    fun clearProgress() {
        lastTask = null
        center.removePendingNotificationRequestsWithIdentifiers(listOf(progressId))
        center.removeDeliveredNotificationsWithIdentifiers(listOf(progressId))
    }

    private fun post(id: String, title: String, body: String, passive: Boolean = false) {
        val content = UNMutableNotificationContent().apply {
            setTitle(converter.displayText(title))
            setBody(converter.displayText(body))
            setThreadIdentifier("downloads")
            if (passive) setInterruptionLevel(UNNotificationInterruptionLevel.UNNotificationInterruptionLevelPassive)
            else setSound(UNNotificationSound.defaultSound)
        }
        center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(id, content, null), null)
    }
}
