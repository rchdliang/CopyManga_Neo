package com.rchdliang.copymanga_neo.multiplatform.app

import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppSelectionMenu
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.LocalReaderCtrlWheelPinchSteps
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.constrainWidth
import androidx.lifecycle.*
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.savedstate.SavedState
import androidx.savedstate.read
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.repository.UserRepository
import com.rchdliang.copymanga_neo.multiplatform.ui.components.*
import com.rchdliang.copymanga_neo.multiplatform.ui.home.*
import com.rchdliang.copymanga_neo.multiplatform.ui.search.*
import com.rchdliang.copymanga_neo.multiplatform.ui.detail.*
import com.rchdliang.copymanga_neo.multiplatform.ui.explore.*
import com.rchdliang.copymanga_neo.multiplatform.ui.favorites.*
import com.rchdliang.copymanga_neo.multiplatform.ui.history.*
import com.rchdliang.copymanga_neo.multiplatform.ui.library.*
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.*
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.*
import com.rchdliang.copymanga_neo.multiplatform.ui.downloads.*
import com.rchdliang.copymanga_neo.multiplatform.ui.comments.*
import com.rchdliang.copymanga_neo.multiplatform.ui.export.*
import com.rchdliang.copymanga_neo.multiplatform.ui.profile.*
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Host-retained owner, not composition lifetime: rotation cannot clear reader/picker state. */
private class RouteModels(private val savedState: SavedStateHandle) : ViewModel() {
    private val stores = mutableMapOf<String, ViewModelStoreOwner>()
    private val handles = mutableMapOf<String, SavedStateHandle>()
    private fun owner(key: String) = stores.getOrPut(key) {
        object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
    }
    private fun handle(route: String, key: String, defaults: Map<String, Any?>): SavedStateHandle {
        val stateKey = "route:${route.length}:$route:${key.length}:$key"
        return handles.getOrPut(stateKey) {
            // The root handle comes from the host's real saved-state CreationExtras on Android.
            // Child providers are snapshotted into that handle, including system-picker continuation metadata.
            val restored: SavedState? = savedState[stateKey]
            val restoredValues = restored?.read { toMap() }.orEmpty()
            SavedStateHandle(defaults + restoredValues).also { handle ->
                savedState.setSavedStateProvider(stateKey) { handle.savedStateProvider().saveState() }
            }
        }
    }
    inline fun <reified T : ViewModel> get(
        route: String,
        key: String = T::class.simpleName.orEmpty(),
        defaults: Map<String, Any?> = emptyMap(),
        noinline factory: (SavedStateHandle) -> T
    ): T = ViewModelProvider.create(owner(route), viewModelFactory {
        initializer { factory(handle(route, key, defaults)) }
    })[key, T::class]

    fun homeComics(r: AppRepositories): HomeViewModel = get("tab:${MainTab.HOME.name}") {
        r.startupTrace.measureSync("home_model") {
            HomeViewModel(r.manga, r.discovery, r.risk, r.appSettings, autoStart = false,
                startupTrace = r.startupTrace, homeCache = r.homeCache)
        }
    }

    fun homeNovels(r: AppRepositories): HomeNovelViewModel = get("tab:${MainTab.HOME.name}") {
        r.startupTrace.measureSync("home_novel_model") {
            HomeNovelViewModel(r.novels, r.sessions, autoStart = false, startupTrace = r.startupTrace)
        }
    }

    fun downloads(r: AppRepositories): DownloadsViewModel = get("tab:${MainTab.DOWNLOADS.name}") {
        DownloadsViewModel(r.downloads, r.novels, r.sessions)
    }

    fun retain(keys: Set<String>) {
        (stores.keys - keys).forEach { route ->
            stores.remove(route)?.viewModelStore?.clear()
            val prefix = "route:${route.length}:$route:"
            handles.keys.filter { it.startsWith(prefix) }.forEach {
                handles.remove(it)
                savedState.clearSavedStateProvider(it)
                savedState.remove<SavedState>(it)
            }
        }
    }
    override fun onCleared() {
        stores.values.forEach { it.viewModelStore.clear() }
        stores.clear(); handles.clear()
    }
}

/** Original startup, session-expiry and avatar behavior, retained with the application's model store. */
internal class MainSessionModel(private val users: UserRepository, private val startupTrace: StartupTrace = StartupTrace.None) : ViewModel() {
    private val loggedIn = MutableStateFlow(users.isLoggedInSync())
    val isLoggedIn = loggedIn.asStateFlow()
    val avatar = users.getAvatar().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private var triedAutoLoginAfterExpiry = false
    private var started = false
    private var autoLoginJob: Job? = null
    private val errors = CoroutineExceptionHandler { _, error -> UiLog.e("MainSession", "会话刷新失败", error) }

