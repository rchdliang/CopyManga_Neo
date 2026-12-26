package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.domain.model.AppThemeMode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first

class PortableAppSettingsTest {
    @Test fun startupReadsSingleHapticsSwitchAndPreservesOtherPreferences() = runTest {
        val documents = Documents()
        val key = "app-settings.json"
        documents.values[key] = """{"format":"copymanga.document/app-settings.json","schemaVersion":2,"payload":{"app":{"themeMode":"DARK","hapticsEnabled":false}}}"""
        val settings = PortableAppSettings(documents)
        settings.initialize().getOrThrow()
        assertFalse(settings.settings.first().haptics.enabled)
        settings.setCommentsEnabled(false).getOrThrow()
        assertFalse(documents.values.getValue(key).contains("hapticsEnabled"))
        val restored = PortableAppSettings(documents)
        restored.initialize().getOrThrow()
        assertEquals(AppThemeMode.DARK, restored.settings.first().themeMode)
        assertFalse(restored.settings.first().haptics.enabled)
    }

    @Test fun startupStillRejectsUnknownSettingsWithoutRewriting() = runTest {
        val documents = Documents()
        val raw = """{"app":{"hapticsEnabled":true,"unknownSetting":false}}"""
        documents.values["app-settings.json"] = raw
        assertTrue(PortableAppSettings(documents).initialize().isFailure)
        assertEquals(raw, documents.values["app-settings.json"])
    }

    @Test fun commentsDefaultOnAndCanBeDisabledAcrossRestarts() = runTest {
        val documents = Documents()
        val settings = PortableAppSettings(documents)
        settings.initialize().getOrThrow()
        assertTrue(settings.settings.first().commentsEnabled)
        settings.setCommentsEnabled(false).getOrThrow()
        val restored = PortableAppSettings(documents)
        restored.initialize().getOrThrow()
        assertFalse(restored.settings.first().commentsEnabled)
    }

    @Test fun hapticsDefaultOnForLegacySettingsAndCanBeDisabledAcrossRestarts() = runTest {
        val documents = Documents()
        documents.values["app-settings.json"] = """{"app":{"themeMode":"DARK"}}"""
        val settings = PortableAppSettings(documents)
        settings.initialize().getOrThrow()
        val defaults = settings.settings.first().haptics
        assertTrue(defaults.enabled && defaults.boundary && !defaults.buttons)
        settings.setHaptics(defaults.copy(enabled = false, slider = false, buttons = true)).getOrThrow()

        val restored = PortableAppSettings(documents)
        restored.initialize().getOrThrow()
        assertEquals(defaults.copy(enabled = false, slider = false, buttons = true), restored.settings.first().haptics)
    }

    @Test fun predictiveBackDefaultsOnForLegacySettingsAndOffChoiceSurvivesRestart() = runTest {
        val documents = Documents()
        documents.values["app-settings.json"] = """{"app":{"themeMode":"DARK"}}"""
        val settings = PortableAppSettings(documents)
        settings.initialize().getOrThrow()
        assertTrue(settings.settings.first().predictiveBackEnabled)

        settings.setPredictiveBackEnabled(false).getOrThrow()
        val restored = PortableAppSettings(documents)
        restored.initialize().getOrThrow()
        assertFalse(restored.settings.first().predictiveBackEnabled)
        assertEquals(AppThemeMode.DARK, restored.settings.first().themeMode)
        restored.resetDefaults().getOrThrow()
        assertTrue(restored.settings.first().predictiveBackEnabled)
    }

    @Test fun comicFirstPageSettingInheritsUntilOverriddenAndCanReset() = runTest {
        val documents = Documents()
        documents.values["comic-reader-settings.json"] = """{"comics":{"legacy":{"pageScale":"FIT_WIDTH"}}}"""
        val settings = PortableReaderPreferences(documents)
        assertTrue(settings.initializeComic("legacy").getOrThrow().keepFirstPageSingle)
        settings.updateGlobal { it.copy(firstPageSingle = false) }.getOrThrow()
        assertFalse(settings.comicPreferences("legacy").first().keepFirstPageSingle)
        assertFalse(settings.initializeComic("new").getOrThrow().keepFirstPageSingle)
        settings.updateComic("new") { it.copy(pageScale = "FIT_HEIGHT") }.getOrThrow()
        settings.updateComic("legacy") { it.copy(firstPageSingle = true) }.getOrThrow()
        val restored = PortableReaderPreferences(documents)
        assertTrue(restored.comicPreferences("legacy").first().keepFirstPageSingle)
        assertFalse(restored.comicPreferences("new").first().keepFirstPageSingle)
        restored.resetComic("legacy").getOrThrow()
        assertFalse(restored.comicPreferences("legacy").first().keepFirstPageSingle)
        restored.resetGlobal().getOrThrow()
        assertTrue(restored.comicPreferences("new").first().keepFirstPageSingle)
    }

