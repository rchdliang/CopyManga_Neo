package com.rchdliang.copymanga_neo.multiplatform.ui.export

import androidx.compose.runtime.staticCompositionLocalOf
import com.rchdliang.copymanga_neo.domain.model.ComicExportLocation

/** The host owns the native document picker and any persistent access grant. */
interface ComicExportPlatform {
    /** A null successful result is user cancellation; failures must never look like saved exports. */
    suspend fun pickDestination(location: ComicExportLocation): Result<String?>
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