    /** 缓存身份立即可用；网络刷新在首帧后启动，且不在 UI 线程构建/解析请求。 */
    fun start() {
        if (started) return
        started = true
        startupTrace.mark("session_refresh_start")
        viewModelScope.launch(errors) {
            users.isAuthCacheReady().first { it }
            users.sessionChanges().collectLatest {
                val current = users.isLoggedInSync()
                val previous = loggedIn.value
                loggedIn.value = current
                if (!current && previous && users.getAutoLoginSync() && !triedAutoLoginAfterExpiry) {
                    triedAutoLoginAfterExpiry = true
                    requestAutoLogin()
                } else if (current) {
                    withContext(Dispatchers.Default) {
                        startupTrace.mark("member_request_worker")
                        startupTrace.measure("member_refresh") { users.getMemberInfo() }
                    }
                    triedAutoLoginAfterExpiry = false
                }
            }
        }
        viewModelScope.launch(errors) {
            users.isAuthCacheReady().first { it }
            if (!users.isLoggedInSync() && users.getAutoLoginSync()) requestAutoLogin()
        }
    }

    /** 延后启动期间发生会话失效时，初始登录和失效补登只能启动同一个请求。 */
    private fun requestAutoLogin() {
        if (autoLoginJob?.isActive == true) return
        autoLoginJob = viewModelScope.launch(errors, start = CoroutineStart.LAZY) { autoLogin() }
        autoLoginJob?.start()
    }
    private suspend fun autoLogin() = withContext(Dispatchers.Default) {
        val generation = users.sessionVersionSync()
        val username = users.getSavedUsernameSync() ?: return@withContext
        val password = users.getSavedPasswordSync() ?: return@withContext
        if (!users.getAutoLoginSync() || users.sessionVersionSync() != generation) return@withContext
        users.login(username, password, expectedGeneration = generation).onSuccess { users.getMemberInfo() }
    }
}

