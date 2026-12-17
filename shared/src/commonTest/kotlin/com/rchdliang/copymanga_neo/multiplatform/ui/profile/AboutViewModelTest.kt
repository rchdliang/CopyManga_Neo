package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import com.rchdliang.copymanga_neo.domain.model.AppRelease
import com.rchdliang.copymanga_neo.data.local.portable.DocumentStorage
import com.rchdliang.copymanga_neo.data.local.portable.PortableAppSettings
import com.rchdliang.copymanga_neo.domain.repository.AppInfoRepository
import com.rchdliang.copymanga_neo.domain.repository.PublicReleaseUnavailableException
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class AboutViewModelTest {
    @BeforeTest fun mainDispatcher() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun resetDispatcher() { Dispatchers.resetMain() }
    private class Documents : DocumentStorage {
        private val values = mutableMapOf<String, String>()
        override suspend fun read(key: String) = values[key]
        override suspend fun write(key: String, value: String) { values[key] = value }
        override suspend fun remove(key: String) { values.remove(key) }
    }

    private fun model(settings: PortableAppSettings = PortableAppSettings(Documents()), block: suspend () -> Result<AppRelease>) =
        AboutViewModel(object : AppInfoRepository {
        override suspend fun latestRelease() = block()
    }, settings)
    @Test fun newerReleaseOffersItsPage() {
        val release = AppRelease("v0.10.4", "0.10.4", "https://github.com/rchdliang/CopyManga_Neo/releases/tag/v0.10.4", 234, "修复问题\n优化阅读")
        val model = model { Result.success(release) }
        model.checkForUpdate(233)
        assertEquals(release, model.uiState.value.update)
        assertFalse(model.uiState.value.checking)
    }
    @Test fun automaticCheckPreservesNotesAndDoesNotRepeatAfterDismissal() {
        val release = AppRelease("v0.10.4", "0.10.4", "page", 234, "更新说明\n第二行")
        var calls = 0
        val model = model { calls++; Result.success(release) }
        model.checkAutomatically(233, enabled = true)
        assertEquals(release, model.uiState.value.update)
        model.dismissUpdate()
        model.checkAutomatically(233, enabled = true)
        assertNull(model.uiState.value.update)
        assertEquals(1, calls)
    }
    @Test fun inaccessiblePublicReleaseHasAnExplicitMessage() {
        val failure = PublicReleaseUnavailableException()
        val model = model { Result.failure(failure) }
        model.checkForUpdate(233)
        assertEquals(failure.message, model.uiState.value.message)
        assertNull(model.uiState.value.update)
        assertFalse(model.uiState.value.checking)
    }
    @Test fun ignoredBuildStaysHiddenAtStartupAndIsAvailableInManualChecks() = runTest {
        val documents = Documents()
        val release = AppRelease("v1.2.0", "1.2.0", "page", 234)
        val first = model(PortableAppSettings(documents)) { Result.success(release) }
        first.checkAutomatically(233, enabled = true)
        first.ignoreUpdate()
        assertNull(first.uiState.value.update)

        val settings = PortableAppSettings(documents)
        settings.initialize().getOrThrow()
        val reopened = model(settings) { Result.success(release) }
        reopened.checkAutomatically(233, enabled = true)
        assertNull(reopened.uiState.value.update)
        reopened.checkForUpdate(233)
        assertEquals(release, reopened.uiState.value.update)

        val next = release.copy(buildNumber = 235)
        val later = model(settings) { Result.success(next) }
        later.checkAutomatically(233, enabled = true)
        assertEquals(next, later.uiState.value.update)
    }
    @Test fun equalAndOlderReleaseBuildsDoNotOfferAnUpdate() {
        val model = model { Result.success(AppRelease("v0.10.3", "0.10.3", "page", 234)) }
        model.checkForUpdate(234)
        assertEquals("已是最新版本", model.uiState.value.message)
        assertNull(model.uiState.value.update)
        model.checkForUpdate(235)
        assertEquals("已是最新版本", model.uiState.value.message)
        assertNull(model.uiState.value.update)
    }
    @Test fun cancellationDoesNotLeaveCheckingStuck() {
        val model = model { throw CancellationException("network changed") }
        model.checkForUpdate(233)
        assertFalse(model.uiState.value.checking)
    }
}
