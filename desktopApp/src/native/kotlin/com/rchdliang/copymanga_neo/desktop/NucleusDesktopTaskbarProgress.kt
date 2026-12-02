package com.rchdliang.copymanga_neo.desktop

import com.rchdliang.copymanga_neo.domain.repository.ComicExportRepository
import com.rchdliang.copymanga_neo.domain.repository.DownloadRepository
import com.rchdliang.copymanga_neo.multiplatform.platform.DesktopTaskbarPresentation
import com.rchdliang.copymanga_neo.multiplatform.platform.desktopTaskbarPresentation
import dev.nucleusframework.application.NucleusWindow
import dev.nucleusframework.taskbarprogress.tao.TaoTaskbarProgress
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.awt.Taskbar
import java.util.concurrent.Executors

/** 复用传输进度规则，通过 Tao 窗口更新 Windows 任务栏或 macOS Dock。 */
internal class NucleusDesktopTaskbarProgress(
    applicationScope: CoroutineScope,
    window: NucleusWindow,
    downloads: DownloadRepository,
    exports: ComicExportRepository,
    visibility: Flow<Boolean>,
    onWarning: (String) -> Unit,
) : AutoCloseable {
    private val job = applicationScope.launch {
        suspend fun apply(presentation: DesktopTaskbarPresentation): Boolean {
            val target = window.unsafe.taoWindow ?: return false
            val value = presentation.percent / 100.0
            return withContext(taskbarWorker) {
                when (presentation.state) {
                    Taskbar.State.OFF -> TaoTaskbarProgress.hideProgress(target)
                    Taskbar.State.INDETERMINATE -> TaoTaskbarProgress.showIndeterminate(target)
                    Taskbar.State.ERROR -> TaoTaskbarProgress.showError(target, value)
                    Taskbar.State.PAUSED -> TaoTaskbarProgress.showPaused(target, value)
                    else -> TaoTaskbarProgress.showProgress(target, value)
                }
            }
        }
        try {
            val states = combine(downloads.getDownloadProgress(), exports.state, window.minimizedFlow, visibility) { progress, export, _, _ ->
                desktopTaskbarPresentation(progress.values.toList(), export)
            }
            collectTaskbarUpdates(states, ::apply, onWarning)
        } finally {
            withContext(NonCancellable) {
                try { apply(DesktopTaskbarPresentation(Taskbar.State.OFF)) }
                catch (_: Exception) { /* The window may already be closed. */ }
                catch (_: LinkageError) { /* No native progress to clear. */ }
            }
        }
    }
    override fun close() { job.cancel() }
}

private val taskbarWorker = Executors.newSingleThreadExecutor { task ->
    Thread(task, "copymanga-taskbar").apply { isDaemon = true }
}.asCoroutineDispatcher()

internal suspend fun collectTaskbarUpdates(
    states: Flow<DesktopTaskbarPresentation>,
    apply: suspend (DesktopTaskbarPresentation) -> Boolean,
    onWarning: (String) -> Unit,
) {
    var warned = false
    states.collectLatest { state ->
        var retryDelay = 1000L
        while (true) {
            val failure = try {
                if (apply(state)) null else "系统未接受进度更新"
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { error.message.orEmpty() }
            catch (error: LinkageError) { error.message.orEmpty() }
            if (failure == null) {
                warned = false
                return@collectLatest
            }
            if (!warned) onWarning("任务栏进度不可用：${failure}")
            warned = true
            delay(retryDelay)
            retryDelay = (retryDelay * 2).coerceAtMost(30_000)
        }
    }
}
