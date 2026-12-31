package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.data.remote.portable.*
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.data.repository.portable.PortableShareLinkRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class PortableNetworkSettingsTest {
    @Test fun webDeviceIsStoredOnlyInNetworkSettingsAndReusedForDiscovery() = runTest {
        val storage = Storage()
        val repo = repository(storage, PortableNetworkState())
        repo.initialize().getOrThrow()
        val device = assertNotNull(repo.settings.value.webDeviceId)
        assertTrue(device.matches(Regex("[0123456789ABCDEFGHJKMNPQRSTVWXYZ]{20}")))
        assertEquals(setOf("network-settings.json"), storage.files.keys)
        val restored = repository(storage, PortableNetworkState())
        restored.initialize().getOrThrow()
        assertEquals(device, restored.settings.value.webDeviceId)
        val http = HttpClient(MockEngine { request ->
            assertEquals(device, request.headers["device"])
            respond("""{"code":200}""")
        })
        try {
            KtorNetworkDiagnostics({ http }, PortableRiskControlGate()) { false }
                .discovery(restored.settings.value.copy(requestMode = RequestMode.WEB))
        } finally { http.close() }
    }

    @Test fun editedWebIdentitySurvivesRestartAndRollbackWithoutChangingAppIdentity() = runTest {
        val storage = Storage()
        val custom = "ABCDEFGHJKMNPQRSTVWX"
        val repo = repository(storage, PortableNetworkState())
        repo.initialize().getOrThrow()
        val saved = repo.settings.value
        val initial = assertNotNull(saved.webDeviceId)
        repo.save(saved.copy(webDeviceId = custom)).getOrThrow()
        val restored = repository(storage, PortableNetworkState())
        restored.initialize().getOrThrow()
        assertEquals(custom, restored.settings.value.webDeviceId)
        assertEquals(saved.officialApp, restored.settings.value.officialApp)
        restored.rollback().getOrThrow()
        assertEquals(initial, restored.settings.value.webDeviceId)
    }

    @Test fun onlyPreviousDefaultWebHostMigratesWithLegacyProtocol() {
        val old = NetworkSettings(apiHost = "api.copy4000.com", version = "2026.10.16")
        assertEquals("api.copy5000.com", PortableNetworkValidation.normalize(old).apiHost)
        val custom = old.copy(apiHost = "custom.example", loginHost = "login.example")
        val migrated = PortableNetworkValidation.normalize(custom)
        assertEquals(custom.apiHost, migrated.apiHost)
        assertEquals(custom.loginHost, migrated.loginHost)
        assertEquals(old.apiHost, PortableNetworkValidation.normalize(old.copy(version = "2026.12.25")).apiHost)
    }

    @Test fun legacyAppVersionMigratesOnRestartAndRollbackAndIsPersisted() = runTest {
        val storage = Storage()
        fun settings(version: String, code: String) = """{"officialApp":{"version":"$version","versionCode":"$code","pseudoId":"saved-pseudo","umString":"saved-um"},"version":"custom-web","proxyMode":"DIRECT"}"""
        storage.files["network-settings.json"] = """{"current":${settings("3.1.1", "85")},"previous":${settings("3.0.9", "83")}}"""
        val state = PortableNetworkState()
        val repo = repository(storage, state)
        repo.initialize().getOrThrow()
        val app = state.snapshot.settings.officialApp
        assertEquals("3.1.2", app.version)
        assertEquals("86", app.versionCode)
        assertEquals("saved-pseudo", app.pseudoId)
        assertEquals("saved-um", app.umString)
        assertEquals("custom-web", state.snapshot.settings.version)
        assertEquals(ProxyMode.DIRECT, state.snapshot.settings.proxyMode)
        repo.rollback().getOrThrow()
        assertEquals(app, state.snapshot.settings.officialApp)
        val restored = PortableNetworkState()
        repository(storage, restored).initialize().getOrThrow()
        assertEquals(app, restored.snapshot.settings.officialApp)
        assertFalse(storage.files.getValue("network-settings.json").contains("3.0.9"))
    }

    @Test fun customAppVersionPairsSurviveNormalizationAndIdentityImport() {
        for ((version, code) in listOf("3.0.9" to "99", "custom" to "83", "3.1.0" to "99", "custom" to "84", "3.1.1" to "99", "custom" to "85", "3.1.2" to "86")) {
            val app = OfficialAppSettings(version = version, versionCode = code, pseudoId = "saved-pseudo")
            assertEquals(app, PortableNetworkValidation.normalize(NetworkSettings(officialApp = app)).officialApp)
            val imported = AppCredentialIdentity(version, code, app.pseudoId, app.umString,
                app.device, app.deviceInfo, app.buildTime)
            assertEquals(app, imported.applyTo(OfficialAppSettings()))
        }
    }

    @Test fun missingConfigurationForcesWebAcrossResetAndRollback() = runTest {
        val storage = Storage()
        val noConfig = object : PortableOfficialIdentity by identity { override val tapString = "" }
        val repo = PortableNetworkSettings(storage, PortableNetworkState(), noConfig, diagnostics, PortableRiskControlGate()) { _, commit -> commit() }
        repo.initialize().getOrThrow()
        assertEquals(RequestMode.WEB, repo.settings.value.requestMode)
        assertEquals(false, repo.appModeAvailable)
        assertEquals(true, repo.setRequestMode(RequestMode.OFFICIAL_APP).isFailure)
        repo.reset().getOrThrow()
        repo.rollback().getOrThrow()
        assertEquals(RequestMode.WEB, repo.settings.value.requestMode)
    }

    @Test fun switchingOnlyTheRequestModeKeepsOtherSettingsAndTheRollbackPoint() = runTest {
        val storage = Storage()
        val state = PortableNetworkState()
        val repo = repository(storage, state)
        repo.initialize().getOrThrow()
        repo.save(repo.settings.value.copy(proxyMode = ProxyMode.DIRECT, version = "custom")).getOrThrow()
        val before = repo.settings.value
        state.update { it.copy(webSession = PortableSession("web", "user:web"), appSession = PortableSession("app", "user:app")) }
        val original = state.snapshot
        repo.setRequestMode(RequestMode.WEB).getOrThrow()
        assertEquals(before.copy(requestMode = RequestMode.WEB), repo.settings.value)
        assertEquals(original.webSession, state.snapshot.webSession)
        assertEquals(original.appSession, state.snapshot.appSession)
        val switched = state.snapshot.generation
        assertEquals(original.generation + 1, switched)
        repo.setRequestMode(RequestMode.WEB).getOrThrow()
        assertEquals(switched, state.snapshot.generation)
        val restored = repository(storage, PortableNetworkState())
        restored.initialize().getOrThrow()
        assertEquals(repo.settings.value, restored.settings.value)
        assertEquals(before, restored.previousSettings().getOrThrow())
    }

    @Test fun themeLoadingSettingsPersistRollbackAndDoNotCancelExistingRequests() = runTest {
        val storage = Storage()
        val state = PortableNetworkState()
        val repo = repository(storage, state)
        repo.initialize().getOrThrow()
        val generation = state.snapshot.generation
        val activeRequest = Job()
        state.register(activeRequest, generation)
        try {
            repo.save(repo.settings.value.copy(comicLoadingMode = ComicLoadingMode.OFF,
                comicRefreshInterval = ComicRefreshInterval.NEVER, themeFetchConcurrency = 5, themeFetchIntervalMillis = 1200)).getOrThrow()
            assertEquals(generation, state.snapshot.generation)
            assertTrue(activeRequest.isActive)
            val restored = repository(storage, PortableNetworkState())
            restored.initialize().getOrThrow()
            assertEquals(5, restored.settings.value.themeFetchConcurrency)
            assertEquals(1200, restored.settings.value.themeFetchIntervalMillis)
            assertEquals(ComicLoadingMode.OFF, restored.settings.value.comicLoadingMode)
            assertEquals(ComicRefreshInterval.NEVER, restored.settings.value.comicRefreshInterval)
            repo.rollback().getOrThrow()
            assertEquals(3, repo.settings.value.themeFetchConcurrency)
            assertEquals(500, repo.settings.value.themeFetchIntervalMillis)
            assertEquals(generation, state.snapshot.generation)
            assertTrue(repo.save(repo.settings.value.copy(themeFetchConcurrency = 7)).isFailure)
            assertTrue(repo.save(repo.settings.value.copy(themeFetchIntervalMillis = -1)).isFailure)
            assertEquals(3, repo.settings.value.themeFetchConcurrency)
        } finally { state.unregister(activeRequest); activeRequest.cancel() }
    }
    private class Storage : DocumentStorage {
        val files = mutableMapOf<String, String>()
        var beforeWrite: (() -> Unit)? = null
        var afterWrite: (() -> Unit)? = null
        override suspend fun read(key: String) = files[key]
        override suspend fun write(key: String, value: String) {
            beforeWrite?.invoke()
            files[key] = value
            afterWrite?.invoke()
        }
        override suspend fun remove(key: String) { files.remove(key) }
    }
    private val identity = object : PortableOfficialIdentity {
        override fun resolve(settings: OfficialAppSettings) = settings.copy(
            pseudoId = settings.pseudoId.ifBlank { "0123456789abcdef" },
            umString = settings.umString.ifBlank { "0123456789abcdef0123456789abcdef" },
            device = settings.device.ifBlank { "test" }, deviceInfo = settings.deviceInfo.ifBlank { "test" },
            buildTime = settings.buildTime.ifBlank { "2025.05.22" })
        override val tapString = "a".repeat(32)
        override val loginDate = "2026-10-14"
        override fun dateHeader() = "2026.10.14"
    }
    private val diagnostics = object : NetworkDiagnostics {
        override suspend fun probe(settings: NetworkSettings) = emptyList<NetworkProbe>()
        override suspend fun discovery(settings: NetworkSettings) = error("not used")
        override fun officialReport(settings: NetworkSettings) = "test"
    }
    private fun repository(storage: Storage, state: PortableNetworkState) = PortableNetworkSettings(
        storage, state, identity, diagnostics, PortableRiskControlGate(), clearAppSession = { _, commit -> commit() })

    @Test fun discoveredShareHostSurvivesRestartWithoutNetworkOrGenerationChange() = runTest {
        val storage = Storage(); val state = PortableNetworkState(); val repo = repository(storage, state)
        repo.initialize().getOrThrow()
        repo.save(state.snapshot.settings.copy(proxyMode = ProxyMode.DIRECT)).getOrThrow()
        val generation = state.snapshot.generation
        val ongoing = Job()
        state.register(ongoing, generation)
        var requests = 0
        val http = HttpClient(MockEngine {
            requests++
            respond("""{"code":200,"results":{"share":["share.example"]}}""",
                headers = headersOf(HttpHeaders.ContentType, "application/json"))
        })
        val client = CopyMangaClient(http, state, proxy = PortableProxyPolicy { })
        try {
            val shares = PortableShareLinkRepository(client, repo::persistShareHosts)
            assertEquals("https://share.example", shares.baseUrl().getOrThrow())
            assertEquals(generation, state.snapshot.generation)
            assertTrue(ongoing.isActive)
            assertEquals("https://share.example", shares.baseUrl().getOrThrow())
            assertEquals(1, requests)
            val restored = PortableNetworkState(); val restoredRepo = repository(storage, restored)
            restoredRepo.initialize().getOrThrow()
            val offlineHttp = HttpClient(MockEngine { error("Offline discovery must not be requested") })
            val offline = CopyMangaClient(offlineHttp, restored, proxy = PortableProxyPolicy { })
            try {
                assertEquals("https://share.example",
                    PortableShareLinkRepository(offline, restoredRepo::persistShareHosts).baseUrl().getOrThrow())
                // Automatic discovery must not replace the user's previous-settings rollback point.
                restoredRepo.rollback().getOrThrow()
                assertEquals(ProxyMode.SYSTEM, restored.snapshot.settings.proxyMode)
                assertTrue(restored.snapshot.settings.shareHosts.isEmpty())
            } finally { offline.close(); offlineHttp.close() }
        } finally { state.unregister(ongoing); ongoing.cancel(); client.close(); http.close() }
    }

    @Test fun failedShareDiscoveryFallsBackButCanRetryOnNextShare() = runTest {
        val storage = Storage(); val state = PortableNetworkState(); val repo = repository(storage, state)
        repo.initialize().getOrThrow()
        var requests = 0
        val http = HttpClient(MockEngine {
            requests++
            respond(if (requests == 1) """{"code":200,"results":{"share":[]}}"""
                else """{"code":200,"results":{"share":["share.example"]}}""",
                headers = headersOf(HttpHeaders.ContentType, "application/json"))
        })
        val client = CopyMangaClient(http, state)
        try {
            val shares = PortableShareLinkRepository(client, repo::persistShareHosts)
            assertEquals("https://${state.snapshot.settings.wwwHost}", shares.baseUrl().getOrThrow())
            assertEquals("https://share.example", shares.baseUrl().getOrThrow())
            assertEquals(2, requests)
        } finally { client.close(); http.close() }
    }

    @Test fun shareDiscoveryRejectsConcurrentSessionChangeAndRestoresDisk() = runTest {
        val storage = Storage(); val state = PortableNetworkState(); val repo = repository(storage, state)
        repo.initialize().getOrThrow()
        val before = storage.files.getValue("network-settings.json")
        val generation = state.snapshot.generation
        storage.afterWrite = { storage.afterWrite = null; state.update { it.copy(webSession = PortableSession("new", "user:new")) } }
        assertFails { repo.persistShareHosts(listOf("share.example"), generation) }
        assertEquals(before, storage.files["network-settings.json"])
        assertTrue(state.snapshot.settings.shareHosts.isEmpty())
        assertEquals("new", state.snapshot.webSession.token)
    }

    @Test fun concurrentSessionChangeRollsBackSettingsFile() = runTest {
        val storage = Storage(); val state = PortableNetworkState(); val repo = repository(storage, state)
        repo.initialize().getOrThrow()
        val before = storage.files.getValue("network-settings.json")
        val previous = state.snapshot.settings
        storage.afterWrite = { storage.afterWrite = null; state.update { it.copy(webSession = PortableSession("new", "user:new")) } }
        assertTrue(repo.save(previous.copy(proxyMode = ProxyMode.DIRECT)).isFailure)
        assertEquals(before, storage.files["network-settings.json"])
        assertEquals(previous, state.snapshot.settings)
        assertEquals("new", state.snapshot.webSession.token)
    }
    @Test fun importedSettingsWriteRejectsGenerationChangeAndRestoresDisk() = runTest {
        val storage = Storage(); val state = PortableNetworkState(); val repo = repository(storage, state)
        repo.initialize().getOrThrow()
        val before = storage.files.getValue("network-settings.json")
        val generation = state.snapshot.generation
        storage.afterWrite = { storage.afterWrite = null; state.update { it.copy(webSession = PortableSession("new", "user:new")) } }
        assertFails { repo.persistImportedConfiguration(state.snapshot.settings.copy(proxyMode = ProxyMode.DIRECT), generation) }
        assertEquals(before, storage.files["network-settings.json"])
    }
    @Test fun preparedIdentityChangesRecoverAndFailedSettingsWritesKeepTheSession() = runTest {
        val storage = Storage()
        val state = PortableNetworkState()
        var clearCount = 0
        var prepared: String? = null
        val repo = PortableNetworkSettings(storage, state, identity, diagnostics, PortableRiskControlGate()) { _, commit ->
            prepared = storage.files.getValue("network-settings.json")
            clearCount++
            commit()
        }
        repo.initialize().getOrThrow()
        val session = PortableSession("token", "user:alice")
        state.update { it.copy(appSession = session) }
        val old = state.snapshot.settings
        val changed = old.copy(officialApp = old.officialApp.copy(device = "changed"))
        storage.beforeWrite = { error("disk full") }
        assertTrue(repo.save(changed).isFailure)
        assertEquals(0, clearCount)
        assertEquals(session, state.snapshot.appSession)
        storage.beforeWrite = null
        repo.save(changed).getOrThrow()
        assertEquals(1, clearCount)
        assertEquals(PortableSession(), state.snapshot.appSession)
        storage.files["network-settings.json"] = requireNotNull(prepared)
        repo.initialize().getOrThrow()
        assertEquals(2, clearCount)
        repo.initialize().getOrThrow()
        assertEquals(2, clearCount)
        assertEquals(changed, state.snapshot.settings)
    }

    @Test fun successfulSettingsSaveAndRollbackRemainDurable() = runTest {
        val storage = Storage(); val state = PortableNetworkState(); val repo = repository(storage, state)
        repo.initialize().getOrThrow()
        val before = state.snapshot.settings
        repo.save(before.copy(proxyMode = ProxyMode.DIRECT)).getOrThrow()
        assertEquals(ProxyMode.DIRECT, state.snapshot.settings.proxyMode)
        repo.rollback().getOrThrow()
        assertEquals(before, state.snapshot.settings)
        val restored = PortableNetworkState()
        repository(storage, restored).initialize().getOrThrow()
        assertEquals(before, restored.snapshot.settings)
    }
}
