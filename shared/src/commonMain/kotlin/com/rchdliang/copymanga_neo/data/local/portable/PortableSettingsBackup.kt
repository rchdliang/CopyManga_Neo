package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.domain.model.SettingsBackup
import com.rchdliang.copymanga_neo.domain.repository.AppSettingsRepository
import com.rchdliang.copymanga_neo.domain.repository.ReaderPreferencesRepository
import com.rchdliang.copymanga_neo.domain.repository.ReaderToolsRepository
import com.rchdliang.copymanga_neo.domain.repository.SettingsBackupRepository
import kotlinx.serialization.json.jsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class PortableSettingsBackup(
    private val settings: AppSettingsRepository,
    private val reader: ReaderPreferencesRepository,
    private val localReading: PortableLocalReading,
    private val tools: ReaderToolsRepository,
    private val userData: PortableUserDataBackup? = null,
    private val mutex: Mutex = Mutex(),
    override val scoped: com.rchdliang.copymanga_neo.domain.repository.ScopedBackupRepository
) : SettingsBackupRepository {

    override suspend fun exportUserData(): Result<String> = mutex.withLock {
        result {
            localReading.flush().fold({}, { throw it })
            requireNotNull(userData).export()
        }
    }
    override suspend fun importUserData(serialized: String): Result<Unit> = mutex.withLock {
        result { requireNotNull(userData).prepare(serialized) }
    }
    override suspend fun hasPendingUserDataRestore(): Boolean = userData?.isPending() == true
    override suspend fun cancelUserDataRestore(): Result<Unit> = mutex.withLock {
        result { requireNotNull(userData).cancel() }
    }

    override suspend fun exportSettings(): Result<String> = mutex.withLock {
        result { PortableBackupCodec.encode(snapshot()) }
    }

    override suspend fun importSettings(serialized: String): Result<Unit> = mutex.withLock {
        result {
            val incoming = PortableBackupCodec.decode(serialized)
            val previous = snapshot()
            val previousTools = PortableBackupCodec.tools(storageJson.parseToJsonElement(previous.readerTools).jsonObject)
            val incomingTools = PortableBackupCodec.tools(storageJson.parseToJsonElement(incoming.readerTools).jsonObject,
                previousTools.readingInfo, previousTools.avoidImageCutout)
            // Once a validated import starts, navigation cannot leave a half-written import.
            withContext(NonCancellable) {
                var comicChange: com.rchdliang.copymanga_neo.domain.model.ComicPreferencesChange? =
                    null
                try {
                    applyPreferences(incoming)
                    comicChange = reader.mergeComicPreferences(incoming.comicPreferences)
                        .fold({ it }, { throw it })
                    tools.updateSettings { incomingTools }.fold({}, { throw it })
                    // This atomic merge is last; no later persistence operation can fail.
                    localReading.merge(PortableBackupCodec.reading(storageJson.parseToJsonElement(incoming.localReading).jsonObject))
                        .fold({}, { throw it })
                } catch (error: Exception) {
                    val rollback = result {
                        applyPreferences(previous)
                        comicChange?.let {
                            reader.rollbackComicPreferences(it).fold({}, { throw it })
                        }
                        tools.updateSettings { previousTools }.fold({}, { throw it })
                    }
                    rollback.fold(
                        onSuccess = { throw IllegalStateException("导入失败，已恢复原设置", error) },
                        onFailure = {
                            throw IllegalStateException(
                                "导入未完成，请检查设置后重试",
                                error
                            )
                        }
                    )
                }
            }
        }
    }

    private suspend fun snapshot(): SettingsBackup {
        tools.awaitReady().fold({}, { throw it })
        localReading.flush().fold({}, { throw it })
        localReading.error.value?.let { error(it) }
        return SettingsBackup(
            settings.settings.first(), reader.globalPreferences.first(),
            settings.getHomeRankPreferences().fold({ it }, { throw it }),
            PortableBackupCodec.reading(localReading.snapshot.value).toString(),
            PortableBackupCodec.tools(tools.settings.value).toString(),
            reader.exportComicPreferences().fold({ it }, { throw it })
        )
    }

    private suspend fun applyPreferences(value: SettingsBackup) {
        settings.setThemeMode(value.settings.themeMode).fold({}, { throw it })
        settings.updateThemePalette { value.settings.themePalette }.fold({}, { throw it })
        settings.setPredictiveBackEnabled(value.settings.predictiveBackEnabled).fold({}, { throw it })
        settings.setSimplifyChinese(value.settings.simplifyChinese).fold({}, { throw it })
        settings.setSimplifyNovelText(value.settings.simplifyNovelText).fold({}, { throw it })
        settings.setWifiOnlyDownloads(value.settings.wifiOnlyDownloads).fold({}, { throw it })
        settings.setHaptics(value.settings.haptics).getOrThrow()
        settings.setBlurNovelIllustrationPreviews(value.settings.blurNovelIllustrationPreviews).fold({}, { throw it })
        settings.setComicImageConcurrency(value.settings.comicImageConcurrency).fold({}, { throw it })
        settings.setComicDownloadLimitKiB(value.settings.comicDownloadLimitKiB).fold({}, { throw it })
        settings.setHomeRankPreferences(value.homeRank).fold({}, { throw it })
        reader.updateGlobal { value.readerDefaults }.fold({}, { throw it })

    }

    private suspend fun <T> result(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Result.failure(error)
    }
}
