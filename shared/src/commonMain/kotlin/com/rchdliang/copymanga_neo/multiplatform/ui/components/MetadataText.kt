package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import com.rchdliang.copymanga_neo.domain.text.TraditionalChineseConverter
import com.rchdliang.copymanga_neo.domain.repository.ChineseDictionaryRepository
import com.rchdliang.copymanga_neo.domain.text.displayText
import com.rchdliang.copymanga_neo.multiplatform.app.LocalStartupTrace
import com.rchdliang.copymanga_neo.multiplatform.app.measure

private val LocalChineseConverter = compositionLocalOf<TraditionalChineseConverter?> { null }
internal val LocalNovelTextConverter = compositionLocalOf<TraditionalChineseConverter?> { null }

/** 仅用于元数据展示，禁止将结果写回模型或用于黑名单、请求参数和列表标识。 */
@Composable
fun metadataText(original: String): String {
    val converter = LocalChineseConverter.current
    return remember(original, converter) { converter.displayText(original) }
}

/** 开启时恢复本地词典；缺失时自动下载，关闭开关立即恢复原文。 */
@Composable
fun MetadataTextHost(
    enabled: Boolean,
    dictionary: ChineseDictionaryRepository,
    simplifyNovelText: Boolean = true,
    content: @Composable () -> Unit
) {
    val converter by dictionary.converter.collectAsState()
    val trace = LocalStartupTrace.current
    LaunchedEffect(enabled, dictionary) {
        if (enabled) {
            trace.measure("dictionary_install") { dictionary.install() }.onFailure { error ->
                UiLog.w("MetadataText", "本地繁转简词典不可用", error)
            }
        }
    }
    CompositionLocalProvider(
        LocalChineseConverter provides if (enabled) converter else null,
        LocalNovelTextConverter provides if (enabled && simplifyNovelText) converter else null,
        content = content
    )
}
