package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import com.rchdliang.copymanga_neo.multiplatform.ui.components.DialogActionButton
import com.rchdliang.copymanga_neo.multiplatform.ui.components.DialogActionRole
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText

import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rchdliang.copymanga_neo.multiplatform.ui.components.routeProgressAllowed
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteProgressFlushEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BackHandler
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppModalBottomSheet
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import com.rchdliang.copymanga_neo.domain.model.NovelAnnotation
import com.rchdliang.copymanga_neo.domain.model.NovelBook
import com.rchdliang.copymanga_neo.domain.model.NovelReaderPreferences
import com.rchdliang.copymanga_neo.domain.model.NovelReadingVolume
import com.rchdliang.copymanga_neo.domain.model.NovelSection
import com.rchdliang.copymanga_neo.domain.model.NovelTextRange
import com.rchdliang.copymanga_neo.domain.model.NovelTextSelection
import com.rchdliang.copymanga_neo.domain.model.NovelVolume
import com.rchdliang.copymanga_neo.domain.model.displayBookTitle
import com.rchdliang.copymanga_neo.domain.reading.NovelBookMatch
import com.rchdliang.copymanga_neo.domain.reading.NovelDisplayDocument
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalNovelTextConverter
import com.rchdliang.copymanga_neo.domain.reading.NovelReaderDocument
import com.rchdliang.copymanga_neo.domain.reading.NovelReaderEntry
import com.rchdliang.copymanga_neo.domain.reading.NovelSearchScope
import com.rchdliang.copymanga_neo.domain.reading.NovelTextDocument
import com.rchdliang.copymanga_neo.domain.reading.textIn
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

internal val LocalNovelDisplay = staticCompositionLocalOf<NovelDisplayDocument?> { null }

private val NovelSettingsSaver = Saver<NovelReaderPreferences, String>(
    save = { Json.encodeToString(NovelReaderPreferences.serializer(), it) },
    restore = { Json.decodeFromString(NovelReaderPreferences.serializer(), it) }
)

private val NovelSelectionSaver = Saver<NovelTextSelection?, List<Any>>(
    save = { selected ->
        selected?.let {
            listOf(
                it.text,
                it.range.startLine,
                it.range.startCharacter,
                it.range.endLine,
                it.range.endCharacter
            )
        }
    },
    restore = { value ->
        NovelTextSelection(
            value[0] as String,
            NovelTextRange(value[1] as Int, value[2] as Int, value[3] as Int, value[4] as Int)
        )
    }
)

/** 请求与持久化操作独立于阅读界面，预览无需构造 ViewModel。 */
internal data class NovelReaderActions(
    val illustrationBlur: Boolean? = false,
    val setIllustrationBlur: (Boolean) -> Unit = {},
    val illustrationExportBusy: Boolean = false,
    val exportIllustrations: () -> Unit = {},
    val saveIllustration: (NovelSection) -> Unit = {},
    val position: (NovelReaderLocation) -> Unit = {},
    val bookmark: () -> Unit = {},
    val preferences: (NovelReaderPreferences) -> Unit = {},
    val volume: (String) -> Unit = {},
    val loadVolumes: () -> Unit = {},
    val volumeChapters: suspend (String) -> Result<List<NovelSection>> = { Result.success(emptyList()) },
    val openDirectorySection: (NovelVolume, NovelSection) -> Unit = { _, _ -> },
    val cacheBookText: () -> Unit = {},
    val isBookTextCached: suspend () -> Boolean? = { false },
    val openBookmark: (LocalReadingRecord) -> Unit = {},
    val removeBookmark: (LocalReadingRecord) -> Unit = {},
    val cache: () -> Unit = {},
    val refresh: () -> Unit = {},
    val deleteCache: () -> Unit = {},
    val retry: () -> Unit = {},
    val addAnnotation: (NovelTextSelection, String, String, (Boolean) -> Unit) -> Unit = { _, _, _, done ->
        done(
            true
        )
    },
    val updateAnnotation: (NovelAnnotation, (Boolean) -> Unit) -> Unit = { _, done -> done(true) },
    val removeAnnotation: (NovelAnnotation) -> Unit = {},
    val openAnnotation: (NovelAnnotation) -> Unit = {},
    val openSearch: (String?) -> Unit = {},
    val search: (String, NovelSearchScope) -> Unit = { _, _ -> },
    val cancelSearch: () -> Unit = {},
    val closeSearch: () -> Unit = {},
    val endSearch: () -> Unit = {},
    val searchMatch: (NovelBookMatch) -> Unit = {},
    val moveSearchMatch: (Int) -> Unit = {}

)