@Composable
internal fun appHaptics(settings: HapticSettings): AppHaptics {
    val device = LocalHapticFeedback.current
    return remember(device, settings) { AppHaptics(device, settings) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CopyMangaApp(
    repositories: AppRepositories,
    platforms: AppPlatforms,
    viewModelStoreOwner: ViewModelStoreOwner? = LocalViewModelStoreOwner.current,
    openDownloads: Boolean = false,
    onDownloadsOpened: () -> Unit = {},
    externalLink: ExternalLink? = null,
    onExternalLinkConsumed: () -> Unit = {},
    retryExportId: String? = null,
    onExportRetryConsumed: () -> Unit = {},
    preloadHomeOnLaunch: Boolean = false,
    onFirstDestinationDrawn: () -> Unit = {}
) {
    val startupTrace = repositories.startupTrace
    startupTrace.mark("app_enter")
    var shellDrawn by remember(repositories) { mutableStateOf(false) }
    val locale = androidx.compose.ui.platform.LocalLocale.current
    LaunchedEffect(repositories, shellDrawn) {
        if (shellDrawn) {
            onFirstDestinationDrawn()
            repositories.startBackground()
            repositories.appSettings.initializeChineseDefault(locale.toLanguageTag())
                .onFailure { UiLog.w("Main", "系统语言默认设置初始化失败", it) }
        }
    }
    val owner = requireNotNull(viewModelStoreOwner) {
        "Provide a window/activity ViewModelStoreOwner and clear it only when that host finishes."
    }
    val models = ViewModelProvider.create(owner, viewModelFactory {
        initializer {
            val handle = if (this[SAVED_STATE_REGISTRY_OWNER_KEY] != null && this[VIEW_MODEL_STORE_OWNER_KEY] != null)
                createSavedStateHandle() else SavedStateHandle()
            RouteModels(handle)
        }
    })["copymanga:routes", RouteModels::class]
    val navigation = rememberSaveable(saver = NavHostNavigation.saver) {
        if (openDownloads) NavHostNavigation(SavedNavigation(MainTab.DOWNLOADS, emptyList()))
        else NavHostNavigation()
    }
    if (preloadHomeOnLaunch) {
        LaunchedEffect(repositories, models) {
            if (!openDownloads && navigation.tab == MainTab.HOME && navigation.stack().isEmpty()) {
                models.homeComics(repositories).start()
                models.homeNovels(repositories).start()
            }
        }
    }
    val stateHolder = rememberSaveableStateHolder()
    val permanentModelIds = remember { MainTab.entries.map { "tab:${it.name}" }.toSet() + "application" }
    val settingsFlow = remember(repositories.appSettings) {
        repositories.appSettings.settings.catch { error ->
            UiLog.e("Main", "应用设置读取失败", error)
            emit(AppSettings())
        }
    }
    val settings by settingsFlow.collectAsStateWithLifecycle(null)
    val preferences = settings ?: return
    startupTrace.mark("app_settings_observed")
    val finishComposition = startupTrace.begin("app_shell_compose")
    val dark = when (preferences.themeMode) { AppThemeMode.DARK -> true; AppThemeMode.LIGHT -> false; AppThemeMode.SYSTEM -> isSystemInDarkTheme() }
    val share = models.get("application") { startupTrace.measureSync("share_model") { ShareViewModel(repositories.shares) } }
    val session = models.get("application") { startupTrace.measureSync("session_model") { MainSessionModel(repositories.users, startupTrace) } }
    LaunchedEffect(session, shellDrawn) { if (shellDrawn) session.start() }
    val updateModel = models.get("application", "automatic-update") {
        AboutViewModel(repositories.appInfo, repositories.appSettings)
    }
    val updateState by updateModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(updateModel, shellDrawn) {
        if (shellDrawn) updateModel.checkAutomatically(platforms.buildInfo.versionCode, preferences.autoCheckUpdates)
    }
    val loggedIn by session.isLoggedIn.collectAsStateWithLifecycle()
    val avatar by session.avatar.collectAsStateWithLifecycle()
    val favorites = models.get("tab:FAVORITES") { startupTrace.measureSync("favorites_model") { FavoritesViewModel(repositories.manga, repositories.users, repositories.readingProgress, repositories.novelShelf, repositories.appSettings, repositories.localReading, repositories.sessions, repositories.shelfReading, autoStart = false) } }
    LaunchedEffect(favorites, shellDrawn) { if (shellDrawn) favorites.start() }
    val shelfUpdates by favorites.updatedCount.collectAsStateWithLifecycle()
    val exports = models.get("application", "export") { handle -> startupTrace.measureSync("export_model") { ComicExportViewModel(repositories.export, handle) } }
    val exportState by repositories.export.state.collectAsStateWithLifecycle()
    val downloads by repositories.downloads.getDownloadProgress().collectAsStateWithLifecycle()
    platforms.notifications?.let { DownloadNotificationPermission(downloads.isNotEmpty() || exportState.running, it) }
    LaunchedEffect(openDownloads, navigation.ready) {
        if (openDownloads && navigation.ready) { navigation.select(MainTab.DOWNLOADS); onDownloadsOpened() }
    }
    LaunchedEffect(externalLink, navigation.ready) {
        val link = externalLink ?: return@LaunchedEffect
        if (!navigation.ready) return@LaunchedEffect
        when (link) {
            is ExternalLink.Comic -> navigation.comic(link.path)
            is ExternalLink.Novel -> navigation.novel(link.path)
        }
        onExternalLinkConsumed()
    }
    LaunchedEffect(retryExportId) {
        retryExportId?.let { exports.retry(it); onExportRetryConsumed() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        repositories.risk.resumeIfExpired()
        repositories.retryCloudReadingSync()
    }
    val appImageLoader = remember(platforms.imageLoader) { startupTrace.measureSync("image_loader") { platforms.imageLoader(10) } }
    val haptics = appHaptics(preferences.haptics.copy(enabled = platforms.ui.supportsHaptics && preferences.haptics.enabled))
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner, LocalUiPlatform provides platforms.ui, LocalShareViewModel provides share,
        LocalAppImageLoader provides appImageLoader, LocalStartupTrace provides repositories.startupTrace,
        LocalAppModeAvailable provides repositories.network.appModeAvailable,
        LocalRiskControl provides repositories.risk,
        LocalCommentsEnabled provides preferences.commentsEnabled,
        LocalAppHaptics provides haptics, LocalHapticFeedback provides haptics,
        LocalPredictiveBackEnabled provides preferences.predictiveBackEnabled,
        LocalReaderCtrlWheelPinchSteps provides platforms.reader.ctrlWheelPinchStepsPerDoubling,
        LocalNovelReaderPlatform provides platforms.novel, LocalComicExportPlatform provides platforms.export) {
        MetadataTextHost(preferences.simplifyChinese, repositories.chineseDictionary, simplifyNovelText = preferences.simplifyNovelText) {
            CopyManga_NeoTheme(darkTheme = dark, palette = preferences.themePalette) {
                val colors = MaterialTheme.colorScheme
                SideEffect { repositories.startupTrace.palette("shell", colors.primary.value, colors.surface.value) }
                AppToastHost {
                    updateState.update?.let { release ->
                        AppUpdateDialog(
                            release, updateModel::dismissUpdate,
                            onIgnoreVersion = updateModel::ignoreUpdate, ignoringVersion = updateState.ignoringUpdate
                        )
                    }
                    val toast = LocalToastHost.current
                    val exportShareScope = rememberCoroutineScope()
                    LaunchedEffect(repositories.network) {
                        if (!repositories.network.appModeAvailable) toast.showToast("此版本仅支持 Web 模式，已使用 Web 连接")
                    }
                    LaunchedEffect(updateState.message) {
                        updateState.message?.let { toast.showToast(it); updateModel.clearMessage() }
                    }
                    LaunchedEffect(platforms.ui) {
                        platforms.ui.toastMessages.collect { toast.showToast(it) }
                    }
                    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
                    LaunchedEffect(repositories.webDav, lifecycle, shellDrawn) {
                        if (shellDrawn) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                            repositories.webDav.runWhileForeground()
                        }
                    }
                    LaunchedEffect(repositories.export, lifecycle) {
                        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                            repositories.export.messages.collect { rawMessage ->
                                val exportSnapshot = repositories.export.state.value
                                val canOpen = exportSnapshot.status == com.rchdliang.copymanga_neo.domain.model.ComicExportStatus.COMPLETED &&
                                    exportSnapshot.outputs.isNotEmpty()
                                if (canOpen) {
                                    val location = platforms.export.displayLocation(
                                        exportSnapshot.destination,
                                        exportSnapshot.directory
                                    )
                                    val displayMessage = if (location.isNotBlank()) "$rawMessage，位于 $location" else rawMessage
                                    toast.showSnackbar(displayMessage, "打开") {
                                        exportShareScope.launch {
                                            platforms.export.openExportLocation(exportSnapshot).onFailure { error ->
                                                if (error !is com.rchdliang.copymanga_neo.domain.model.UserActionCancelled) {
                                                    toast.showToast(error.message ?: "无法打开导出位置")
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    toast.showToast(rawMessage)
                                }
                            }
                        }
                    }
                    val presentation = models.get("application") { startupTrace.measureSync("presentation_model") { ComicPresentationViewModel(repositories.comicMetadata, repositories.blacklist) } }
                    val novelPreview = models.get("application") { startupTrace.measureSync("novel_preview_model") { NovelPreviewViewModel(repositories.novels, repositories.sessions, repositories.network, presentation.uiState) } }
                    ComicPresentationHost(presentation, novelPreview) {
                    BoxWithConstraints(Modifier.fillMaxSize().startupLayout(startupTrace, "root").startupDraw(startupTrace, "shell_draw")) {
                        val finishRoot = startupTrace.begin("root_subcompose")
                        val wide = maxWidth >= 840.dp
                        Box(Modifier.fillMaxSize().background(if (wide) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface)) {
                            val transitionState = rememberComicSharedTransitionState()
                            SharedTransitionLayout(Modifier.fillMaxSize()) {
                                val sharedScope = this
                                AppRouteNavHost(
                                    navigation = navigation,
                                    backDispatcher = platforms.ui.backDispatcher,
                                    onRetainRoutes = { retained ->
                                        navigation.retain(retained).forEach(stateHolder::removeState)
                                        models.retain(retained + permanentModelIds)
                                    }
                                ) { route ->
                                    ComicSharedTransitionProvider(sharedScope, this, transitionState) {
                                        if (route.destination == "main") {
                                            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { repositories.readingProgress.retryPending() }
                                            Box(Modifier.statusBarsPadding()) {
                                                MainNavigationShell(navigation.tab, navigation::select, loggedIn, avatar, shelfUpdates) {
                                                    MainTabContent(navigation) { tab ->
                                                        stateHolder.SaveableStateProvider("tab:${tab.name}") {
                                                            RouteContent(
                                                                AppRoute("tab", "tab:${tab.name}"),
                                                                navigation, repositories, platforms, models, favorites,
                                                                loggedIn = loggedIn, avatar = avatar
                                                            ) { if (!shellDrawn) shellDrawn = true }
                                                        }
                                                    }
                                                }
                                            }
                                        } else stateHolder.SaveableStateProvider(route.id) {
                                            RouteContent(
                                                route, navigation, repositories, platforms, models, favorites,
                                                loggedIn = loggedIn, avatar = avatar
                                            ) { if (!shellDrawn) shellDrawn = true }
                                        }
                                    }
                                }
                            }
                        }
                        finishRoot?.invoke()
                    }
                    }
                    ComicExportDialogs(exports)
                    if (platforms.buildInfo.debug) repositories.novelImagePositionDebug?.let { debug ->
                        val samples by debug.samples.collectAsStateWithLifecycle()
                        samples.firstOrNull()?.let { sample ->
                            key(sample.id) { NovelImagePositionDebugDialog(sample) { debug.dismiss(sample.id) } }
                        }
                    }
                }
            }
        }
    }
    finishComposition?.invoke()
}

@Composable
internal fun MainTabContent(
    navigation: NavHostNavigation,
    useRailTransition: Boolean = LocalRailTransition.current != null,
    content: @Composable (MainTab) -> Unit
) {
    val tab = navigation.tab
    val progress = navigation.homePreviewProgress
    val motion = navigation.homeBackMotion
    val state = remember(navigation) { SeekableTransitionState(tab) }
    val transition = rememberTransition(state, label = "main destination transition")
    LaunchedEffect(tab, progress, motion) {
        if (progress != null) state.seekTo(progress, MainTab.HOME) else {
            state.animateTo(tab)
            if (motion != null) navigation.finishTabMotion(motion)
        }
    }
    transition.AnimatedContent(transitionSpec = {
        if (useRailTransition && progress == null && motion == null) {
            (fadeIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing)) +
                scaleIn(initialScale = 0.96f, animationSpec = tween(210, delayMillis = 90, easing = LinearOutSlowInEasing))) togetherWith
                fadeOut(tween(90, easing = FastOutLinearInEasing))
        } else {
            val slideRight = when {
                motion != null && initialState == motion.source && targetState == MainTab.HOME -> motion.fromLeft
                motion != null && initialState == MainTab.HOME && targetState == motion.source -> !motion.fromLeft
                else -> targetState.ordinal < initialState.ordinal
            }
            val direction = if (slideRight) AnimatedContentTransitionScope.SlideDirection.Right
                else AnimatedContentTransitionScope.SlideDirection.Left
            (slideIntoContainer(direction, tween(300, easing = EaseInOut)) + fadeIn(tween(300, easing = EaseInOut))) togetherWith
                (slideOutOfContainer(direction, tween(300, easing = EaseInOut)) + fadeOut(tween(300, easing = EaseInOut)))
        }
    }) { rendered ->
        RouteLifecycleScope(active = rendered == tab) { content(rendered) }
    }
}

internal class RailTransition(
    val collapsed: Dp,
    val expanded: Dp,
    val expanding: Boolean,
    val availablePx: Int,
    val width: Dp
)

internal val LocalRailTransition = compositionLocalOf<RailTransition?> { null }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MainNavigationShell(
    current: MainTab, onSelect: (MainTab) -> Unit,
    loggedIn: Boolean, avatar: String?, updates: Int,
    bottomNavigationInsets: WindowInsets = NavigationBarDefaults.windowInsets,
    isPhone: Boolean = LocalUiPlatform.current?.isPhone() == true,
    railWindowInsets: WindowInsets = WindowInsets.safeDrawing,
    content: @Composable () -> Unit
) {
    val trace = LocalStartupTrace.current
    val finish = trace.begin("navigation_shell_compose")
    BoxWithConstraints(Modifier.fillMaxSize().startupLayout(trace, "navigation_shell")) {
        val finishSubcompose = trace.begin("navigation_shell_subcompose")
        val expanded = maxWidth >= 840.dp
        val landscapePhone = isPhone && maxWidth > maxHeight
        val bottomInsetReduction = LocalUiPlatform.current?.bottomNavigationBarInsetReduction ?: 0.dp
        val navigationBarInsets = if (bottomInsetReduction > 0.dp) {
            bottomNavigationInsets.exclude(WindowInsets(bottom = bottomInsetReduction))
        } else {
            bottomNavigationInsets
        }
        val rail = if (expanded) rememberWideNavigationRailState(WideNavigationRailValue.Collapsed) else null
        val transition = if (rail != null) {
            val collapsedWidth = if (landscapePhone) 80.dp else 96.dp
            val expandedWidth = 220.dp
            val expanding = rail.targetValue == WideNavigationRailValue.Expanded
            val progress by animateFloatAsState(
                if (expanding) 1f else 0f,
                animationSpec = tween(280), label = "navigation rail width"
            )
            val startPadding = railWindowInsets.asPaddingValues()
                .calculateStartPadding(androidx.compose.ui.platform.LocalLayoutDirection.current)
            val availablePx = constraints.maxWidth - with(LocalDensity.current) { startPadding.roundToPx() }
            RailTransition(collapsedWidth, expandedWidth, expanding, availablePx, lerp(collapsedWidth, expandedWidth, progress))
        } else null
        // A tab's saveable keys must keep the same composition position on both sides of the breakpoint.
        Row(Modifier.fillMaxSize()) {
            if (rail != null && transition != null) {
                MainNavigationRail(current, onSelect, loggedIn, avatar, updates, landscapePhone, railWindowInsets, rail, transition)
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                val contentInsets = if (expanded) Modifier
                    else Modifier.consumeWindowInsets(bottomNavigationInsets.only(WindowInsetsSides.Bottom))
                Box(
                    Modifier.weight(1f).fillMaxWidth().then(contentInsets)
                        .clip(if (expanded) MaterialTheme.shapes.large else MaterialTheme.shapes.extraSmall)
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    CompositionLocalProvider(LocalRailTransition provides transition) { content() }
                }
                if (!expanded) {
                    NavigationBar(windowInsets = navigationBarInsets, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        MainTab.entries.forEach { tab ->
                            NavigationBarItem(selected = current == tab, onClick = { onSelect(tab) },
                                icon = { TabIcon(tab, current == tab, updates) }, label = { Text(tab.title) })
                        }
                    }
                }
            }
        }
        finishSubcompose?.invoke()
    }
    finish?.invoke()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MainNavigationRail(
    current: MainTab, onSelect: (MainTab) -> Unit,
    loggedIn: Boolean, avatar: String?, updates: Int,
    landscapePhone: Boolean, windowInsets: WindowInsets,
    rail: WideNavigationRailState, transition: RailTransition
) {
    val scope = rememberCoroutineScope()
    // 在系统安全区以内测量，祖先已避让的状态栏不会再次扣减可用高度。
    BoxWithConstraints(
        Modifier.background(MaterialTheme.colorScheme.surfaceContainer)
            .windowInsetsPadding(windowInsets.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
    ) {
        val canExpand = maxHeight >= 480.dp
        LaunchedEffect(canExpand) { if (!canExpand) rail.collapse() }
        val density = LocalDensity.current
        val labelHeight = with(density) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
        val itemHeight = maxOf(80.dp, 48.dp + labelHeight)
        // 正常高度保留展开按钮和标准留白；紧凑高度只保留导航与最小边距。
        val reservedHeight = if (canExpand) 160.dp else 16.dp
        val visibleCount = with(density) {
            navigationRailVisibleCount(MainTab.entries.size,
                (maxHeight - reservedHeight).roundToPx(), itemHeight.roundToPx())
        }
        val visibleTabs = MainTab.entries.take(visibleCount)
        val overflowTabs = MainTab.entries.drop(visibleCount)
        var overflowOpen by remember(overflowTabs) { mutableStateOf(false) }
        val railExpanded = transition.expanding
        val railModifier = Modifier.width(transition.width)
        // 宽导航项按 96 dp 排列图标、文字和指示器，在手机 80 dp 的触区内居中显示。
        val itemModifier = if (landscapePhone) {
            Modifier.clipToBounds().layout { measurable, constraints ->
                val item = measurable.measure(constraints.copy(maxWidth = maxOf(constraints.maxWidth, 96.dp.roundToPx())))
                val visibleWidth = constraints.constrainWidth(item.width)
                layout(visibleWidth, item.height) {
                    item.placeRelative((visibleWidth - item.width) / 2, 0)
                }
            }
        } else Modifier
        WideNavigationRail(
            state = rail,
            modifier = railModifier,
            windowInsets = WindowInsets(0, 0, 0, 0),
            colors = WideNavigationRailColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modalContainerColor = WideNavigationRailDefaults.colors().modalContainerColor,
                modalScrimColor = WideNavigationRailDefaults.colors().modalScrimColor,
                modalContentColor = WideNavigationRailDefaults.colors().modalContentColor
            ),
            contentPadding = if (canExpand) PaddingValues(top = 14.dp, bottom = 36.dp) else PaddingValues(vertical = 8.dp),
            header = if (canExpand) {
                {
                    Column(Modifier.padding(start = if (landscapePhone && !railExpanded) 16.dp else 24.dp)) {
                        IconButton(
                            modifier = Modifier.semantics { stateDescription = if (railExpanded) "已展开" else "已折叠" },
                            onClick = { scope.launch { if (railExpanded) rail.collapse() else rail.expand() } }
                        ) { Icon(if (railExpanded) Icons.AutoMirrored.Filled.MenuOpen else Icons.Filled.Menu,
                            if (railExpanded) "折叠侧栏" else "展开侧栏") }
                    }
                }
            } else null
        ) {
            visibleTabs.forEach { tab ->
                key(tab) {
                    WideNavigationRailItem(railExpanded = railExpanded,
                        modifier = itemModifier,
                        selected = current == tab, onClick = { onSelect(tab) },
                        icon = { TabIcon(tab, current == tab, updates) },
                        label = { Text(tab.title, color = if (current == tab)
                            MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) })
                }
            }
            if (overflowTabs.isNotEmpty()) Box {
                WideNavigationRailItem(
                    railExpanded = railExpanded,
                    modifier = itemModifier,
                    selected = current in overflowTabs,
                    onClick = { overflowOpen = true },
                    icon = {
                        BadgedBox(badge = {
                            if (MainTab.FAVORITES in overflowTabs && updates > 0) Badge {
                                Text(updates.toString(), color = MaterialTheme.colorScheme.onError)
                            }
                        }) { Icon(Icons.Filled.MoreVert, "更多导航") }
                    },
                    label = { Text("更多", color = if (current in overflowTabs)
                        MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) }
                )
                AppSelectionMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false },
                    choices = overflowTabs, selected = current, label = { it.title },
                    itemModifier = { tab -> Modifier.semantics {
                        role = Role.Tab
                        if (tab == current) stateDescription = "当前页面"
                    } },
                    icon = { tab, selected -> TabIcon(tab, selected, updates) }, onSelect = onSelect
                )
            }
        }
    }
}

@Composable
private fun TabIcon(tab: MainTab, selected: Boolean, updates: Int) {
    val icon: ImageVector = when (tab) {
        MainTab.HOME -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
        MainTab.DOWNLOADS -> if (selected) Icons.Filled.Download else Icons.Outlined.Download
        MainTab.FAVORITES -> if (selected) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder
        MainTab.PROFILE -> if (selected) Icons.Filled.AccountBox else Icons.Outlined.AccountBox
    }
    val showBadge = tab == MainTab.FAVORITES && updates > 0
    BadgedBox(badge = {
        if (showBadge) Badge(containerColor = MaterialTheme.colorScheme.error) {
            Text(if (updates > 99) "99+" else updates.toString(), color = MaterialTheme.colorScheme.onError)
        }
    }, modifier = Modifier.semantics { if (showBadge) stateDescription = "$updates 部作品有新内容" }) {
        Icon(icon, tab.title)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RouteContent(
    route: AppRoute,
    nav: AppNavigation,
    r: AppRepositories,
    p: AppPlatforms,
    models: RouteModels,
    favorites: FavoritesViewModel,
    loggedIn: Boolean = false,
    avatar: String? = null,
    onDrawn: () -> Unit
) {
    // 导航容器空帧不算主页就绪；目的页面真正绘制后才启动非首屏预热。
    Box(Modifier.fillMaxSize().drawWithContent { drawContent(); onDrawn() }) {
        val coverMenu: BookCoverMenu = { title, source, refresh, dismiss ->
            ReaderImageActionDialog(title, source, refresh, dismiss,
                models.get(route.id, "cover-image-actions") { ReaderImageActionsViewModel(r.images, it) }, p.reader)
        }
        CompositionLocalProvider(LocalBookCoverMenu provides coverMenu) {
            RouteDestination(route, nav, r, p, models, favorites, loggedIn = loggedIn, avatar = avatar)
        }
    }
}

internal fun AppNavigation.openTopic(topic: ComicTopic) = open(AppRoute("explore", arguments = buildMap {
    put("section", "topics")
    put("topic", topic.pathWord)
    put("topicTitle", topic.title)
    topic.cover?.let { put("topicCover", it) }
    topic.brief?.let { put("topicBrief", it) }
}))

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RouteDestination(
    route: AppRoute,
    nav: AppNavigation,
    r: AppRepositories,
    p: AppPlatforms,
    models: RouteModels,
    favorites: FavoritesViewModel,
    loggedIn: Boolean = false,
    avatar: String? = null
) {
    val profile = { nav.select(MainTab.PROFILE) }
    val toast = LocalToastHost.current
    val back = { nav.back(); Unit }
    fun comments(key: String) = models.get(route.id, "comments:$key") { CommentsViewModel(r.comments, r.users, r.manga) }
    fun export() = models.get(route.id, "export") { ComicExportViewModel(r.export, it) }
    fun novelReaderModel(target: AppRoute, entry: NovelEntry.Reader, seed: NovelReaderSeed? = null) = models.get(target.id) { handle ->
        NovelReaderViewModel(entry, r.novels, r.localReading, r.readingProgress, r.network, r.sessions,
            r.downloads, r.novelPreferences, r.annotations, r.shelfReading, handle, seed)
    }
    when (route.destination) {
        "export-chapters" -> ComicExportSelectionScreen(
            viewModel = models.get(route.id, defaults = route.arguments) { ComicExportSelectionViewModel(r.export, it) },
            exportViewModel = export(), onBack = back)
        "detail" -> DetailScreen(route.path,
            models.get(route.id) { DetailViewModel(r.manga, r.users, r.downloads, r.blacklist, r.readingProgress, r.localReading) { path, added ->
                favorites.onMembershipChanged(FavoritesKind.COMIC, path, added)
            } },
            commentsDialog = { target, title, allowed, dismiss, login -> CommentsDialog(target, title, dismiss, allowed, login, route.path, comments(target.toString())) },
            onChapterClick = { chapter, path, name, group -> nav.reader(path, chapter, name, group) }, onNavigateBack = back, onNavigateToProfile = profile,
            onNavigateToFavorites = { path -> favorites.focusBook(FavoritesKind.COMIC, path); nav.select(MainTab.FAVORITES) },
            onStartChapterClick = { chapter, path, name, group, page -> nav.reader(path, chapter, name, group, page = page) },
            onThemeClick = { theme -> nav.open(AppRoute("search", arguments = mapOf(
                "themePathWord" to theme.pathWord.orEmpty(), "themeName" to theme.name))) },
            onAuthorClick = { author -> nav.open(AppRoute("search", arguments = mapOf("query" to author.name, "queryType" to QueryType.AUTHOR.value))) },
            onOriginalWorkClick = { work ->
                work.pathWord?.takeIf(String::isNotBlank)?.let { path ->
                    nav.open(AppRoute("original", arguments = mapOf("originalPath" to path, "originalName" to work.name)))
                }
            })
        "original" -> OriginalWorkScreen(
            models.get(route.id, defaults = route.arguments) { OriginalWorkViewModel(r.discovery, r.network, r.appSettings, it) },
            onComic = nav::comic, onBack = back)
        "search" -> SearchScreen(onComicClick = nav::comic, onNavigateBack = back,
            onNavigateToExplore = { theme, top -> nav.open(AppRoute("explore", arguments = buildMap {
                put("section", "filter"); theme?.let { put("theme", it) }; top?.let { put("top", it) }
            })) },
            viewModel = models.get(route.id, defaults = route.arguments) { SearchViewModel(r.manga, r.discovery, it, r.appSettings, autoStart = false) })
        "explore" -> ComicExploreScreen(nav::comic, back, nav::openTopic,
            models.get(route.id, defaults = route.arguments) { ComicExploreViewModel(r.discovery, it, autoStart = false) })
        NovelDiscoveryRoute -> {
            val entry = route.novelEntry() as NovelEntry.Discovery
            NovelDiscoveryScreen(models.get(route.id) { NovelDiscoveryViewModel(entry, r.novels, r.sessions, it) },
                onOpen = { path, order -> nav.open(NovelEntry.Detail(path, order).toAppRoute()) }, onBack = back)
        }
        NovelDetailRoute -> {
            val entry = route.novelEntry() as NovelEntry.Detail
            NovelDetailScreen(models.get(route.id) {
                NovelDetailViewModel(entry, r.novels, r.novelShelf, r.localReading, r.sessions, r.downloads, r.blacklist) { path, added ->
                    favorites.onMembershipChanged(FavoritesKind.NOVEL, path, added)
                }
            }, comments("novel"), onVolume = { id, record, seed ->
                val reader = NovelEntry.Reader(entry.path, id, record)
                val target = reader.toAppRoute()
                nav.open(target)
                novelReaderModel(target, reader, seed)
            }, onAuthor = { nav.open(NovelEntry.Discovery(entry.ordering, authorName = it.name).toAppRoute()) },
                onTheme = { nav.open(NovelEntry.Discovery(entry.ordering, tag = it).toAppRoute()) }, onBack = back,
                onNavigateToFavorites = { path -> favorites.focusBook(FavoritesKind.NOVEL, path); nav.select(MainTab.FAVORITES) },
                onNavigateToDownloads = { path -> models.downloads(r).focusBook(path); nav.select(MainTab.DOWNLOADS) })
        }
        NovelReaderRoute -> {
            val entry = route.novelEntry() as NovelEntry.Reader
            NovelReader(novelReaderModel(route, entry), back, models.get(route.id, "novel-illustrations") {
                NovelIllustrationsViewModel(r.novelPreferences, r.appSettings, r.novelIllustrations, it)
            }, p.reader, onNavigateToDownloads = { path -> models.downloads(r).focusBook(path); nav.select(MainTab.DOWNLOADS) })
        }
        "reader" -> ReaderScreen(chapterPathWord = route.chapter, comicPathWord = route.path, chapterName = route.chapterName,
            groupPathWord = route.group, onNavigateBack = back, initialPage = route.page, initialFraction = route.fraction,
            viewModel = models.get(route.id) { ReaderViewModel(r.manga, r.readerPreferences, r.downloads, r.readingProgress, r.readerTools, r.localReading, r.sessions, r.shelfReading, it) },
            services = ReaderUiServices(p.reader, p.imageLoader,
                models.get(route.id) { ReaderImageActionsViewModel(r.images, it) },
                models.get(route.id) { ReaderCommentModels(r.comments, r.users, r.manga, r.sessions) },
                modalComments = { comments(ReaderCommentModelKeys.modal) }))
        "tab" -> when (MainTab.valueOf(route.id.substringAfter(':'))) {
            MainTab.HOME -> HomeScreen(
                models.homeComics(r), models.homeNovels(r), nav::comic,
                onNavigateToSearch = { nav.open(AppRoute("search")) },
                onNavigateToExplore = nav::explore,
                onNavigateToDownloads = { nav.select(MainTab.DOWNLOADS) },
                onNavigateToTopic = { path, title -> nav.openTopic(ComicTopic(path, title, null, null)) },
                onNavigateToNovel = { nav.novel(it) },
                loggedIn = loggedIn,
                avatar = avatar,
                onNavigateToProfile = profile)
            MainTab.FAVORITES -> FavoritesScreen(favorites, nav::comic, profile, onDiscover = { if (favorites.uiState.value.selectedKind == FavoritesKind.NOVEL) nav.novel() else nav.open(AppRoute("search")) }) { nav.novel(it) }
            MainTab.DOWNLOADS -> DownloadsScreen(onComicClick = nav::comic, onDiscover = { nav.open(AppRoute("search")) },
                viewModel = models.downloads(r), exportViewModel = export(),
                onExportChapters = { comics -> nav.open(AppRoute("export-chapters", arguments = mapOf("comics" to Json.encodeToString(comics)))) },
                onNovelClick = { nav.novel(it) })
            MainTab.PROFILE -> ProfileScreen(
                models.get(route.id) { ProfileViewModel(r.users, r.blacklist, r.network, r.appSettings, autoStart = false) },
                ProfileUiServices(p.profile, p.buildInfo,
                    models.get(route.id) { SettingsViewModel(r.appSettings, r.readerPreferences, r.storage, r.chineseDictionary) },
                    models.get(route.id) { AboutViewModel(r.appInfo, r.appSettings) },
                    models.get(route.id) { SettingsBackupViewModel(r.backup, p.profile, it) },
                    models.get(route.id) { NetworkSettingsViewModel(r.network) },
                    models.get(route.id) { NetworkLogViewModel(r.networkLog, p.profile, it) },
                    models.get(route.id) { LocalLibraryViewModel(r.localReading, r.readingProgress) },
                    models.get(route.id) { HistoryViewModel(r.manga, r.users, r.readingProgress) },
                    models.get(route.id) { ProfileAvatarViewModel(p.profile) },
                    models.get(route.id) { ErrorLogViewModel(com.rchdliang.copymanga_neo.data.logging.AppErrorLog, p.profile, it) },
                    r.webDav),
                onNavigateToDownloads = { nav.select(MainTab.DOWNLOADS) }, onComicClick = nav::comic,
                onHistoryCleared = favorites::loadFavorites,
                onReadComic = { path, chapter, name, group, page, fraction -> nav.reader(path, chapter, name, group, page, fraction) },
                onNavigateToNovel = { path, resume -> nav.novel(path, resume) })
        }
        else -> error("Unknown navigation destination: ${route.destination}")
    }
}
