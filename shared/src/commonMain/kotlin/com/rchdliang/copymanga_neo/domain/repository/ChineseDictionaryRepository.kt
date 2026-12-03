package com.rchdliang.copymanga_neo.domain.repository

import com.rchdliang.copymanga_neo.domain.text.TraditionalChineseConverter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest

data class DictionaryUpdate(val version: String, val updated: Boolean)

/** 本地读取不联网；安装缺失词典或主动更新时查询 OpenCC 最新稳定发布。 */
interface ChineseDictionaryRepository {
    val converter: StateFlow<TraditionalChineseConverter?>
    val version: StateFlow<String?>
    val isWorking: StateFlow<Boolean>
    suspend fun load(): Result<Unit>
    suspend fun install(): Result<Unit>
    suspend fun update(): Result<DictionaryUpdate>
}

/** 后台通知和文件选择器也能恢复已安装的词典，无需先打开阅读界面。 */
@OptIn(ExperimentalCoroutinesApi::class)
fun ChineseDictionaryRepository.enabledConverters(settings: AppSettingsRepository): Flow<TraditionalChineseConverter?> =
    settings.settings.map { it.simplifyChinese }.distinctUntilChanged().transformLatest { enabled ->
        if (enabled) {
            if (converter.value == null) load()
            emitAll(converter)
        } else emit(null)
    }