@Composable
internal fun NovelReader(
    viewModel: NovelReaderViewModel, onBack: () -> Unit,
    illustrations: NovelIllustrationsViewModel,
    platform: com.rchdliang.copymanga_neo.multiplatform.ui.reader.ReaderPlatform,
    onNavigateToDownloads: (String) -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val toast = com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalToastHost.current
    com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect(viewModel) { viewModel.start() }
    com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect(state.notice, state.noticeAction) {
        state.notice?.let { message ->
            when (val action = state.noticeAction) {
                is NovelReaderNoticeAction.OpenDownloads -> toast.showSnackbar(message, "查看") { onNavigateToDownloads(action.path) }
                is NovelReaderNoticeAction.UndoDeleteAnnotation -> toast.showSnackbar(message, "撤销") { viewModel.restoreAnnotation(action.annotation) }
                is NovelReaderNoticeAction.UndoDeleteBookmark -> toast.showSnackbar(message, "撤销") { viewModel.restoreBookmark(action.record) }
                null -> toast.showToast(message)
            }
            viewModel.clearNotice()
        }
    }
    ActiveRouteProgressFlushEffect(viewModel) { viewModel.flushPosition() }
    val committedActive by rememberUpdatedState(LocalRouteActive.current)
    val reportingLifecycle = LocalLifecycleOwner.current.lifecycle
    val preferences by viewModel.readerPreferences.collectAsStateWithLifecycle()
    val local by viewModel.localData.collectAsStateWithLifecycle()
    val savedAnnotations by viewModel.annotations.collectAsStateWithLifecycle()
    val readerSearch by viewModel.readerSearch.collectAsStateWithLifecycle()
    DisposableEffect(viewModel) { onDispose { viewModel.setReaderDisplay(null, null) } }
    val path = state.reader?.book?.path ?: state.detailPath
    val illustrationBlur by key(path) {
        remember(path, illustrations) { illustrations.blurForBook(path) }
            .collectAsStateWithLifecycle(initialValue = null)
    }
    val exportState by illustrations.state.collectAsStateWithLifecycle()
    com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect(exportState.pending) {
        illustrations.launchPending(platform)
    }
    com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect(exportState.message) {
        exportState.message?.let { toast.showToast(it); illustrations.clearMessage() }
    }
    val bookmarks = local.bookmarks.filter {
        it.owner == state.owner && it.kind == "novel" && it.path == path
    }.sortedByDescending { it.updatedAt }
    val annotations = savedAnnotations.filter {
        it.owner == state.owner && it.path == path
    }.sortedByDescending { it.updatedAt }
    NovelReaderContent(
        state, preferences, bookmarks, viewModel.currentPosition(), onBack,
        NovelReaderActions(
            illustrationBlur = illustrationBlur,
            setIllustrationBlur = { illustrations.setBlur(path, it) },
            illustrationExportBusy = exportState.busy,
            exportIllustrations = { state.reader?.let { illustrations.export(it) } },
            saveIllustration = { image -> state.reader?.let { illustrations.export(it, image) } },
            position = {
                if (routeProgressAllowed(committedActive, reportingLifecycle.currentState)) viewModel.position(
                    it.section,
                    it.line,
                    it.character,
                    it.fraction,
                    it.completed
                )
            },
            bookmark = viewModel::bookmark,
            preferences = viewModel::updateReaderPreferences,
            volume = { id -> state.reader?.book?.path?.let { viewModel.openVolume(it, id) } },
            openBookmark = viewModel::jumpToBookmark,
            removeBookmark = viewModel::removeBookmark,
            loadVolumes = viewModel::loadReaderVolumes,
            volumeChapters = viewModel::volumeChapters,
            openDirectorySection = viewModel::openDirectorySection,
            cacheBookText = viewModel::cacheBookText,
            isBookTextCached = viewModel::isBookTextCached,
            cache = viewModel::cache,
            refresh = viewModel::refreshVolume,
            deleteCache = viewModel::deleteCache,
            retry = viewModel::retry,
            addAnnotation = viewModel::addAnnotation,
            updateAnnotation = viewModel::updateAnnotation,
            removeAnnotation = viewModel::removeAnnotation,
            openAnnotation = viewModel::jumpToAnnotation,
            openSearch = viewModel::openReaderSearch,
            search = viewModel::searchReader,
            cancelSearch = { viewModel.cancelReaderSearch() },
            closeSearch = viewModel::closeReaderSearch,
            endSearch = viewModel::endReaderSearch,
            searchMatch = viewModel::openReaderSearchMatch,
            moveSearchMatch = viewModel::moveReaderSearchMatch
        ), annotations = annotations, search = readerSearch, onDisplayChange = viewModel::setReaderDisplay
    )
}

