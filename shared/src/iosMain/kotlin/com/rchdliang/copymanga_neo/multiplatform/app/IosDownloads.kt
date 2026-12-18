@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.rchdliang.copymanga_neo.multiplatform.app

import com.rchdliang.copymanga_neo.data.logging.AppErrorLog
import com.rchdliang.copymanga_neo.domain.model.DownloadTaskStatus
import com.rchdliang.copymanga_neo.domain.text.displayText
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import platform.BackgroundTasks.*
import platform.Foundation.*
import platform.UIKit.*
import platform.darwin.dispatch_get_main_queue

/** Swift keeps references to iOS 26-only classes out of the Kotlin framework loaded on iOS 16. */
interface IosDownloadActivity {
    fun updateDownload(percent: Int, subtitle: String)
    fun finishDownload(success: Boolean)
}

/** App delegate and the single UIKit scene share one queue, even on a headless background launch. */
object IosDownloads {
    private const val RESUME = "com.rchdliang.copymanga-neo.downloads.resume"
    private const val IDS = "downloads.background.activeIds"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val creation = Mutex()
    private var core: PortableAppGraph? = null
    private var observer: Job? = null
    private var activity: IosDownloadActivity? = null
    private var processing: BGTask? = null
    private var continued = false
    private var shortTask = UIBackgroundTaskInvalid
    private var registered = false
    private var scheduled = false
    private var inBackground = false
    private var saved = emptySet<String>()
    private var current: IosDownloadState? = null
    private val notifications = IosDownloadNotifications(scope)
    private val allowed = MutableStateFlow(false)
    internal val executionAllowed = allowed.asStateFlow()