    @Test fun bookshelfSortSurvivesRestartAndFallsBackForMissingOrUnknownValues() = runTest {
        val documents = Documents()
        for (stored in listOf("{}", """{"favoritesOrdering":"unknown"}""")) {
            documents.values["app-settings.json"] = stored
            val loaded = PortableAppSettings(documents)
            assertEquals(com.rchdliang.copymanga_neo.domain.model.FavoritesSort.ADDED,
                loaded.getFavoritesSort(novel = false).getOrThrow())
            assertEquals(com.rchdliang.copymanga_neo.domain.model.FavoritesSort.ADDED,
                loaded.getFavoritesSort(novel = true).getOrThrow())
        }
        val key = "app-settings.json"
        val original = """{"format":"copymanga.document/app-settings.json","schemaVersion":1,"payload":{"favoritesOrdering":"-datetime_updated"}}"""
        documents.values[key] = original
        val theme = PortableAppSettings.readStartupThemeMode(documents)
        assertEquals(original, documents.values[key])
        val legacy = PortableAppSettings(documents)
        assertEquals(com.rchdliang.copymanga_neo.domain.model.FavoritesSort.UPDATED,
            legacy.getFavoritesSort(novel = false).getOrThrow())
        assertEquals(com.rchdliang.copymanga_neo.domain.model.FavoritesSort.UPDATED,
            legacy.getFavoritesSort(novel = true).getOrThrow())
        val migrated = documents.values.getValue(key)
        assertFalse("\"favoritesOrdering\"" in migrated)
        assertEquals(original, documents.values["$key.before-v2"])
        assertEquals(theme, PortableAppSettings.readStartupThemeMode(documents))
        val backup = readBackupDocument<AppPreferenceDocument>(key, original)
        assertEquals("-datetime_updated", backup.comicFavoritesOrdering)
        assertEquals("-datetime_updated", backup.novelFavoritesOrdering)
        assertEquals(backup, readBackupDocument<AppPreferenceDocument>(key, migrated))

        val settings = PortableAppSettings(documents)
        for (sort in com.rchdliang.copymanga_neo.domain.model.FavoritesSort.entries) {
            settings.setFavoritesSort(sort, novel = false).getOrThrow()
            assertEquals(sort, PortableAppSettings(documents).getFavoritesSort(novel = false).getOrThrow())
        }
        settings.setFavoritesSort(com.rchdliang.copymanga_neo.domain.model.FavoritesSort.READ, novel = false).getOrThrow()
        settings.setFavoritesSort(com.rchdliang.copymanga_neo.domain.model.FavoritesSort.UPDATED_ASC, novel = true).getOrThrow()
        val restored = PortableAppSettings(documents)
        assertEquals(com.rchdliang.copymanga_neo.domain.model.FavoritesSort.READ, restored.getFavoritesSort(novel = false).getOrThrow())
        assertEquals(com.rchdliang.copymanga_neo.domain.model.FavoritesSort.UPDATED_ASC, restored.getFavoritesSort(novel = true).getOrThrow())

        settings.resetDefaults().getOrThrow()
        assertEquals(com.rchdliang.copymanga_neo.domain.model.FavoritesSort.ADDED,
            PortableAppSettings(documents).getFavoritesSort(novel = false).getOrThrow())
        assertEquals(com.rchdliang.copymanga_neo.domain.model.FavoritesSort.ADDED,
            PortableAppSettings(documents).getFavoritesSort(novel = true).getOrThrow())
    }

    @Test fun bookshelfTabSurvivesRestartAndDefaultsToComicsForExistingSettings() = runTest {
        val documents = Documents()
        documents.values["app-settings.json"] = "{}"
        val settings = PortableAppSettings(documents)
        assertFalse(settings.getFavoritesNovelSelected().getOrThrow())
        settings.setFavoritesNovelSelected(true).getOrThrow()
        assertEquals(true, PortableAppSettings(documents).getFavoritesNovelSelected().getOrThrow())
        settings.setFavoritesNovelSelected(false).getOrThrow()
        assertFalse(PortableAppSettings(documents).getFavoritesNovelSelected().getOrThrow())
    }

    private class Documents : DocumentStorage {
        val values = mutableMapOf<String, String>()
        override suspend fun read(key: String) = values[key]
        override suspend fun write(key: String, value: String) { values[key] = value }
        override suspend fun remove(key: String) { values.remove(key) }
    }

    @Test fun startupThemeReadsSavedAndLegacySettingsWithoutWriting() = runTest {
        for (mode in AppThemeMode.entries) {
            val documents = Documents()
            PortableAppSettings(documents).setThemeMode(mode).getOrThrow()
            val saved = documents.values.toMap()
            assertEquals(mode, PortableAppSettings.readStartupThemeMode(documents))
            assertEquals(saved, documents.values)

            documents.values["app-settings.json"] = """{"app":{"themeMode":"${mode.name}"}}"""
            val legacy = documents.values.toMap()
            assertEquals(mode, PortableAppSettings.readStartupThemeMode(documents))
            assertEquals(legacy, documents.values)
        }
    }

