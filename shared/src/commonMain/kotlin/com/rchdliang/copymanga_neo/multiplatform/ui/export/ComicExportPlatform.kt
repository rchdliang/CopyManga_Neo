package com.rchdliang.copymanga_neo.multiplatform.ui.export

import androidx.compose.runtime.staticCompositionLocalOf
import com.rchdliang.copymanga_neo.domain.model.ComicExportLocation
import com.rchdliang.copymanga_neo.domain.model.ComicExportState

/** The host owns the native document picker and any persistent access grant. */
interface ComicExportPlatform {
    /** A null successful result is user cancellation; failures must never look like saved exports. */
    suspend fun pickDestination(location: ComicExportLocation): Result<String?>
    /** 将导出目标位置格式化为可读目录名，供完成提示展示。 */
    fun displayLocation(destination: String, directory: Boolean): String =
        defaultExportDisplayLocation(destination, directory)
    /** 打开导出目标目录（单文件无目录授权的平台打开导出文件）。 */
    suspend fun openExportLocation(state: ComicExportState): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前平台暂不支持打开导出位置"))
    fun formatFileSize(bytes: Long): String {
        val units = listOf("B", "KB", "MB", "GB", "TB", "PB", "EB")
        var size = bytes.coerceAtLeast(0)
        var unit = 0
        while (size >= 1000 && unit < units.lastIndex) {
            size /= 1000
            unit++
        }
        return "$size ${units[unit]}"
    }
}

val LocalComicExportPlatform = staticCompositionLocalOf<ComicExportPlatform?> { null }

internal fun defaultExportDisplayLocation(destination: String, directory: Boolean): String {
    val cleaned = destination.trim().removePrefix("file://").trimEnd('/', '\\')
    if (cleaned.isBlank()) return ""
    val normalized = cleaned.replace('\\', '/')
    val target = if (directory) normalized else normalized.substringBeforeLast('/', normalized)
    val parts = target.split('/').filter(String::isNotBlank)
    return when {
        parts.size >= 2 -> "${parts[parts.size - 2]}/${parts.last()}"
        parts.size == 1 -> parts.first()
        else -> target
    }
}
