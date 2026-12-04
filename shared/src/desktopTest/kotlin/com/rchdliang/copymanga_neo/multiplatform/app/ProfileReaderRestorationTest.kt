package com.rchdliang.copymanga_neo.multiplatform.app

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.rchdliang.copymanga_neo.multiplatform.ui.components.*
import com.rchdliang.copymanga_neo.multiplatform.ui.profile.ProfileNavigationHost
import com.rchdliang.copymanga_neo.multiplatform.ui.profile.ProfilePage
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ProfileReaderRestorationTest {
    @Test fun readerBackRestoresProfileLibraryAcrossNavigationBreakpoint() = runTest(timeout = 45.seconds) {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val sceneJob = SupervisorJob(coroutineContext[Job])
        val owner = object : LifecycleOwner, ViewModelStoreOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
            override val viewModelStore = ViewModelStore()
        }
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        val back = UiBackDispatcher()
        val platform = object : UiPlatform {
            override val backDispatcher = back
            override suspend fun shareText(title: String, text: String) = error("unused")
            override fun formatDate(epochMilliseconds: Long) = ""
        }
        var registry = SaveableStateRegistry(null) { true }
        lateinit var navigation: NavHostNavigation
        lateinit var open: (ProfilePage) -> Unit
        var mountedProfilePages = 0
        var visiblePage: ProfilePage? = null
        var localPosition: MutableIntState? = null
        var scene: ImageComposeScene? = null
        fun openScene(width: Int, height: Int) = ImageComposeScene(width, height, Density(1f),
            coroutineContext = coroutineContext + sceneJob + StandardTestDispatcher(testScheduler)) {
            CompositionLocalProvider(LocalSaveableStateRegistry provides registry, LocalLifecycleOwner provides owner,
                LocalViewModelStoreOwner provides owner, LocalUiPlatform provides platform) {
                val nav = rememberSaveable(saver = NavHostNavigation.saver) {
                    NavHostNavigation(SavedNavigation(MainTab.PROFILE, emptyList()))
                }
                val tabs = rememberSaveableStateHolder()
                SideEffect { navigation = nav }
                AppRouteNavHost(nav, back, onRetainRoutes = { nav.retain(it) }) { route ->
                    if (route.destination == "main") {
                        MainNavigationShell(nav.tab, nav::select, false, null, 0, isPhone = false) {
                            MainTabContent(nav) { tab ->
                                tabs.SaveableStateProvider("tab:${tab.name}") {
                                    if (tab == MainTab.PROFILE) ProfileNavigationHost { page, navigate, _ ->
                                        DisposableEffect(Unit) {
                                            mountedProfilePages++
                                            onDispose { mountedProfilePages-- }
                                        }
                                        val position = rememberSaveable { mutableIntStateOf(0) }
                                        if (LocalRouteActive.current) SideEffect {
                                            visiblePage = page
                                            open = navigate
                                            localPosition = position
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        fun settle() {
            repeat(24) {
                advanceTimeBy(24); runCurrent()
                requireNotNull(scene).render(testScheduler.currentTime * 1_000_000L).close()
                runCurrent()
            }
        }
        try {
            scene = openScene(900, 600)
            settle()
            open(ProfilePage.LOCAL_LIBRARY)
            settle()
            assertEquals(ProfilePage.LOCAL_LIBRARY, visiblePage)
            requireNotNull(localPosition).intValue = 37
            navigation.open(AppRoute("reader", id = "library-reader", path = "book", chapter = "chapter"))
            settle()
            assertEquals(0, mountedProfilePages, "The outer reader has fully disposed its source tab")
            val saved = registry.performSave()
            scene.close()
            scene = null
            runCurrent()
            registry = SaveableStateRegistry(saved) { true }
            visiblePage = null
            localPosition = null
            scene = openScene(600, 900)
            settle()
            assertEquals("library-reader", navigation.stack().single().id)
            assertNull(visiblePage)
            assertTrue(back.dispatchBack())
            settle()
            assertTrue(navigation.stack().isEmpty())
            assertEquals(ProfilePage.LOCAL_LIBRARY, visiblePage)
            assertEquals(37, localPosition?.intValue)
            assertTrue(back.dispatchBack())
            settle()
            assertEquals(ProfilePage.MAIN, visiblePage)
        } finally {
            scene?.close()
            owner.lifecycle.currentState = Lifecycle.State.DESTROYED
            owner.viewModelStore.clear()
            sceneJob.cancel(); runCurrent()
            Dispatchers.resetMain()
        }
    }
}