    @Test fun startupThemeDefaultsToSystemWithoutCreatingSettings() = runTest {
        val documents = Documents()
        assertEquals(AppThemeMode.SYSTEM, PortableAppSettings.readStartupThemeMode(documents))
        assertEquals(emptyMap(), documents.values)
    }

    @Test fun initialLanguageDefaultIsPersistedOnlyOnce() = runTest {
        for ((language, enabled) in listOf("zh-Hans" to true, "zh-CN" to true, "en-US" to false, "zh-TW" to false)) {
            val documents = Documents()
            val settings = PortableAppSettings(documents)
            settings.initialize().getOrThrow()
            settings.initializeChineseDefault(language).getOrThrow()
            assertEquals(enabled, settings.settings.first().simplifyChinese)
            val restored = PortableAppSettings(documents)
            restored.initialize().getOrThrow()
            restored.initializeChineseDefault(if (enabled) "en-US" else "zh-CN").getOrThrow()
            assertEquals(enabled, restored.settings.first().simplifyChinese)
        }
    }

    @Test fun explicitUserChoiceOverridesSystemLanguageAcrossRestart() = runTest {
        val documents = Documents()
        val settings = PortableAppSettings(documents)
        settings.setSimplifyChinese(false).getOrThrow()
        val restored = PortableAppSettings(documents)
        restored.initialize().getOrThrow()
        restored.initializeChineseDefault("zh-CN").getOrThrow()
        assertFalse(restored.settings.first().simplifyChinese)
    }

    @Test fun legacySettingsKeepTheirStoredChoice() = runTest {
        val documents = Documents()
        documents.values["app-settings.json"] = """{"app":{"simplifyChinese":true}}"""
        val settings = PortableAppSettings(documents)
        settings.initialize().getOrThrow()
        settings.initializeChineseDefault("en-US").getOrThrow()
        assertEquals(true, settings.settings.first().simplifyChinese)
        assertTrue(settings.settings.first().simplifyNovelText)
    }

    @Test fun novelTextChoiceSurvivesTogglingSimplificationAndRestart() = runTest {
        val documents = Documents()
        val settings = PortableAppSettings(documents)
        settings.setSimplifyChinese(true).getOrThrow()
        settings.setSimplifyNovelText(false).getOrThrow()
        settings.setSimplifyChinese(false).getOrThrow()
        settings.setSimplifyChinese(true).getOrThrow()
        val restored = PortableAppSettings(documents)
        restored.initialize().getOrThrow()
        assertTrue(restored.settings.first().simplifyChinese)
        assertFalse(restored.settings.first().simplifyNovelText)
    }

    @Test fun freshAndMissingLayoutPreferencesMatchAndroidDefaults() = runTest {
        for (stored in listOf(null, "{}")) {
            val documents = Documents()
            if (stored != null) documents.values["app-settings.json"] = stored
            val settings = PortableAppSettings(documents)
            settings.initialize().getOrThrow()
            assertFalse(settings.getSearchCompactLayout(keywordSearch = true).getOrThrow())
            assertFalse(settings.getSearchCompactLayout(keywordSearch = false).getOrThrow())
        }
    }

    @Test fun explicitLayoutChoicesRemainIndependentAcrossRestart() = runTest {
        for (keywordSearch in listOf(true, false)) {
            val documents = Documents()
            val settings = PortableAppSettings(documents)
            settings.setSearchCompactLayout(keywordSearch, true).getOrThrow()
            val restored = PortableAppSettings(documents)
            restored.initialize().getOrThrow()
            assertEquals(true, restored.getSearchCompactLayout(keywordSearch).getOrThrow())
            assertEquals(false, restored.getSearchCompactLayout(!keywordSearch).getOrThrow())
            restored.setSearchCompactLayout(keywordSearch, false).getOrThrow()
            assertFalse(PortableAppSettings(documents).getSearchCompactLayout(keywordSearch).getOrThrow())
        }
    }

    @Test fun resetRestoresBothAndroidLayoutDefaultsDurably() = runTest {
        val documents = Documents()
        val settings = PortableAppSettings(documents)
        settings.setSearchCompactLayout(keywordSearch = true, compact = true).getOrThrow()
        settings.setSearchCompactLayout(keywordSearch = false, compact = true).getOrThrow()
        settings.resetDefaults().getOrThrow()
        val restored = PortableAppSettings(documents)
        restored.initialize().getOrThrow()
        assertFalse(restored.getSearchCompactLayout(keywordSearch = true).getOrThrow())
        assertFalse(restored.getSearchCompactLayout(keywordSearch = false).getOrThrow())
    }
}
