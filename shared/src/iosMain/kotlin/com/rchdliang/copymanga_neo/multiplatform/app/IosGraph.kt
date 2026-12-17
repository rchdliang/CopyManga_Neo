package com.rchdliang.copymanga_neo.multiplatform.app

import coil3.PlatformContext
import coil3.disk.DiskCache
import com.rchdliang.copymanga_neo.data.download.portable.iosDownloadServices
import com.rchdliang.copymanga_neo.data.export.portable.FileComicExportIo
import com.rchdliang.copymanga_neo.data.image.portable.IosReaderImageIo
import com.rchdliang.copymanga_neo.data.storage.platformCacheStorage
import com.rchdliang.copymanga_neo.multiplatform.platform.*
import kotlinx.coroutines.CoroutineScope
import okio.Path.Companion.toPath
import platform.Foundation.*
import platform.UIKit.UIDevice

internal object IosGraph {
    fun applicationDirectory(): String {
        val support = NSFileManager.defaultManager.URLsForDirectory(NSApplicationSupportDirectory, NSUserDomainMask)
            .firstOrNull() as? NSURL ?: error("无法定位应用资料目录")
        return "${requireNotNull(support.path)}/CopyMangaNeo"
    }
    suspend fun create(scope: CoroutineScope): PortableAppGraph {
        val debugBuild = NSBundle.mainBundle.objectForInfoDictionaryKey("CopyMangaDebugBuild") == "YES"
        val root = applicationDirectory()
        val cacheDirectory = "$root/cache"
        val disk = DiskCache.Builder().directory("$cacheDirectory/images".toPath()).maxSizeBytes(256L * 1024 * 1024).build()
        val services = PortableAppServices(
            dataDirectory = root, cache = platformCacheStorage(cacheDirectory, root),
            secureCredentials = IosSecureCredentialStorage(), deviceName = UIDevice.currentDevice.systemName,
            deviceModel = UIDevice.currentDevice.model, createHttpClient = ::createIosHttpClient, proxyPolicy = iosProxyPolicy,
            downloadServices = { appScope, settings, client, probe, _ ->
                iosDownloadServices(appScope, IosDownloads.executionAllowed, settings, client, probe).let { AppDownloadServices(it.runtime, it.networkPolicy, it.clientProvider) }
            },
            comicExportIo = FileComicExportIo("$cacheDirectory/downloads"),
            readerImageIo = IosReaderImageIo("$root/image-exports", disk), imageContext = PlatformContext.INSTANCE,
            imageDiskCache = disk, tapString = iosTapString(debugBuild), debugBuild = debugBuild
        )
        return PortableAppGraph.create(services, scope)
    }
}