// 嵌套的样例可从独立阅读配色切回跟随应用。
private val LocalNovelBaseColors = staticCompositionLocalOf<ColorScheme?> { null }

@Composable
internal fun NovelReaderTheme(preferences: NovelReaderPreferences, content: @Composable () -> Unit) {
    val base = LocalNovelBaseColors.current ?: MaterialTheme.colorScheme
    val colors = when (preferences.theme) {
        "LIGHT" -> lightColorScheme()
        "DARK" -> darkColorScheme()
        "PAPER" -> base.copy(
            surface = base.tertiaryContainer, background = base.tertiaryContainer,
            onSurface = base.onTertiaryContainer, onSurfaceVariant = base.onTertiaryContainer
        )

        else -> base
    }
    CompositionLocalProvider(LocalNovelBaseColors provides base) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}

/** 系统栏与常亮由宿主实现；正文、浮层与返回规则仍共用同一套阅读逻辑。 */
@Composable
private fun NovelReaderWindow(keepScreenOn: Boolean, controlsVisible: Boolean) {
    if (LocalRouteActive.current) novelReaderPlatform()?.ReaderWindow(
        keepScreenOn = keepScreenOn,
        controlsVisible = controlsVisible,
        lightBars = MaterialTheme.colorScheme.surface.luminance() > .5f
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NovelReaderContent(
    state: NovelReaderState,
    preferences: NovelReaderPreferences = NovelReaderPreferences(),
    bookmarks: List<LocalReadingRecord> = emptyList(),
    initialPosition: LocalReadingRecord? = null,
    onBack: () -> Unit = {},
    actions: NovelReaderActions = NovelReaderActions(),
    initiallyShowControls: Boolean = false,
    annotations: List<NovelAnnotation> = emptyList(),
    search: NovelReaderSearchUiState = NovelReaderSearchUiState(),
    onDisplayChange: (String?, NovelDisplayDocument?) -> Unit = { _, _ -> }
) {
    NovelReaderTheme(preferences) {
        Surface(
            Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface
        ) {
            val volume = state.reader
            if (volume == null) {
                SideEffect { onDisplayChange(null, null) }
                NovelReaderWindow(preferences.keepScreenOn, true)
                Column(Modifier.fillMaxSize()) {
                    NovelReaderHeader(state.book?.let { displayBookTitle(it.path, it.name) }
                        ?: "小说阅读",
                        "", onBack, false, false, {})
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(), contentAlignment = Alignment.Center
                    ) {
                        if (state.busy) LoadingIndicator()
                        else Column(
                            Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                state.error ?: "本卷暂时无法打开",
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            TextButton(onClick = actions.retry) {
                                Text(
                                    "重试",
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            } else key(volume.book.path, volume.volume.id) {
                val converter = LocalNovelTextConverter.current
                val readerDisplay = remember(volume.document, converter) { NovelDisplayDocument(volume.document, converter) }
                SideEffect { onDisplayChange(volume.volume.id, readerDisplay) }
                CompositionLocalProvider(LocalNovelDisplay provides readerDisplay) {
                    NovelReaderBody(
                        state, volume, preferences, bookmarks, initialPosition, onBack,
                        actions, initiallyShowControls, annotations, search
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun NovelReaderBody(
    state: NovelReaderState, volume: NovelReadingVolume, preferences: NovelReaderPreferences,
    bookmarks: List<LocalReadingRecord>, initialPosition: LocalReadingRecord?,
    onBack: () -> Unit, actions: NovelReaderActions, initiallyShowControls: Boolean,
    annotations: List<NovelAnnotation>,
    search: NovelReaderSearchUiState
) {
    val display = requireNotNull(LocalNovelDisplay.current)
    val document = remember(display, volume.sections) {
        NovelReaderDocument(volume.document, volume.sections, display)
    }

    fun fromRecord(record: LocalReadingRecord?): NovelReaderLocation {
        val line = document.source.clampLine(record?.line ?: 0)
        val image = document.imageItem(record?.section.orEmpty()) != null
        return NovelReaderLocation(
            line,
            document.source.clampCharacter(line, record?.character ?: 0),
            if (record?.section?.let { key -> document.images.any { it.key == key } } == true && !image) 0.0
            else record?.fraction ?: 0.0,
            if (image) record?.section.orEmpty() else document.sectionAt(line, volume.sections),
            record?.completed ?: false)
    }

    var location by remember { mutableStateOf(fromRecord(initialPosition ?: state.restore)) }
    var navigation by remember { mutableIntStateOf(0) }
    var appliedRevision by remember { mutableIntStateOf(state.anchorRevision) }
    var annotationDraft by rememberSaveable(stateSaver = NovelSelectionSaver) {
        mutableStateOf<NovelTextSelection?>(null)
    }
    var annotationSaving by remember { mutableStateOf(false) }
    var annotationSaveFailed by remember { mutableStateOf(false) }
    var editingAnnotationId by rememberSaveable { mutableStateOf<String?>(null) }
    val searchRange = remember(search.selected, search.query, display, volume.volume.id, search.bookPath) {
        search.selected?.takeIf { hit ->
            hit.volumeId == volume.volume.id && search.bookPath == volume.book.path &&
                    display.matches(hit.match, search.query)
        }?.match?.displayRange
    }
    val volumeAnnotations = remember(annotations, volume, display) {
        annotations.filter { it.volume == volume.volume.id && volume.document.textIn(it.range) == it.text }
            .map { it.copy(range = display.displayRange(it.range)) }
    }
    var pageLabel by remember { mutableStateOf<String?>(null) }
    val textMenu = remember { NovelReaderTextMenuState() }
    var controlsVisible by rememberSaveable { mutableStateOf(initiallyShowControls) }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    // 草稿跟随面板会话，切换标签、暂时离开路由或重建窗口时不提交。
    val settingsDraft = if (sheet == "settings") {
        rememberSaveable(stateSaver = NovelSettingsSaver) { mutableStateOf(preferences) }
    } else null
    fun closeSheet() {
        val draft = if (sheet == "settings") settingsDraft?.value?.normalized() else null
        sheet = null
        if (draft != null && draft != preferences) actions.preferences(draft)
    }
    val inlineImages = remember { NovelGallerySource() }
    var seek by rememberSaveable { mutableStateOf(false) }
    var galleryKey by rememberSaveable {
        mutableStateOf(initialPosition?.section?.takeIf { key ->
            document.images.any { it.key == key } && document.imageItem(key) == null
        })
    }
    var peekingAtText by remember(galleryKey) { mutableStateOf(false) }
    LaunchedEffect(state.error) { if (state.error != null) controlsVisible = true }
    LaunchedEffect(document, state.anchorRevision) {
        if (appliedRevision != state.anchorRevision) {
            controlsVisible = false
            location = fromRecord(state.restore)
            appliedRevision = state.anchorRevision
            navigation++
            galleryKey = state.restore?.section?.takeIf { key ->
                document.images.any { it.key == key } && document.imageItem(key) == null
            }
        } else location = location.copy(
            line = document.source.clampLine(location.line),
            character = document.source.clampCharacter(location.line, location.character)
        )
    }
    fun navigate(target: NovelReaderLocation) {
        location = target
        navigation++
        controlsVisible = false
    }
    fun jump(line: Int, section: String = "") = navigate(document.locationAtLineStart(line, section))

    val chapters = volume.sections.filter { it.type == 1 && it.start < document.source.lines.size }
    val chapter = chapters.indexOfLast { location.line >= it.start }.coerceAtLeast(0)
    val imageGrid = key(chapters.getOrNull(chapter)?.key) { rememberLazyGridState() }
    val gridImages = if (sheet == "images") remember(imageGrid) { NovelGallerySource(imageGrid) } else null
    val chapterTitle = chapters.getOrNull(chapter)?.name?.trim() ?: volume.volume.name
    val isBookmarked = bookmarks.any {
        it.chapter == volume.volume.id && it.hasBookmarkCoordinates(0, location.section, location.line, location.character)
    }
    val fraction = if (location.completed) 1f else {
        val length =
            document.source.lines[document.source.clampLine(location.line)].length.coerceAtLeast(1)
        ((location.line + location.character.toDouble() / length) / document.source.lines.size).toFloat()
            .coerceIn(0f, 1f)
    }
    val showSystemBars = galleryKey == null &&
        (controlsVisible || sheet != null || seek || annotationDraft != null || search.visible)
    NovelReaderWindow(preferences.keepScreenOn, showSystemBars)
    BackHandler(enabled = controlsVisible && sheet == null && galleryKey == null && !seek && annotationDraft == null && !search.visible, isTransient = true) {
        controlsVisible = false
    }
    val fullscreenTop = novelReaderPlatform()?.fullscreenTextTopInset(showSystemBars)
    val scrolling = preferences.mode == "SCROLL"
    val cutout = WindowInsets.displayCutout
    // 滚动模式的顶部留白随正文滑走，翻页模式每页保留顶部安全区。
    val bodyInsets = if (scrolling || fullscreenTop != null) {
        cutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    } else cutout
    val scrollTopPadding = maxOf(12.dp, fullscreenTop ?: cutout.asPaddingValues().calculateTopPadding())
    Box(Modifier.fillMaxSize()) {
        NovelReaderTextMenuHost(
            state = textMenu,
            document = volume.document,
            onAnnotate = { selection ->
                annotationSaving = false
                annotationSaveFailed = false
                controlsVisible = false; editingAnnotationId = null; annotationDraft = selection
            },
            onSearch = { query -> controlsVisible = false; actions.openSearch(query) },
            dismissKey = listOf(document, preferences, navigation, galleryKey),
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(bodyInsets)
                .padding(top = if (scrolling) 0.dp else fullscreenTop ?: 0.dp)
        ) {
            CompositionLocalProvider(LocalNovelGallerySource provides inlineImages) {
                key(document) {
                    NovelReaderViewport(
                        volume,
                        document,
                        preferences,
                        location,
                        navigation,
                        onLocation = { location = it; actions.position(it) },
                        onPageLabel = { pageLabel = it },
                        scrollTopPadding = scrollTopPadding,
                        onImage = { controlsVisible = false; galleryKey = it },
                        onToggleControls = { textMenu.dismiss(); controlsVisible = !controlsVisible },
                        onDismissControls = { controlsVisible = false },
                        controlsVisible = controlsVisible,
                        keyboardEnabled = LocalNovelReaderPlatform.current?.supportsNovelKeyboardNavigation == true,
                        keyboardBlocked = sheet != null || galleryKey != null || seek || annotationDraft != null || search.visible || textMenu.active,
                        annotations = volumeAnnotations,
                        searchRange = searchRange,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        if (!search.visible && !controlsVisible && searchRange != null &&
            sheet == null && annotationDraft == null && galleryKey == null
        ) {
            NovelReaderSearchNavigation(
                search, actions.moveSearchMatch, { actions.openSearch(null) }, actions.endSearch,
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(8.dp)
            )
        }
        val controlInsets = (novelReaderPlatform()?.statusBarControlInsets() ?: WindowInsets(0))
            .union(WindowInsets.displayCutout)
        AnimatedVisibility(
            visible = controlsVisible,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(
                    controlInsets.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                    )
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .widthIn(max = 640.dp),
            enter = fadeIn(tween(180)) + slideInVertically { -it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically { -it / 2 }
        ) {
            Column {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 3.dp, shadowElevation = 6.dp
                ) {
                    NovelReaderHeader(
                        displayBookTitle(volume.book.path, volume.book.name),
                        volume.volume.name,
                        onBack,
                        true,
                        isBookmarked,
                        { actions.position(location); actions.bookmark() },
                        floating = true,
                        onSearch = { controlsVisible = false; actions.openSearch(null) }
                    )
                }
                if (state.refreshing) LoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
                else if (state.caching) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.error?.let { error ->
                    Surface(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Row(
                            Modifier.padding(start = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                error,
                                Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(onClick = actions.retry, enabled = !state.refreshing) {
                                Text("重试", color = MaterialTheme.colorScheme.onErrorContainer)
                            }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = controlsVisible,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(
                    controlInsets.only(
                        WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                    )
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .widthIn(max = 640.dp),
            enter = fadeIn(tween(180)) + slideInVertically { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically { it / 2 }
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 3.dp,
                shadowElevation = 6.dp
            ) {
                Column {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            enabled = chapter > 0 || volume.volume.previous != null,
                            onClick = {
                                if (chapter > 0) jump(
                                    chapters[chapter - 1].start,
                                    chapters[chapter - 1].key
                                )
                                else {
                                    controlsVisible =
                                        false; volume.volume.previous?.let(actions.volume)
                                }
                            }) { Icon(Icons.Outlined.ChevronLeft, "上一章 / 上一卷") }
                        Column(Modifier.weight(1f)) {
                            Text(
                                metadataText(chapterTitle),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                pageLabel ?: metadataText(volume.volume.name),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { controlsVisible = false; seek = true }) {
                            Text(
                                "${(fraction * 100).roundToInt()}%",
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            enabled = chapter < chapters.lastIndex || volume.volume.next != null,
                            onClick = {
                                if (chapter < chapters.lastIndex) jump(
                                    chapters[chapter + 1].start,
                                    chapters[chapter + 1].key
                                )
                                else {
                                    controlsVisible = false; volume.volume.next?.let(actions.volume)
                                }
                            }) { Icon(Icons.Outlined.ChevronRight, "下一章 / 下一卷") }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        NovelReaderTool(
                            "目录",
                            Icons.AutoMirrored.Outlined.MenuBook,
                            Modifier.weight(1f)
                        ) { controlsVisible = false; sheet = "directory"; actions.loadVolumes() }
                        NovelReaderTool(
                            "插图",
                            Icons.Outlined.Collections,
                            Modifier.weight(1f),
                            document.images.isNotEmpty()
                        ) { controlsVisible = false; sheet = "images" }
                        NovelReaderTool("书签", Icons.Outlined.Bookmarks, Modifier.weight(1f)) {
                            controlsVisible = false; sheet = "bookmarks"
                        }
                        NovelReaderTool("设置", Icons.Outlined.Settings, Modifier.weight(1f)) {
                            controlsVisible = false; sheet = "settings"
                        }
                    }
                }
            }
        }
    }
    if (search.visible) NovelReaderSearchOverlay(
        search, actions.search, actions.cancelSearch, actions.searchMatch, actions.closeSearch, actions.isBookTextCached
    )
    if (sheet == "directory" || sheet == "bookmarks") NovelReaderDirectoryOverlay(
        state = state, currentLine = location.line,
        skipCacheConfirmation = preferences.skipBookTextCacheConfirmation,
        onCacheBookText = { skip ->
            if (skip) actions.preferences(preferences.copy(skipBookTextCacheConfirmation = true))
            actions.cacheBookText()
        },
        bookmarks = bookmarks,
        annotations = annotations,
        onAnnotation = { sheet = null; actions.openAnnotation(it) },
        onEditAnnotation = { item ->
            annotationSaving = false
            annotationSaveFailed = false
            sheet = null; editingAnnotationId = item.id
            annotationDraft = NovelTextSelection(item.text, item.range)
        },
        onDeleteAnnotation = actions.removeAnnotation,
        showBookmarks = sheet == "bookmarks",
        onSection = { selectedVolume, section ->
            sheet = null
            if (selectedVolume.id == volume.volume.id) jump(section.start, section.key)
            else actions.openDirectorySection(selectedVolume, section)
        },
        loadChapters = actions.volumeChapters,
        onReload = actions.loadVolumes,
        onBookmark = { sheet = null; actions.openBookmark(it) },
        onDeleteBookmark = actions.removeBookmark,
        onDismiss = { sheet = null }
    )
    if (sheet != null && sheet != "directory" && sheet != "bookmarks") if (LocalRouteActive.current) AppModalBottomSheet(
        visible = !peekingAtText,
        onDismissRequest = ::closeSheet,
        contentWindowInsets = { WindowInsets.displayCutout },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(.88f)
        ) {
            if (sheet == "images") NovelReaderImageHeader(
                document.images.size, actions.illustrationBlur, actions.setIllustrationBlur,
                actions.illustrationExportBusy, actions.exportIllustrations
            ) else NovelSheetHeader("阅读设置", ::closeSheet)
            when (sheet) {
                "images" -> NovelReaderImageGrid(volume, document.images, blurred = actions.illustrationBlur != false,
                    source = gridImages) {
                    galleryKey = it
                }

                else -> if (settingsDraft != null) NovelReaderSettings(
                    preferences = settingsDraft.value,
                    onPreferences = { settingsDraft.value = it }
                )
            }
        }
    }
    annotationDraft?.let { selected ->
        val existing = annotations.firstOrNull {
            if (editingAnnotationId != null) it.id == editingAnnotationId
            else it.volume == volume.volume.id && it.range == selected.range && it.text == selected.text
        }
        NovelAnnotationEditor(
            selected, existing, onSave = { style, note ->
                annotationSaving = true
                annotationSaveFailed = false
                val finished: (Boolean) -> Unit = { success ->
                    if (annotationDraft == selected) {
                        annotationSaving = false
                        annotationSaveFailed = !success
                        if (success) {
                            annotationDraft = null
                            editingAnnotationId = null
                        }
                    }
                }
                if (existing == null) actions.addAnnotation(selected, style, note, finished)
                else actions.updateAnnotation(existing.copy(style = style, note = note), finished)
            }, onDismiss = { annotationDraft = null; editingAnnotationId = null },
            saving = annotationSaving, saveFailed = annotationSaveFailed,
            displayQuote = if (existing == null || existing.volume == volume.volume.id)
                display.quote(selected.range, selected.text) else null
        )
    }
    galleryKey?.let { selected ->
        key(selected) {
            NovelReaderGallery(volume, document.images, selected,
                peeking = peekingAtText, onPeekChange = { peekingAtText = it },
                source = gridImages ?: inlineImages,
                saving = actions.illustrationExportBusy, onSave = actions.saveIllustration) {
                galleryKey = null
            }
        }
    }
    if (seek) {
        val haptics = LocalHapticFeedback.current
        val initialProgress = rememberSaveable { fraction }
        val progressSlider = rememberSliderState(initialProgress)
        if (LocalRouteActive.current) AppAlertDialog(
            onDismissRequest = { seek = false },
            title = { Text("跳转阅读进度", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Column {
                    Text("本卷进度 ${(progressSlider.value * 100).roundToInt()}%", style = MaterialTheme.typography.titleMedium)
                    Slider(
                        state = progressSlider,
                        onValueChange = { next ->
                            if ((next * 100).roundToInt() != (progressSlider.value * 100).roundToInt()) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                            }
                            progressSlider.value = next
                        },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "本卷阅读进度" }
                    )
                }
            },
            confirmButton = {
                DialogActionButton("跳转", {
                    if (progressSlider.value != initialProgress) navigate(document.locationAtProgress(progressSlider.value))
                    seek = false
                })
            },
            dismissButton = {
                DialogActionButton("取消", { seek = false }, DialogActionRole.Dismiss)
            }
        )
    }
}

private fun NovelReaderDocument.locationAtLineStart(line: Int, section: String = ""): NovelReaderLocation {
    val target = source.clampLine(line)
    val illustration = entries.firstOrNull { it is NovelReaderEntry.Image && it.line == target } as? NovelReaderEntry.Image
    return NovelReaderLocation(target, section = illustration?.section?.key ?: section)
}

/** 与工具栏的卷内进度使用相同行、行内字符坐标，单行长文本也能定位。 */
internal fun NovelReaderDocument.locationAtProgress(progress: Float): NovelReaderLocation {
    val position = progress.coerceIn(0f, 1f).toDouble() * source.lines.size
    val line = source.clampLine(position.toInt())
    if (position >= source.lines.size) {
        return when (val end = entries.last()) {
            is NovelReaderEntry.Image -> NovelReaderLocation(line, fraction = 1.0, section = end.section.key)
            is NovelReaderEntry.Text -> NovelReaderLocation(line, source.lines[line].length)
        }
    }
    val character = source.clampCharacter(line, ((position - line) * source.lines[line].length).toInt())
    return if (character == 0) locationAtLineStart(line) else NovelReaderLocation(line, character)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NovelReaderHeader(
    title: String, subtitle: String, onBack: () -> Unit,
    enabled: Boolean, bookmarked: Boolean, onBookmark: () -> Unit,
    floating: Boolean = false,
    onSearch: (() -> Unit)? = null
) {
    TopAppBar(
        windowInsets = if (floating) WindowInsets(0) else TopAppBarDefaults.windowInsets,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = if (floating) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface
        ),
        title = {
            Column {
                Text(
                    metadataText(title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (subtitle.isNotBlank()) Text(
                    metadataText(subtitle),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    "退出阅读器"
                )
            }
        },
        actions = {
            if (onSearch != null) IconButton(onClick = onSearch) {
                Icon(
                    Icons.Outlined.Search,
                    "搜索正文"
                )
            }
            IconButton(onClick = onBookmark, enabled = enabled) {
                Icon(
                    if (bookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkAdd,
                    if (bookmarked) "移除当前位置书签" else "添加当前位置书签",
                    tint = if (bookmarked) MaterialTheme.colorScheme.primary else LocalContentColor.current
                )
            }
        })
}

@Composable
private fun NovelReaderTool(
    label: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit
) {
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null)
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = LocalContentColor.current
            )
        }
    }
}

internal fun previewNovelVolume(): NovelReadingVolume {
    val paragraphs = listOf(
        "第一章 旅途的开始", "",
        "清晨，远处的山峦还笼罩在薄雾中。车轮沿着石板路缓缓向前，街边的店铺刚刚打开木门，新一天的故事也随之展开。",
        "她停下脚步，抬头望向天空。阳光穿过云层，把树叶染成温暖的金色。这里没有熟悉的路标，却有许多值得慢慢发现的风景。",
        "“那么，就从这里开始吧。”她轻声说道，翻开地图，继续向前走去。"
    ) +
            List(30) { "风从河面吹来，带着湿润的气息。桥对岸传来钟声，下一段旅程已经在等待。沿着这条道路，她将走向未曾见过的城市。" }
    return NovelReadingVolume(
        NovelBook("preview-novel", "旅途与故事", "", emptyList()),
        NovelVolume("preview-volume", "第一卷 · 启程", 0, null, "preview-next"),
        listOf(
            NovelSection("chapter-1", "第一章 · 旅途的开始", 1, 0, 16, null),
            NovelSection("chapter-2", "第二章 · 新的城市", 1, 16, paragraphs.size, null),
            NovelSection("image-1", "插图01", 2, 0, 0, "preview://image-1"),
            NovelSection("image-2", "插图02", 2, 0, 4, "preview://image-2")
        ),
        NovelTextDocument.decode(paragraphs.joinToString("\n").encodeToByteArray(), "UTF-8"),
        emptyMap(),
        true
    )
}

@Preview(name = "小说阅读器 · 手机", showBackground = true, widthDp = 412, heightDp = 860)
@Preview(name = "小说阅读器 · 横屏平板双页", showBackground = true, widthDp = 1280, heightDp = 800)
@Preview(
    name = "小说阅读器 · 手机深色", showBackground = true, widthDp = 412, heightDp = 860,
    uiMode = 0x20 // Android-compatible preview NIGHT_YES metadata, without an Android dependency.
)
@Composable
private fun NovelReaderPreview() {
    val tablet =
        with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 840.dp
    var preferences by remember { mutableStateOf(NovelReaderPreferences(mode = if (tablet) "PAGED" else "SCROLL")) }
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme(dynamicColor = false) {
        NovelReaderContent(
            NovelReaderState(reader = previewNovelVolume()),
            preferences = preferences,
            actions = NovelReaderActions(preferences = { preferences = it })
        )
    }
}

@Preview(name = "小说阅读器 · 展开操作栏", showBackground = true, widthDp = 412, heightDp = 860)
@Preview(name = "小说阅读器 · 平板操作栏", showBackground = true, widthDp = 1280, heightDp = 800)
@Composable
private fun NovelReaderControlsPreview() {
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme(dynamicColor = false) {
        NovelReaderContent(
            NovelReaderState(reader = previewNovelVolume()),
            initiallyShowControls = true
        )
    }
}

@Preview(name = "小说阅读器 · 加载", showBackground = true, widthDp = 412, heightDp = 860)
@Composable
private fun NovelReaderLoadingPreview() {
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme(dynamicColor = false) {
        NovelReaderContent(NovelReaderState(busy = true))
    }
}

@Preview(name = "小说阅读设置 · 手机", showBackground = true, widthDp = 412, heightDp = 800)
@Composable
private fun NovelReaderSettingsPreview() {
    var preferences by remember { mutableStateOf(NovelReaderPreferences()) }
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.fillMaxSize()) {
                NovelSheetHeader("阅读设置") {}
                NovelReaderSettings(
                    preferences = preferences,
                    onPreferences = { preferences = it }
                )
            }
        }
    }
}

@Preview(name = "小说插图入口", showBackground = true, widthDp = 412, heightDp = 760)
@Composable
private fun NovelReaderImagesPreview() {
    val volume = previewNovelVolume()
    com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.fillMaxSize()) {
                val illustrations = volume.sections.filter { it.type == 2 }
                NovelReaderImageHeader(illustrations.size, false, {}, false, {})
                NovelReaderImageGrid(volume, illustrations) {}
            }
        }
    }
}
