package com.rchdliang.copymanga_neo.multiplatform.ui.export

import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiLog
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.ComicExportFormat
import com.rchdliang.copymanga_neo.domain.model.ComicExportLocation
import com.rchdliang.copymanga_neo.domain.model.ComicExportOutput
import com.rchdliang.copymanga_neo.domain.model.ComicExportPlan
import com.rchdliang.copymanga_neo.domain.repository.ComicExportRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ComicExportUiState(
    val visible: Boolean = false, val preparing: Boolean = false,
    val plan: ComicExportPlan? = null, val format: ComicExportFormat = ComicExportFormat.ZIP,
    val error: String? = null, val pickLocation: Boolean = false, val retry: Boolean = false,
    val previousOutputs: List<ComicExportOutput> = emptyList(),
    val started: Boolean = false
)

class ComicExportViewModel(
    private val repository: ComicExportRepository,
    private val savedState: SavedStateHandle
) : ViewModel() {
    private val mutableUi = MutableStateFlow(ComicExportUiState())
    val uiState = mutableUi.asStateFlow()
    val progress = repository.state
    private var preparation: Job? = null
    private var destinationPicker: Job? = null
    private val handler = CoroutineExceptionHandler { _, error ->
        UiLog.e("ComicExport", "导出界面操作失败", error)
        mutableUi.update {
            it.copy(
                visible = true,
                preparing = false,
                error = error.message ?: "导出失败，请重试"
            )
        }
    }
    private val restoration = viewModelScope.launch(handler) {
        savedState.get<String>("export_draft")?.let { id ->
            mutableUi.value = ComicExportUiState(visible = true, preparing = true)
            repository.readDraft(id).fold(
                onSuccess = { draft ->
                    val format =
                        ComicExportFormat.entries.firstOrNull { it.name == savedState.get<String>("export_format") }
                            ?: ComicExportFormat.ZIP
                    if (draft != null) mutableUi.value = ComicExportUiState(
                        visible = true,
                        plan = draft.plan,
                        format = format,
                        previousOutputs = draft.outputs,
                        retry = savedState["export_retry"] ?: false,
                        pickLocation = savedState["export_picker_pending"] ?: false
                    ) else dismiss()
                },
                onFailure = { showFailure(it, "导出草稿读取失败") }
            )
        }
    }

    fun preparePlan(plan: ComicExportPlan) {
        if (plan.chapterCount == 0) return
        if (repository.state.value.running) {
            mutableUi.value = ComicExportUiState(
                visible = true,
                error = "已有导出任务正在执行，可在下载页查看进度"
            )
            return
        }
        preparation?.cancel()
        mutableUi.value = ComicExportUiState(visible = true, preparing = true)
        preparation = viewModelScope.launch(handler) {
            restoration.join()
            repository.saveDraft(plan).fold(
                onSuccess = { draftId ->
                    savedState["export_draft"] = draftId
                    savedState["export_retry"] = false
                    savedState["export_format"] = ComicExportFormat.ZIP.name
                    mutableUi.value = ComicExportUiState(visible = true, plan = plan)
                },
                onFailure = { showFailure(it, "导出草稿保存失败") }
            )
        }
    }

    fun setFormat(format: ComicExportFormat) {
        val state = mutableUi.value
        if (state.retry || state.preparing || state.pickLocation) return
        savedState["export_format"] = format.name
        mutableUi.update { it.copy(format = format) }
    }

    fun pickLocation() {
        if (destinationPicker?.isCompleted == false) return
        val state = mutableUi.value
        if (state.plan == null || state.preparing || state.pickLocation || progress.value.running) return
        savedState["export_picker_pending"] = true
        mutableUi.update { it.copy(pickLocation = true, error = null) }
    }

    /** Native picker continuations belong to the retained ViewModel, not the current composition. */
    fun launchDestinationPicker(platform: ComicExportPlatform) {
        if (destinationPicker?.isCompleted == false || !mutableUi.value.pickLocation) return
        destinationPicker = viewModelScope.launch(handler) {
            try {
                restoration.join()
                val state = mutableUi.value
                val plan = state.plan ?: return@launch
                if (!state.pickLocation) return@launch
                val location = repository.describeLocation(plan, state.format, state.previousOutputs)
                if (location == null) {
                    mutableUi.update { it.copy(error = "所有文件已经导出完成") }
                    return@launch
                }
                val destination = platform.pickDestination(location).getOrElse {
                    showFailure(it, "无法打开系统文件选择器")
                    return@launch
                } ?: return@launch

                savedState["export_picker_pending"] = false
                mutableUi.update { it.copy(pickLocation = false, preparing = true) }
                repository.start(plan, state.format, destination, location.directory, state.previousOutputs).fold(
                    onSuccess = {
                        savedState.remove<String>("export_draft")
                        mutableUi.value = ComicExportUiState(started = true)
                    },
                    onFailure = { showFailure(it, "导出启动失败") }
                )
            } finally {
                savedState["export_picker_pending"] = false
                mutableUi.update { it.copy(pickLocation = false, preparing = false) }
            }
        }
    }

    fun retry(taskId: String? = null) {
        preparation = viewModelScope.launch(handler) {
            restoration.join()
            repository.awaitRestoration().fold(
                onSuccess = {},
                onFailure = { showFailure(it, "导出任务恢复失败"); return@launch }
            )
            val state = repository.state.value
            if (state.running || (taskId != null && taskId != state.taskId)) {
                mutableUi.value = ComicExportUiState(
                    visible = true,
                    error = "导出任务已更新，请重新选择要导出的漫画"
                )
                return@launch
            }
            val plan = state.plan ?: return@launch
            repository.saveDraft(plan, state.outputs).fold(
                onSuccess = { draftId ->
                    savedState["export_draft"] = draftId
                    savedState["export_format"] = state.format.name
                    savedState["export_retry"] = true
                    mutableUi.value = ComicExportUiState(
                        visible = true,
                        plan = plan,
                        format = state.format,
                        retry = true,
                        previousOutputs = state.outputs
                    )
                },
                onFailure = { showFailure(it, "导出草稿保存失败") }
            )
        }
    }

    fun cancel() = repository.cancel()

    fun dismissProgress() {
        viewModelScope.launch(handler) {
            repository.dismiss()
                .fold(onSuccess = {}, onFailure = { showFailure(it, "导出记录关闭失败") })
        }
    }

    fun dismiss() {
        destinationPicker?.cancel()
        savedState["export_picker_pending"] = false
        preparation?.cancel()
        savedState.remove<String>("export_draft")
        mutableUi.value = ComicExportUiState()
    }

    private fun showFailure(error: Throwable, fallback: String) {
        if (error is CancellationException) throw error
        mutableUi.update {
            it.copy(
                visible = true,
                preparing = false,
                error = error.message ?: fallback
            )
        }
    }
}
