package com.rchdliang.copymanga_neo.multiplatform.app

import android.content.Context
import android.os.Build
import coil3.disk.DiskCache
import com.rchdliang.copymanga_neo.data.download.portable.DownloadRuntime
import com.rchdliang.copymanga_neo.data.download.portable.androidDownloadServices
import com.rchdliang.copymanga_neo.data.local.portable.AppDocumentStorage
import com.rchdliang.copymanga_neo.data.storage.LocalDirectories
import com.rchdliang.copymanga_neo.data.remote.portable.*
import com.rchdliang.copymanga_neo.data.repository.portable.AndroidSecureCredentialStorage
import com.rchdliang.copymanga_neo.data.image.portable.AndroidReaderImageIo
import com.rchdliang.copymanga_neo.data.export.portable.AndroidComicExportIo
import kotlinx.coroutines.CoroutineScope
import okio.Path.Companion.toPath

/** Android 与其他平台使用同一个数据图；仅在这里提供系统能力。 */
suspend fun createAndroidAppGraph(
    context: Context, scope: CoroutineScope, downloadRuntime: DownloadRuntime,
    beforeExport: suspend () -> Unit, tapString: String, debug: Boolean,
    startupTrace: StartupTrace = StartupTrace.None,
    onAppSettingsReady: (com.rchdliang.copymanga_neo.domain.model.AppSettings) -> Unit = {}
): PortableAppGraph {
    startupTrace.mark("graph_start")
    val app = context.applicationContext
    val root = app.filesDir.resolve("shared-data")
    val documents = AppDocumentStorage(root.absolutePath)
    val folders = LocalDirectories.open(app.noBackupFilesDir.resolve("storage.properties"),
        root.resolve("content"), app.cacheDir.resolve("shared-images"),
        app.getExternalFilesDirs(null).filterNotNull())
    val cache = folders.storage(app.applicationInfo.dataDir)
    val credentials = AndroidSecureCredentialStorage(app)
    val warnings = reconcileAndroidBackup(root, app.noBackupFilesDir, documents, cache, credentials)
    val disk =
        DiskCache.Builder().directory((folders.imageDirectoryOrNull() ?: app.cacheDir.resolve("temporary-images")).path.toPath())
            .maxSizeBytes(256L * 1024 * 1024).build()
    return PortableAppGraph.create(
        PortableAppServices(
            dataDirectory = root.absolutePath, documents = documents, cache = cache, directories = folders,
            startupWarnings = warnings + folders.warnings,
        secureCredentials = credentials,
        deviceName = Build.ID, deviceModel = "${Build.MODEL}-${Build.DEVICE}",
        createHttpClient = { settings, timeout -> createAndroidHttpClient(settings, timeout) },
        proxyPolicy = androidProxyPolicy,
        downloadServices = { childScope, settings, client, _, networkSettings ->
            androidDownloadServices(
                app,
                childScope,
                settings,
                downloadRuntime,
                networkSettings,
                client
            )
        },
        comicExportIo = AndroidComicExportIo(app, folders.downloadDirectory),
        readerImageIo = AndroidReaderImageIo(app, disk),
        imageContext = app, imageDiskCache = disk, tapString = tapString, debugBuild = debug,
        beforeExport = beforeExport, startupTrace = startupTrace, onAppSettingsReady = onAppSettingsReady,
        webApiUserAgent = (System.getProperty("http.agent")?.takeIf { it.isNotBlank() }
            ?: "Dalvik/2.1.0 (Linux; U; Android)") + " com.copymanga.app"
    ), scope)
}