    fun install(activity: IosDownloadActivity) {
        if (this.activity != null) return
        this.activity = activity
        saved = NSUserDefaults.standardUserDefaults.stringArrayForKey(IDS)?.filterIsInstance<String>()?.toSet().orEmpty()
        registered = BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(RESUME, dispatch_get_main_queue()) {
            if (it != null) startProcessing(it)
        }
        val center = NSNotificationCenter.defaultCenter
        center.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) {
            if (current?.current != null && !continued && processing == null) beginShortTask()
        }
        center.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, NSOperationQueue.mainQueue) {
            inBackground = true
            if (current?.current != null) {
                schedule()
                if (!continued && processing == null) beginShortTask()
            }
            updateWindow()
        }
        center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) {
            inBackground = false
            endShortTask()
            finishProcessing(true)
            updateWindow()
            notifications.refresh()
        }
        inBackground = UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateBackground
        updateWindow()
    }

    internal suspend fun graph(): PortableAppGraph = creation.withLock {
        core?.let { return@withLock it }
        val graph = IosGraph.create(scope)
        core = graph
        observer = scope.launch {
            try {
                observe(graph)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                AppErrorLog.record("E", "IosDownloads", "下载队列恢复失败", error)
                finishProcessing(false)
                updateWindow()
            }
        }
        graph
    }

    private suspend fun observe(graph: PortableAppGraph) {
        val manager = graph.downloadManager
        val repositories = graph.repositories
        // No Compose first frame is guaranteed when BGTaskScheduler launches the process.
        manager.awaitRestoration()
        repositories.sessions.awaitReady()
        val settings = repositories.appSettings.settings.map { it.wifiOnlyDownloads }.distinctUntilChanged()
        val recover = saved
        if (recover.isNotEmpty() && !settings.first()) {
            val session = repositories.sessions.getReadingSessionSync()
            manager.downloadProgress.value.values.filter { it.canRecover(recover, session) }.forEach {
                manager.resumeDownload(it.taskKey, expectedTaskId = it.taskId, expectedPauseRevision = 0L).join()
            }
        }
        var userStarted = false
        combine(manager.downloadProgress, manager.activeTask, settings) { progress, active, wifiOnly ->
            IosDownloadState(progress.values, active?.taskId, wifiOnly, manager.tasks.value)
        }.combine(graph.metadataConverters, ::Pair).collect { (state, converter) ->
            val old = current
            current = state
            val ids = state.pending.mapTo(mutableSetOf()) { it.taskId }
            // Only a user-initiated foreground job can request continuous execution on iOS 26.
            if (!inBackground && ids.any { it !in saved }) userStarted = true
            if (saved != ids) {
                saved = ids
                NSUserDefaults.standardUserDefaults.setObject(ids.toList(), IDS)
            }
            notifications.update(state, converter)
            val item = state.current
            if (item == null) {
                userStarted = false
                val success = old?.pending?.all { state.results[it.taskId]?.status == DownloadTaskStatus.COMPLETED } == true
                if (old?.current != null) activity?.finishDownload(success)
                continued = false
                endShortTask()
                finishProcessing(success)
                if (scheduled || old == null) BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(RESUME)
                scheduled = false
                updateWindow()
            } else {
                if (continued || (userStarted && !inBackground && item.status != DownloadTaskStatus.WAITING_FOR_WIFI)) {
                    activity?.updateDownload(state.percent, converter.displayText("${item.name} · ${state.detail}"))
                }
                if (inBackground && processing == null && old?.current == null) schedule()
            }
        }
    }

    private fun updateWindow() {
        val open = !inBackground || shortTask != UIBackgroundTaskInvalid || continued || processing != null
        allowed.value = open
        notifications.setExecutionAllowed(open)
    }

    private fun beginShortTask() {
        if (shortTask != UIBackgroundTaskInvalid) return
        shortTask = UIApplication.sharedApplication.beginBackgroundTaskWithName("CopyManga downloads") {
            endShortTask()
            updateWindow()
        }
    }

    private fun endShortTask() {
        val id = shortTask
        shortTask = UIBackgroundTaskInvalid
        if (id != UIBackgroundTaskInvalid) UIApplication.sharedApplication.endBackgroundTask(id)
    }

    private fun schedule() {
        if (!registered || scheduled || saved.isEmpty()) return
        val request = BGProcessingTaskRequest(RESUME).apply { requiresNetworkConnectivity = true }
        scheduled = BGTaskScheduler.sharedScheduler.submitTaskRequest(request, error = null)
        if (!scheduled) AppErrorLog.record("W", "IosDownloads", "系统未接受后台下载请求，返回应用后继续")
    }

    private fun startProcessing(task: BGTask) {
        scheduled = false
        if (saved.isEmpty() || processing != null || continued) {
            task.setTaskCompletedWithSuccess(true)
            return
        }
        processing = task
        task.expirationHandler = {
            scope.launch {
                if (processing === task) {
                    schedule()
                    finishProcessing(false)
                    updateWindow()
                }
            }
        }
        inBackground = UIApplication.sharedApplication.applicationState != UIApplicationState.UIApplicationStateActive
        updateWindow()
        scope.launch {
            try {
                graph()
            } catch (error: Exception) {
                AppErrorLog.record("E", "IosDownloads", "后台下载初始化失败", error)
                finishProcessing(false)
                updateWindow()
            }
        }
    }

    private fun finishProcessing(success: Boolean) {
        val task = processing ?: return
        processing = null
        task.expirationHandler = null
        task.setTaskCompletedWithSuccess(success)
    }

    fun continuedStarted() {
        continued = true
        endShortTask()
        updateWindow()
    }

    fun continuedExpired() {
        // iOS uses the same callback for cancellation and expiration. Respect a possible user stop.
        continued = false
        saved = emptySet()
        NSUserDefaults.standardUserDefaults.removeObjectForKey(IDS)
        BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(RESUME)
        scheduled = false
        val manager = core?.downloadManager
        if (manager != null) current?.pending?.forEach { manager.pauseDownload(it.taskKey) }
        updateWindow()
    }

    internal fun detach() {
        observer?.cancel()
        observer = null
        core = null
        current = null
        activity?.finishDownload(false)
        continued = false
        endShortTask()
        finishProcessing(false)
        notifications.clearProgress()
        updateWindow()
    }
}
