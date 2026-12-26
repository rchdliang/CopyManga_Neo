package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalAppHaptics
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ReaderSwipeHaptics

import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText
import com.rchdliang.copymanga_neo.multiplatform.ui.components.routeProgressAllowed
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteProgressFlushEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ActiveRouteLaunchedEffect
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BackHandler
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalUiPlatform
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ComicLoadFailure
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.geometry.Offset
import coil3.compose.LocalPlatformContext
import coil3.SingletonImageLoader
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.request.ImageRequest
import com.rchdliang.copymanga_neo.domain.model.CommentKind
import com.rchdliang.copymanga_neo.domain.model.CommentTarget
import com.rchdliang.copymanga_neo.domain.model.DEFAULT_READER_PAGE_LAYOUT
import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import com.rchdliang.copymanga_neo.domain.model.ReaderBookmark
import com.rchdliang.copymanga_neo.domain.model.ReaderToolsSettings
import com.rchdliang.copymanga_neo.domain.model.ShareTarget
import com.rchdliang.copymanga_neo.domain.reading.ReadingPositionPolicy
import com.rchdliang.copymanga_neo.multiplatform.ui.comments.CommentsDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalToastHost
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds


@Composable
fun ReaderScreen(
    chapterPathWord: String,
    comicPathWord: String,
    chapterName: String,
    groupPathWord: String = "default",
    onNavigateBack: () -> Unit,
    viewModel: ReaderViewModel,
    services: ReaderUiServices,
    initialPage: Int = -1,
    initialFraction: Double = 0.0
) {
    val committedActive by rememberUpdatedState(LocalRouteActive.current)
    val reportingLifecycle = LocalLifecycleOwner.current.lifecycle
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentChapter = uiState as? ReaderUiState.Success
    val tools by viewModel.toolsSettings.collectAsStateWithLifecycle()
    val readerBookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val risk = com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRiskControl.current
    val commentsFeatureEnabled = com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalCommentsEnabled.current
    val commentsAllowed by viewModel.commentsAllowed.collectAsStateWithLifecycle()
    val effectiveCommentsAllowed = commentsFeatureEnabled && commentsAllowed
    val closedChapters by viewModel.closedChapters.collectAsStateWithLifecycle()
    val appending by viewModel.appending.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    var commentChapter by remember(comicPathWord) { mutableStateOf<String?>(null) }
    LaunchedEffect(commentsFeatureEnabled) {
        if (!commentsFeatureEnabled) commentChapter = null
    }
    var commentRefreshVersion by remember(comicPathWord) { mutableIntStateOf(0) }
    if (commentChapter != null && currentChapter != null && effectiveCommentsAllowed && commentChapter !in closedChapters) {
        CommentsDialog(
            target = CommentTarget(CommentKind.CHAPTER, commentChapter.orEmpty()),
            title = currentChapter.chapters.firstOrNull { it.uuid == commentChapter }?.content?.chapterName
                ?: chapterName,
            comicPathWord = comicPathWord,
            viewModel = services.modalComments(),
            onFeedChanged = { feed ->
                commentChapter?.let { services.chapterComments(it).updateFeed(it, feed) }
            },
            onDismiss = { commentChapter = null; commentRefreshVersion++ }
        )
    }
    val preferences by viewModel.readerPreferences.collectAsStateWithLifecycle()
    val readingDirectionPref = preferences?.readingDirection ?: "RIGHT_TO_LEFT"
    val pageScalePref = preferences?.pageScale ?: "FIT_SCREEN"
    val screenOrientationPref = preferences?.screenOrientation ?: "SYSTEM_DEFAULT"
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val storageError by viewModel.localReadingError.collectAsStateWithLifecycle()
    val toastHost = LocalToastHost.current
    val screenOrient = remember(screenOrientationPref) {
        ScreenOrientationSetting.fromName(screenOrientationPref)
    }
    if (LocalRouteActive.current) services.platform.ImmersiveEffect(screenOrient.takeIf { preferences != null })

    ActiveRouteLaunchedEffect(comicPathWord, chapterPathWord, groupPathWord) {
        viewModel.openReader(comicPathWord, chapterPathWord, groupPathWord, initialPage, initialFraction)
    }

    // 目标章加载成功后才把跳转交给布局。加载期间旧章节继续报告自己的位置。
    val requestedJump by viewModel.pageJump.collectAsStateWithLifecycle()
    val visibleJump = requestedJump?.takeIf { it.chapter == currentChapter?.chapterUuid }
    val pendingInitialPage = remember(visibleJump) { mutableStateOf(visibleJump?.page) }
    val pendingInitialFraction = remember(visibleJump) { mutableStateOf(visibleJump?.fraction) }
    val pendingInitialChapter = remember(visibleJump) { mutableStateOf(visibleJump?.chapter) }

    ActiveRouteProgressFlushEffect(viewModel) { viewModel.flushPosition() }
    ActiveRouteLaunchedEffect(storageError) { storageError?.let { toastHost.showToast(it) } }
    ActiveRouteLaunchedEffect(toastMessage) {
        toastMessage?.let {
            toastHost.showToast(it)
            viewModel.clearToastMessage()
        }
    }


    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        when (val state = uiState) {
            is ReaderUiState.Loading -> CircularWavyProgressIndicator(
                modifier = Modifier.align(Alignment.Center), color = Color.White
            )

            is ReaderUiState.Error -> ComicLoadFailure(
                message = state.message,
                riskControlled = false,
                onBack = onNavigateBack,
                onRetry = viewModel::refreshCurrentChapter,
                modifier = Modifier.clickable(onClickLabel = "重试") { viewModel.refreshCurrentChapter() },
                reader = true
            )

            is ReaderUiState.RiskControl -> ComicLoadFailure(
                message = state.reason,
                riskControlled = true,
                onBack = onNavigateBack,
                onRetry = {
                    risk?.resumeByUser()
                    viewModel.refreshCurrentChapter()
                },
                reader = true
            )

            is ReaderUiState.Success -> ReaderSuccessContent(
                services = services,
                externalModalVisible = commentChapter != null,
                images = state.content.imageUrls,
                chapterName = state.content.chapterName.ifEmpty { chapterName },
                readingDirection = readingDirectionPref,
                pageScale = pageScalePref,
                screenOrientation = screenOrientationPref,
                onPrevChapter = { viewModel.loadPrevChapter() },
                onNextChapter = { viewModel.loadNextChapter() },
                hasPrevChapter = state.content.prevUuid != null,
                hasNextChapter = state.content.nextUuid != null,
                onRefresh = { viewModel.refreshCurrentChapter() },
                onReadingDirectionChange = { viewModel.setReadingDirection(it) },
                onPageScaleChange = { viewModel.setPageScale(it) },
                onScreenOrientationChange = { viewModel.setScreenOrientation(it) },
                onResetPreferences = viewModel::resetComicPreferences,
                onComments = { commentChapter = it },
                pendingInitialPage = pendingInitialPage,
                pendingInitialFraction = pendingInitialFraction,
                pendingInitialChapter = pendingInitialChapter,
                onInitialPositionConsumed = { visibleJump?.let(viewModel::consumePageJump) },
                activeChapterUuid = state.chapterUuid,
                sessionChapters = if (tools.continuousChapters) state.chapters else state.chapters.filter { it.uuid == state.chapterUuid },
                tools = tools.copy(pageLayout = preferences?.pageLayout ?: DEFAULT_READER_PAGE_LAYOUT), onToolsChange = viewModel::updateTools,
                onPageLayoutChange = viewModel::setPageLayout,
                firstPageSingle = preferences?.keepFirstPageSingle ?: true,
                onFirstPageSingleChange = viewModel::setFirstPageSingle,
                commentsAllowed = effectiveCommentsAllowed, closedChapters = closedChapters,
                commentsFeatureEnabled = commentsFeatureEnabled,
                commentRefreshVersion = commentRefreshVersion,
                onCloseComments = viewModel::closeChapterComments,
                onActivateChapter = { if (routeProgressAllowed(committedActive, reportingLifecycle.currentState)) viewModel.activateChapter(it) },
                onWindowSettled = { if (routeProgressAllowed(committedActive, reportingLifecycle.currentState)) viewModel.retainWindow(it) },
                onPrependPrevious = { viewModel.prependPreviousChapter(it) },
                savedPosition = viewModel.savedPosition(state.chapterUuid),
                onPosition = { chapter, page, fraction, complete ->
                    if (routeProgressAllowed(committedActive, reportingLifecycle.currentState)) viewModel.recordPosition(chapter, page, fraction, complete)
                },
                onCompleted = { if (routeProgressAllowed(committedActive, reportingLifecycle.currentState)) viewModel.completeChapter(it) },
                onAppendNext = { viewModel.appendNextChapter(it) }, appending = appending,
                bookmarks = readerBookmarks.filter { it.comicPathWord == comicPathWord },
                onToggleBookmark = viewModel::toggleBookmark,
                onBookmarkSelected = viewModel::jumpToBookmark,
                onBack = onNavigateBack, catalog = catalog,
                onLoadCatalog = viewModel::loadCatalog,
                onSelectCatalog = viewModel::selectCatalogChapter,
                shareComicPathWord = comicPathWord
            )
        }
    }
}

// ── ReaderSuccessContent ──────────────────────────────────────────

@Composable
fun ReaderSuccessContent(
    images: List<String>,
    chapterName: String,
    readingDirection: String,
    pageScale: String,
    screenOrientation: String,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    hasPrevChapter: Boolean,
    hasNextChapter: Boolean,
    onRefresh: () -> Unit,
    onReadingDirectionChange: (String) -> Unit,
    onPageScaleChange: (String) -> Unit,
    onPageLayoutChange: (String) -> Unit = {},
    onScreenOrientationChange: (String) -> Unit,
    pendingInitialPage: MutableState<Int?>,
    modifier: Modifier = Modifier,
    onResetPreferences: () -> Unit = {},
    onComments: (String) -> Unit = {},
    sessionChapters: List<ReaderSessionChapter> = emptyList(),
    tools: ReaderToolsSettings = ReaderToolsSettings(),
    onToolsChange: ((ReaderToolsSettings) -> ReaderToolsSettings) -> Unit = {},
    commentsAllowed: Boolean = false,
    commentsFeatureEnabled: Boolean = true,
    commentRefreshVersion: Int = 0,
    closedChapters: Set<String> = emptySet(),
    onCloseComments: (String) -> Unit = {},
    onActivateChapter: (String) -> Unit = {},
    onWindowSettled: (String) -> Unit = {},
    onPrependPrevious: (Boolean) -> Unit = {},
    onAppendNext: (Boolean) -> Unit = {},
    appending: Boolean = false,
    bookmarks: List<ReaderBookmark> = emptyList(),
    onToggleBookmark: (String, Int, Double) -> Unit = { _, _, _ -> },
    onBookmarkSelected: (ReaderBookmark) -> Unit = {},
    onBack: () -> Unit = {},
    catalog: ReaderCatalogUiState = ReaderCatalogUiState(),
    onLoadCatalog: () -> Unit = {},
    onSelectCatalog: (String) -> Unit = {},
    shareComicPathWord: String? = null,
    savedPosition: LocalReadingRecord? = null,
    onPosition: (String, Int, Double, Boolean) -> Unit = { _, _, _, _ -> },
    onCompleted: (String) -> Unit = {},
    pendingInitialFraction: MutableState<Double?>? = null,
    pendingInitialChapter: MutableState<String?>? = null,
    activeChapterUuid: String? = null,
    services: ReaderUiServices? = null,
    externalModalVisible: Boolean = false,
    firstPageSingle: Boolean = true,
    onFirstPageSingleChange: (Boolean) -> Unit = {},
    onInitialPositionConsumed: () -> Unit = {}
) = BoxWithConstraints(modifier.fillMaxSize()) {
    val context = LocalPlatformContext.current
    val owner = LocalLifecycleOwner.current
    val preview = LocalInspectionMode.current
    check(preview || services != null) { "Provide ReaderUiServices for the reader route." }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val feedback = LocalAppHaptics.current
    val focus = remember { FocusRequester() }
    val keyboardStep = with(LocalDensity.current) { 48.dp.toPx() }
    var keyboardScrollJob by remember { mutableStateOf<Job?>(null) }
    var pageTurnFeedbackJob by remember { mutableStateOf<Job?>(null) }
    val toast = LocalToastHost.current
    val dir = ReadingDirection.fromName(readingDirection)
    val isContinuous = dir == ReadingDirection.TOP_TO_BOTTOM
    val incomingChapters = sessionChapters.ifEmpty {
        listOf(
            ReaderSessionChapter(
                "preview", "default",
                com.rchdliang.copymanga_neo.domain.model.ChapterContent(
                    images,
                    null,
                    null,
                    chapterName
                )
            )
        )
    }
    var pagedChapters by remember { mutableStateOf(incomingChapters) }
    val explicitPosition = pendingInitialPage.value != null || pendingInitialChapter?.value != null
    val chapters = if (isContinuous || explicitPosition) incomingChapters else pagedChapters
    val pages = remember(chapters, tools.inlineComments, commentsAllowed, closedChapters) {
        chapters.flatMap { chapter ->
            buildList {
                chapter.content.imageUrls.forEachIndexed { index, source ->
                    add(
                        ReaderPageEntry(
                            "${chapter.uuid}:image:$index",
                            chapter.uuid,
                            chapter.content.chapterName.ifBlank { chapterName },
                            source,
                            index,
                            chapter.content.imageUrls.size
                        )
                    )
                }
                if (tools.inlineComments && commentsAllowed && chapter.uuid !in closedChapters && chapter.content.imageUrls.isNotEmpty())
                    add(
                        ReaderPageEntry(
                            "${chapter.uuid}:comments",
                            chapter.uuid,
                            chapter.content.chapterName,
                            null,
                            chapter.content.imageUrls.lastIndex,
                            chapter.content.imageUrls.size
                        )
                    )
            }
        }
    }
    val initial = (pendingInitialPage.value ?: savedPosition?.page ?: 0).coerceIn(
        0,
        pages.lastIndex.coerceAtLeast(0)
    )
    // 第一次测量就按可用空间配页，避免先用零尺寸创建单页 Pager。
    val viewportWidth = maxWidth
    val viewportHeight = maxHeight
    val spreadEnabled = !isContinuous && constraints.hasBoundedWidth && constraints.hasBoundedHeight &&
        readerUsesSpreads(tools.pageLayout, viewportWidth.value, viewportHeight.value)
    val layout = Triple(isContinuous, spreadEnabled, dir)
    val widePages = remember { mutableStateMapOf<String, Boolean>() }
    val spreads = remember(pages, spreadEnabled, widePages.toMap(), tools.pairingRestarts, firstPageSingle) {
        readerSpreads(pages, spreadEnabled, widePages.filterValues { it }.keys, tools.pairingRestarts, firstPageSingle)
    }
    val explicitInitial = pendingInitialPage.value
    val initialTarget = remember(pages, explicitInitial, pendingInitialChapter?.value, activeChapterUuid, savedPosition) {
        resolveReaderPageIndex(
            pages, null,
            if (explicitInitial != null) pendingInitialChapter?.value ?: activeChapterUuid ?: pages.firstOrNull()?.chapterUuid
            else savedPosition?.chapter,
            explicitInitial ?: savedPosition?.page ?: 0,
            initial
        )
    }
    var preferredRawKey by rememberSaveable { mutableStateOf(pages.getOrNull(initialTarget)?.key) }
    var selectedContinuousKey by rememberSaveable { mutableStateOf<String?>(null) }
    val preferredIndex = pages.indexOfFirst { it.key == preferredRawKey }
    var activeZoom by remember { mutableStateOf<ReaderZoomState?>(null) }
    var activePageScroll by remember { mutableStateOf<ScrollState?>(null) }
    androidx.compose.runtime.SideEffect {
        val keys = pages.map { it.key }.toSet()
        widePages.keys.toList().filter { it !in keys }.forEach { widePages.remove(it) }
    }
    val pager =
        rememberPagerState(initialPage = spreads.spreadIndex(initialTarget), pageCount = { spreads.size.coerceAtLeast(1) })
    if (!isContinuous) ReaderSwipeHaptics(pager, feedback::comicPage)
    val settledSpread by remember(pager, spreads, pages) {
        derivedStateOf {
            val index = pager.settledPage
            val measuredKey = pager.layoutInfo.visiblePagesInfo.firstOrNull { it.index == index }?.key
            spreads.getOrNull(index)?.takeIf { it.key(pages) == measuredKey }
        }
    }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = initialTarget)
    val visibleIndex by remember(
        isContinuous,
        list,
        pager, spreads, preferredIndex
    ) { derivedStateOf { if (isContinuous) list.firstVisibleItemIndex else spreads.rawIndex(pager.currentPage, preferredIndex) } }
    val visibleKey by remember(isContinuous, list, pager, spreads, preferredIndex, pages) {
        derivedStateOf {
            if (isContinuous) list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == list.firstVisibleItemIndex }?.key
            else pages.getOrNull(spreads.rawIndex(pager.currentPage, preferredIndex))?.key
        }
    }
    val page = ReaderWindowPolicy.pageAt(pages, visibleIndex, visibleKey)
    // 底栏和章末评论共用同一章节的加载状态，角标取 API 总数，避免重复请求。
    val chapterCommentsViewModel = if (!preview && page != null && commentsFeatureEnabled) {
        services!!.chapterComments(page.chapterUuid)
    } else null
    val chapterCommentsState =
        chapterCommentsViewModel?.uiState?.collectAsStateWithLifecycle()?.value
    var anchor by rememberSaveable { mutableStateOf(savedPosition?.let { "${it.chapter}:image:${it.page}" }) }
    var anchorChapter by rememberSaveable { mutableStateOf(savedPosition?.chapter) }
    var anchorPage by rememberSaveable { mutableIntStateOf(savedPosition?.page ?: 0) }
    var anchorFraction by rememberSaveable { mutableStateOf(savedPosition?.fraction ?: 0.0) }
    val readyImages = remember { mutableStateMapOf<String, Boolean>() }
    val visibleKeys by remember(isContinuous, list, pager, spreads, pages) {
        derivedStateOf {
            if (isContinuous) list.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }.toSet()
            else pager.layoutInfo.visiblePagesInfo.flatMap { spreads.getOrNull(it.index)?.indices.orEmpty() }.map { pages[it].key }.toSet()
        }
    }
    val retainedPageKeys = ReaderWindowPolicy.pageKeys(pages, pages.indexOfFirst { it.key == page?.key }, visibleKeys)
    val latestRetainedPageKeys by rememberUpdatedState(retainedPageKeys)
    androidx.compose.runtime.SideEffect {
        readyImages.keys.toList().filter { it !in retainedPageKeys }.forEach { readyImages.remove(it) }
        services?.comments?.retain(chapters.map { it.uuid }.toSet())
    }
    var restoring by remember { mutableStateOf(false) }
    var restoredPages by remember { mutableStateOf<List<ReaderPageEntry>>(emptyList()) }
    var restoredSpreads by remember { mutableStateOf<List<ReaderSpread>>(emptyList()) }
    var restoredLayout by remember { mutableStateOf<Triple<Boolean, Boolean, ReadingDirection>?>(null) }
    val viewportAnchor = remember { ReaderViewportAnchor() }
    val viewportCorrection = remember { ReaderViewportCorrectionOwner() }
    val currentContinuousMode by rememberUpdatedState(isContinuous)
    var showControls by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var editingInfo by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showCatalog by remember { mutableStateOf(false) }
    var showImageMenu by rememberSaveable { mutableStateOf(false) }
    var selectedSource by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTitle by rememberSaveable { mutableStateOf("") }
    val routeActive = LocalRouteActive.current
    val currentRouteActive by rememberUpdatedState(routeActive)
    val reportingState by owner.lifecycle.currentStateFlow.collectAsState()
    var automatic by remember { mutableStateOf(false) }
    LaunchedEffect(routeActive) {
        if (!routeActive) { viewportCorrection.invalidate(); viewportAnchor.invalidate(); automatic = false; keyboardScrollJob?.cancel() }
    }
    var dragging by remember { mutableStateOf(false) }
    var sliderPreview by remember { mutableFloatStateOf(0f) }
    var pendingChapter by remember { mutableStateOf<String?>(null) }
    ActiveRouteLaunchedEffect(showControls, page?.chapterUuid, commentsAllowed, commentsFeatureEnabled, closedChapters) {
        val current = page ?: return@ActiveRouteLaunchedEffect
        if (showControls && commentsFeatureEnabled && commentsAllowed && current.chapterUuid !in closedChapters) {
            chapterCommentsViewModel?.load(current.chapterUuid)
        }
    }
    ActiveRouteLaunchedEffect(page?.chapterUuid, chapterCommentsState?.closed) {
        if (chapterCommentsState?.closed == true) page?.let { onCloseComments(it.chapterUuid) }
    }
    ActiveRouteLaunchedEffect(commentRefreshVersion, commentsFeatureEnabled) {
        val current = page ?: return@ActiveRouteLaunchedEffect
        if (commentRefreshVersion > 0 && commentsFeatureEnabled && commentsAllowed && current.chapterUuid !in closedChapters) {
            chapterCommentsViewModel?.load(current.chapterUuid, refresh = true)
        }
    }
    val currentAppending by rememberUpdatedState(appending)
    val loader = remember(context, services, tools.imageTimeoutSeconds, preview) {
        if (preview) SingletonImageLoader.get(context) else services!!.imageLoader(tools.imageTimeoutSeconds)
    }
    val pressedVolumeKeys = remember { mutableSetOf<Key>() }
    val sharpenStatuses = remember { mutableStateMapOf<String, Boolean>() }
    androidx.compose.runtime.SideEffect { sharpenStatuses.keys.toList().filter { it !in retainedPageKeys }.forEach { sharpenStatuses.remove(it) } }
    val sharpness = tools.sharpness
    val activeSharpenKeys = if (isContinuous) setOfNotNull(page?.key)
        else spreads.getOrNull(pager.currentPage)?.indices.orEmpty().map { pages[it].key }.toSet()
    val sharpnessApplied = activeSharpenKeys.isNotEmpty() && activeSharpenKeys.all { sharpenStatuses[it] == true }
    val restoreEngine = rememberReaderRestoreEngine()
    val restoreSelection = tools.restoreSelection()
    val qualityAdjustment = remember { ReaderQualityAdjustmentState() }
    val restoreLifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val restoreActive = routeActive && restoreLifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val effectiveRestoreSelection = if (restoreActive) restoreSelection else restoreSelection.copy(mode = ReaderRestoreMode.OFF)
    val restoreStatuses = remember(effectiveRestoreSelection) { mutableStateMapOf<String, ReaderRestoreStatus>() }
    androidx.compose.runtime.SideEffect { restoreStatuses.keys.toList().filter { it !in retainedPageKeys }.forEach { restoreStatuses.remove(it) } }
    val activeRestoreStatuses = activeSharpenKeys.mapNotNull { restoreStatuses[it] }.distinct()
    val displayedSharpness = if (effectiveRestoreSelection.mode != ReaderRestoreMode.OFF) 0f else sharpness
    fun beginQualityAdjustment() {
        val current = page?.takeIf { it.source != null } ?: return
        val zoom = activeZoom
        val leaves = spreads.getOrNull(pager.currentPage)?.visualIndices(dir == ReadingDirection.RIGHT_TO_LEFT).orEmpty()
        val leafIndex = leaves.indexOfFirst { pages[it].key == current.key }
        val focal = if ((!qualityAdjustment.active || !qualityAdjustment.isAttachedTo(zoom)) && zoom != null && !zoom.zoomed && !isContinuous && leaves.size == 2 && leafIndex >= 0) {
            val center = zoom.viewportCenter()
            Offset(center.x * (leafIndex + .5f), center.y)
        } else null
        automatic = false
        showSettings = false
        showControls = false
        qualityAdjustment.begin(current.key, zoom, focal, if (isContinuous) READER_CONTINUOUS_MAX_SCALE else READER_MAX_SCALE)
    }
    fun returnFromQualityAdjustment() {
        qualityAdjustment.finish()
        showSettings = true
    }
    LaunchedEffect(activeZoom) {
        if (qualityAdjustment.active && qualityAdjustment.pageKey == page?.key) beginQualityAdjustment()
    }
    LaunchedEffect(page?.key, restoreActive) {
        if (!restoreActive || qualityAdjustment.pageKey != page?.key) qualityAdjustment.finish()
        if (!restoreActive) restoreEngine.clear()
    }
    LaunchedEffect(restoreSelection.mode, qualityAdjustment.active) {
        if (restoreSelection.mode == ReaderRestoreMode.OFF && !qualityAdjustment.active) restoreEngine.clear()
    }
    DisposableEffect(qualityAdjustment) { onDispose { qualityAdjustment.finish() } }

    // 在旧窗口中确认手势的落点，再把整卷交给 Pager。长卷前插可能超出 Pager 的 key 查找范围。
    LaunchedEffect(incomingChapters, pages, spreads, explicitPosition, layout) {
        if (pagedChapters == incomingChapters) return@LaunchedEffect
        if (!isContinuous && !explicitPosition) {
            snapshotFlow { !pager.isScrollInProgress }.first { it }
            if (!restoring && restoredLayout == layout && restoredPages == pages && restoredSpreads == spreads) {
                settledSpread?.let { spread ->
                    val current = pages[spread.anchor(pages.indexOfFirst { it.key == preferredRawKey })]
                    anchor = current.key
                    anchorChapter = current.chapterUuid
                    anchorPage = current.page
                    anchorFraction = 0.0
                }
            }
        }
        pagedChapters = incomingChapters
    }

    // 追加章节、移除评论页或改变阅读方向时保留当前页的稳定标识。
    suspend fun ensureViewportPosition(): Boolean {
        val requestedChapter = pendingInitialChapter?.value
        val explicit = pendingInitialPage.value
        // 消费跳转后清空 pending 会重启进度监听；已对齐的窗口无需再次滚动。
        if (!restoring && explicit == null && requestedChapter == null &&
            restoredLayout == layout && restoredPages == pages && restoredSpreads == spreads) return true
        viewportCorrection.invalidate()
        viewportAnchor.invalidate()
        if (pages.isEmpty() || (requestedChapter != null && requestedChapter != activeChapterUuid)) return false
        val windowChanged = restoredPages.isNotEmpty() && restoredPages != pages && restoredLayout == layout
        val groupingChanged = restoredSpreads.isNotEmpty() && restoredSpreads != spreads && restoredLayout == layout
        // 预取或横图解码可能在手势中改变分组。等待落定，避免恢复滚动被手势取消后永久阻塞预取。
        if (explicit == null && (isContinuous || windowChanged || groupingChanged) && (list.isScrollInProgress || pager.isScrollInProgress)) {
            snapshotFlow { !list.isScrollInProgress && !pager.isScrollInProgress }.first { it }
            val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == list.firstVisibleItemIndex }
            val settledPage = if (isContinuous) pages.firstOrNull { it.key == item?.key } else {
                val key = pager.layoutInfo.visiblePagesInfo.firstOrNull { it.index == pager.settledPage }?.key
                val previousIndex = restoredSpreads.rawIndexForKey(restoredPages, key,
                    restoredPages.indexOfFirst { it.key == preferredRawKey })
                previousIndex?.let { old ->
                    pages.firstOrNull { it.key == restoredPages[old].key }
                } ?: settledSpread?.takeUnless { windowChanged }?.let { pages[it.anchor(preferredIndex)] }
            }
            settledPage?.let {
                anchor = it.key; anchorChapter = it.chapterUuid; anchorPage = it.page
                anchorFraction = if (isContinuous) ReadingPositionPolicy.fraction(list.firstVisibleItemScrollOffset, item?.size ?: 0) else 0.0
            }
        }
        val target = if (explicit != null) initialTarget
            else resolveReaderPageIndex(pages, anchor, anchorChapter, anchorPage, initial)
        val fraction =
            if (!isContinuous) 0.0 else if (explicit != null) pendingInitialFraction?.value
                ?: 0.0 else anchorFraction
        restoring = true
        preferredRawKey = pages[target].key
        if (isContinuous) {
            val targetKey = pages[target].key
            val positioning = explicit != null || restoredLayout != layout
            if (positioning) selectedContinuousKey = targetKey
            val retainedItem = list.layoutInfo.visibleItemsInfo.firstOrNull {
                it.key == targetKey && readyImages[targetKey] == true
            }
            val measuredSize = retainedItem?.size
            list.scrollToItem(target, if (measuredSize != null) ReadingPositionPolicy.offset(fraction, measuredSize) else 0)
            // 占位图可能令 scrollToItem 在章末提前到达边界。解码使长图变高后需重新定位，
            // 即使请求的是页首，也不能把占位期间的前一页保存成这次恢复结果。
            val clamped = list.firstVisibleItemIndex != target
            if (!preview && pages[target].source != null && measuredSize == null && (fraction > 0 || (positioning && clamped))) {
                val size = snapshotFlow {
                    val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == targetKey }
                    when {
                        !restoring || readyImages[targetKey] == false -> 0
                        item == null -> -1
                        readyImages[targetKey] == true -> item.size
                        else -> null
                    }
                }.first { size ->
                    if (size == -1) list.scrollToItem(target)
                    size != null && size >= 0
                } ?: 0
                if (restoring && size > 0) list.scrollToItem(
                    target,
                    ReadingPositionPolicy.offset(fraction, size)
                )
            }
        } else {
            val targetSpread = spreads.spreadIndex(target)
            pager.scrollToPage(targetSpread)
            snapshotFlow {
                !pager.isScrollInProgress && settledSpread != null && (!restoring || pager.settledPage == targetSpread)
            }.first { it }
        }
        val finalIndex = when {
            restoring -> target
            isContinuous -> visibleIndex.coerceIn(pages.indices)
            else -> settledSpread?.anchor(pages.indexOfFirst { it.key == preferredRawKey }) ?: return false
        }
        val finalPage = pages[finalIndex]
        anchor = finalPage.key; anchorChapter = finalPage.chapterUuid; anchorPage = finalPage.page
        anchorFraction = if (restoring) fraction else if (isContinuous) {
            val size =
                list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == finalIndex }?.size ?: 0
            ReadingPositionPolicy.fraction(list.firstVisibleItemScrollOffset, size)
        } else 0.0
        restoring = false
        restoredPages = pages; restoredSpreads = spreads; restoredLayout = layout
        pendingInitialChapter?.value = null
        pendingInitialFraction?.value = null
        pendingInitialPage.value = null
        if (explicit != null) onInitialPositionConsumed()
        return true
    }
    LaunchedEffect(
        pages, spreads, isContinuous, spreadEnabled, dir, pendingInitialPage.value, pendingInitialChapter?.value, pendingInitialFraction?.value,
        if (pendingInitialChapter?.value != null) activeChapterUuid else null
    ) {
        if (!ensureViewportPosition()) return@LaunchedEffect
        // Placeholder heights and pages seen only while swiping cannot complete a chapter.
        snapshotFlow {
            val index = if (isContinuous) list.firstVisibleItemIndex
                else settledSpread?.anchor(pages.indexOfFirst { it.key == preferredRawKey }) ?: -1
            val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
            Triple(
                index, if (isContinuous) list.firstVisibleItemScrollOffset else 0,
                listOf(
                    item?.size ?: 0, list.layoutInfo.viewportEndOffset,
                    if (list.isScrollInProgress || pager.isScrollInProgress) 1 else 0,
                    if (readyImages[pages.getOrNull(index)?.key] == true && (isContinuous ||
                        spreads.getOrNull(pager.settledPage)?.indices.orEmpty().all { readyImages[pages[it].key] == true || pages[it].source == null })) 1 else 0,
                    list.layoutInfo.visibleItemsInfo.hashCode(),
                    if (routeProgressAllowed(currentRouteActive, reportingState)) 1 else 0,
                    list.layoutInfo.viewportSize.width
                )
            )
        }.collect { (index, scrollOffset, metrics) ->
            if (restoring || !routeProgressAllowed(currentRouteActive, reportingState)) {
                viewportAnchor.invalidate()
                return@collect
            }
            val measuredPage = pages.getOrNull(index)
            val measured = measuredPage?.takeIf { it.source != null && readyImages[it.key] == true }
                ?.let { ReaderViewportSample(it.key, scrollOffset, metrics[0]) }
            val correction = viewportAnchor.observe(metrics[6], measured,
                eligible = readerViewportResizeAllowed(
                    desktopContinuous = services?.platform is DesktopReaderKeyboard && isContinuous,
                    progressAllowed = routeProgressAllowed(currentRouteActive, reportingState),
                    scrolling = metrics[2] != 0,
                    pendingJump = pendingInitialPage.value != null || pendingInitialChapter?.value != null,
                    interactionBusy = dragging || automatic || keyboardScrollJob?.isActive == true))
            if (correction != null) {
                val target = pages.indexOfFirst { it.key == correction.key }
                if (target >= 0 && !list.isScrollInProgress) {
                    var correctionCommitted = false
                    try {
                        correctionCommitted = correctReaderViewport(
                            owner = viewportCorrection,
                            fraction = correction.fraction,
                            eligible = {
                                !restoring && currentContinuousMode &&
                                    routeProgressAllowed(currentRouteActive, reportingState) &&
                                    pendingInitialPage.value == null && pendingInitialChapter?.value == null &&
                                    !list.isScrollInProgress && !dragging && !automatic && keyboardScrollJob?.isActive != true
                            },
                            ensureTargetVisible = {
                                if (list.layoutInfo.visibleItemsInfo.none { it.index == target }) list.scrollToItem(target)
                            },
                            measure = {
                                list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
                                    ?.takeIf { readyImages[correction.key] == true }?.let {
                                        ReaderViewportMeasurement(list.layoutInfo.viewportSize.width, it.size)
                                    }
                            },
                            scroll = { offset -> list.scrollToItem(target, offset) },
                            commit = {
                                anchor = correction.key
                                anchorChapter = pages[target].chapterUuid
                                anchorPage = pages[target].page
                                anchorFraction = correction.fraction
                            })
                    } catch (cancel: CancellationException) {
                        // A higher-priority real scroll may interrupt correction without killing reporting.
                        currentCoroutineContext().ensureActive()
                    }
                    if (!correctionCommitted) {
                        if (!restoring && !viewportCorrection.active) viewportAnchor.invalidate()
                        return@collect
                    }
                    viewportAnchor.invalidate()
                    val settled = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == list.firstVisibleItemIndex }
                    val settledPage = pages.getOrNull(list.firstVisibleItemIndex)
                    viewportAnchor.observe(list.layoutInfo.viewportSize.width,
                        settledPage?.takeIf { it.source != null && readyImages[it.key] == true }?.let {
                            ReaderViewportSample(it.key, list.firstVisibleItemScrollOffset, settled?.size ?: 0)
                        }, !restoring && readerViewportResizeAllowed(
                            services?.platform is DesktopReaderKeyboard && currentContinuousMode,
                            routeProgressAllowed(currentRouteActive, reportingState), list.isScrollInProgress,
                            pendingInitialPage.value != null || pendingInitialChapter?.value != null,
                            dragging || automatic || keyboardScrollJob?.isActive == true))
                    // Never persist the transient old pixel offset against the new image extent.
                    return@collect
                }
            }
            if (!isContinuous && metrics[2] != 0) return@collect
            pages.getOrNull(index)?.let {
                val sameImage = anchor == it.key
                anchor = it.key; anchorChapter = it.chapterUuid; anchorPage = it.page
                if (!sameImage && readyImages[it.key] != true) anchorFraction = 0.0
                if (!isContinuous || readyImages[it.key] == true)
                    anchorFraction = if (isContinuous) ReadingPositionPolicy.fraction(
                        scrollOffset,
                        metrics[0]
                    ) else 0.0
                if (it.source == null) anchorFraction = if (isContinuous) 1.0 else 0.0
                onActivateChapter(it.chapterUuid)
                if (!dragging) sliderPreview = it.page.toFloat()
                if (it.source == null) automatic = false
                val bottomVisible =
                    it.source == null || !isContinuous || list.layoutInfo.visibleItemsInfo.any { item ->
                        val entry = pages.getOrNull(item.index)
                        entry?.chapterUuid == it.chapterUuid && entry.page == it.imageCount - 1 &&
                                entry.source != null && readyImages[entry.key] == true && item.offset + item.size <= metrics[1]
                    }
                val complete = ReadingPositionPolicy.completed(
                    if (isContinuous) it.page else spreads.getOrNull(pager.settledPage)?.indices?.lastOrNull()?.let { raw -> pages[raw].page } ?: it.page,
                    it.imageCount, metrics[2] == 0,
                    bottomVisible && (it.source == null || metrics[3] == 1),
                    continuous = isContinuous
                )
                onPosition(it.chapterUuid, it.page, anchorFraction, complete)
                if (isContinuous && metrics[2] == 0) list.layoutInfo.visibleItemsInfo.forEach { item ->
                    pages.getOrNull(item.index)?.takeIf { entry ->
                        entry.source != null &&
                                readyImages[entry.key] == true && entry.page == entry.imageCount - 1 &&
                                item.offset + item.size <= metrics[1]
                    }?.let { entry -> onCompleted(entry.chapterUuid) }
                }
                if (metrics[2] == 0) onWindowSettled(it.chapterUuid)
            }
        }
    }
    LaunchedEffect(showControls, dragging, sliderPreview) {
        if (showControls && !dragging) {
            delay(5.seconds); showControls = false
        }
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                automatic = false
                pressedVolumeKeys.clear()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val backGestureInProgress = LocalUiPlatform.current?.backDispatcher?.isGestureInProgress == true
    LaunchedEffect(backGestureInProgress) {
        // Back is a user interaction even when its preview keeps this route RESUMED.
        // Cancellation deliberately does not restart automatic reading or flush the route.
        if (backGestureInProgress) automatic = false
    }
    if (routeActive) services?.platform?.KeepScreenOnEffect(automatic)
    ActiveRouteLaunchedEffect(showSettings, showImageMenu, showBookmarks, showCatalog) {
        if (showSettings || showImageMenu || showBookmarks || showCatalog) automatic = false
        else focus.requestFocus()
    }

    ActiveRouteLaunchedEffect(externalModalVisible) {
        if (services?.platform is DesktopReaderKeyboard) {
            if (externalModalVisible) {
                automatic = false
                keyboardScrollJob?.cancel()
            } else if (!showSettings && !showImageMenu && !showBookmarks && !showCatalog) focus.requestFocus()
        }
    }

    fun jump(index: Int, animate: Boolean = false, onSettled: (() -> Unit)? = null): Job = scope.launch {
        if (pages.isEmpty()) return@launch
        val safe = index.coerceIn(pages.indices)
        restoring = false
        preferredRawKey = pages[safe].key
        if (isContinuous) {
            selectedContinuousKey = pages[safe].key
            if (animate && tools.pageAnimation) list.animateScrollToItem(safe) else list.scrollToItem(safe)
        } else {
            if (animate && tools.pageAnimation) pager.animateScrollToPage(spreads.spreadIndex(safe), animationSpec = tween(180)) else pager.scrollToPage(spreads.spreadIndex(safe))
        }
        onSettled?.invoke()
    }

    val continuousDisplayPage by remember(list, pages) {
        derivedStateOf { list.layoutInfo.mostVisiblePage(pages, selectedContinuousKey) }
    }
    suspend fun scrollContinuousBy(delta: Float) {
        selectedContinuousKey = null
        if (tools.pageAnimation) list.animateScrollBy(delta) else list.scrollBy(delta)
    }
    fun nextChapter(from: ReaderPageEntry? = page, manual: Boolean = true) {
        val current = chapters.firstOrNull { it.uuid == from?.chapterUuid }
        val next = current?.content?.nextUuid
        val target = pages.indexOfFirst { it.chapterUuid == next && it.source != null }
        if (target >= 0) {
            pageTurnFeedbackJob?.cancel()
            pageTurnFeedbackJob = jump(target, onSettled = if (manual) feedback::comicPage else null)
            return
        }
        if (manual) {
            if (next != null && tools.continuousChapters || hasNextChapter) feedback.comicPage()
            else feedback.boundary()
        }
        if (next != null && tools.continuousChapters) {
            pendingChapter = next; onAppendNext(true)
        } else if (hasNextChapter) {
            onNextChapter()
        } else toast.showToast("已是最后一章")
    }

    fun previousChapter(from: ReaderPageEntry? = page) {
        val current = chapters.firstOrNull { it.uuid == from?.chapterUuid }
        val previous = current?.content?.prevUuid
        val target = pages.indexOfFirst { it.chapterUuid == previous && it.source != null }
        if (target >= 0) {
            pageTurnFeedbackJob?.cancel()
            pageTurnFeedbackJob = jump(target, onSettled = feedback::comicPage)
            return
        }
        if (hasPrevChapter) {
            feedback.comicPage()
            onPrevChapter()
        } else toast.showToast("已是第一章")
    }

    fun turnPage(forward: Boolean) {
        val step = if (forward) 1 else -1
        if (!isContinuous) {
            val target = spreads.getOrNull(pager.currentPage + step)?.indices?.first()
            if (target != null) {
                pageTurnFeedbackJob?.cancel()
                pageTurnFeedbackJob = jump(target, true, onSettled = feedback::comicPage)
            } else if (forward) nextChapter() else previousChapter()
            return
        }
        val current = continuousDisplayPage ?: return
        val adjacent = pages.indexOf(current) + step
        val remaining = list.layoutInfo.chapterEdgeScroll(current, pages.getOrNull(adjacent), forward)
        if (remaining != 0f) {
            pageTurnFeedbackJob?.cancel()
            pageTurnFeedbackJob = scope.launch {
                scrollContinuousBy(remaining)
                feedback.comicPage()
            }
            return
        }
        val target = pages.getOrNull(adjacent)
        if (target == null) {
            if (forward) nextChapter(current) else previousChapter(current)
        } else if (!forward && list.layoutInfo.visibleItemsInfo.any {
                it.key == target.key && it.offset >= list.layoutInfo.viewportStartOffset && it.offset + it.size <= list.layoutInfo.viewportEndOffset
            }) {
            // 上一页已完整可见，只变更选中页，避免将它向上滚动而让画面朝相反方向移动。
            pageTurnFeedbackJob?.cancel()
            feedback.comicPage()
            selectedContinuousKey = target.key
        } else {
            pageTurnFeedbackJob?.cancel()
            pageTurnFeedbackJob = jump(adjacent, true, onSettled = feedback::comicPage)
        }
    }
    LaunchedEffect(pages, pendingChapter) {
        val uuid = pendingChapter ?: return@LaunchedEffect
        val target = pages.indexOfFirst { it.chapterUuid == uuid && it.source != null }
        if (target >= 0) {
            pendingChapter = null; jump(target)
        }
    }
    // 只对完成布局与锚点恢复的停稳页面预取；中间下标不能触发章节加载。
    val windowRestored = restoredLayout == layout && restoredPages == pages && restoredSpreads == spreads
    val boundaryPage = if (windowRestored && !restoring && !explicitPosition && chapters == incomingChapters &&
        !pager.isScrollInProgress && !list.isScrollInProgress
    ) {
        if (isContinuous) page else settledSpread?.let { pages[it.anchor(preferredIndex)] }?.takeIf { it.key == anchor }
    } else null
    var displayReadySpreadKey by remember { mutableStateOf<String?>(null) }
    var lastDisplayedPosition by remember { mutableStateOf<ReaderDisplayedPosition?>(null) }
    // 手势中预取相邻章节或重新配页时，恢复协程会等待停稳；已测量并可绘制的页码仍可更新。
    val windowReadyForDisplay = windowRestored ||
        ((if (isContinuous) list.isScrollInProgress else pager.isScrollInProgress) &&
            lastDisplayedPosition?.page?.let { previous -> pages.any { it.key == previous.key } } == true)
    val measuredPosition = if (!restoring && windowReadyForDisplay && restoredLayout == layout && !explicitPosition
    ) {
        if (isContinuous) {
            continuousDisplayPage?.let { ReaderDisplayedPosition(it, null) }
        } else {
            // 页码跟随已占据当前视口的分组；历史记录仍等待手势结束。
            val index = pager.currentPage
            val key = pager.layoutInfo.visiblePagesInfo.firstOrNull { it.index == index }?.key
            spreads.getOrNull(index)?.displayedPosition(pages, key, displayReadySpreadKey, preferredIndex)
        }
    } else null
    if (measuredPosition != null) androidx.compose.runtime.SideEffect { lastDisplayedPosition = measuredPosition }
    val displayedPosition = measuredPosition ?: lastDisplayedPosition?.takeIf { previous ->
        if (pendingInitialPage.value != null) pages.getOrNull(initialTarget)?.key == previous.page.key
        else pages.any { it.key == previous.page.key }
    }
    val displayedPage = displayedPosition?.page
    ActiveRouteLaunchedEffect(
        boundaryPage?.key,
        chapters.lastOrNull()?.uuid,
        chapters.lastOrNull()?.content?.nextUuid,
        chapters.size,
        tools.continuousChapters,
        tools.preloadPages
    ) {
        val current = boundaryPage ?: return@ActiveRouteLaunchedEffect
        if (tools.continuousChapters && current.chapterUuid == chapters.lastOrNull()?.uuid &&
            current.page >= current.imageCount - maxOf(tools.preloadPages, 1)
        ) onAppendNext(false)
    }
    ActiveRouteLaunchedEffect(boundaryPage?.key, chapters.firstOrNull()?.uuid, chapters.firstOrNull()?.content?.prevUuid, chapters.size, tools.continuousChapters, tools.preloadPages) {
        val current = boundaryPage ?: return@ActiveRouteLaunchedEffect
        if (tools.continuousChapters && current.chapterUuid == chapters.firstOrNull()?.uuid &&
            current.source != null && current.page <= maxOf(tools.preloadPages, 1)) onPrependPrevious(false)
    }
    val preloadAfter = if (isContinuous) visibleIndex else spreads.getOrNull(pager.currentPage)?.indices?.lastOrNull() ?: visibleIndex
    DisposableEffect(routeActive, preloadAfter, page?.key, pages, loader, tools.preloadPages) {
        val jobs =
            if (preview || !routeActive) emptyList() else pages.asSequence().drop(preloadAfter + 1).filter { it.source != null }
                .take(tools.preloadPages).map { next ->
                    loader.enqueue(
                        ImageRequest.Builder(context)
                            .data(next.source?.let(::readerImageData))
                            .size(512).build()
                    )
                }.toList()
        onDispose { jobs.forEach { it.dispose() } }
    }

    // 每次只运行一条自动阅读协程；触摸、菜单、拖进度条及评论页立即暂停。
    ActiveRouteLaunchedEffect(automatic, isContinuous, pages, spreads, tools.autoIntervalSeconds, tools.pageAnimation) {
        if (!automatic) return@ActiveRouteLaunchedEffect
        while (automatic) {
            delay(tools.autoIntervalSeconds.seconds)
            if (!currentRouteActive) break
            val index = if (isContinuous) list.firstVisibleItemIndex else spreads.rawIndex(pager.currentPage, pages.indexOfFirst { it.key == preferredRawKey })
            val current = pages.getOrNull(index) ?: break
            if (current.source == null) {
                automatic = false; break
            }
            if (isContinuous) {
                val height = list.layoutInfo.viewportEndOffset - list.layoutInfo.viewportStartOffset
                val before = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
                selectedContinuousKey = null
                list.animateScrollBy(height * 0.75f, tween(900, easing = LinearEasing))
                if (list.layoutInfo.visibleItemsInfo.any { pages.getOrNull(it.index)?.source == null }) {
                    automatic = false
                    break
                }
                if (before == (list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)) {
                    if (currentAppending) continue
                    automatic = false
                    if (hasNextChapter) nextChapter(pages.lastOrNull(), manual = false)
                }
            } else if (pager.currentPage < spreads.lastIndex) {
                val next = pager.currentPage + 1
                preferredRawKey = null
                if (tools.pageAnimation) pager.animateScrollToPage(next, animationSpec = tween(180)) else pager.scrollToPage(next)
            }
            else {
                if (currentAppending) continue
                automatic = false
                if (hasNextChapter) nextChapter(manual = false)
            }
        }
    }

    val desktopZoomed = services?.platform is DesktopReaderKeyboard && activeZoom?.zoomed == true
    BackHandler(enabled = qualityAdjustment.active, isTransient = true) { returnFromQualityAdjustment() }
    BackHandler(enabled = !editingInfo && !qualityAdjustment.active && (showControls || desktopZoomed) && !showSettings && !showImageMenu && !showBookmarks && !showCatalog,
        isTransient = true) {
        qualityAdjustment.finish()
        if (desktopZoomed) activeZoom?.reset()
        showControls = false
    }
    val nested = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) selectedContinuousKey = null
                return Offset.Zero
            }
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .readerContextClick(
                enabled = routeActive && !externalModalVisible && !showSettings && !editingInfo && !qualityAdjustment.active &&
                    !showImageMenu && !showBookmarks && !showCatalog && !restoring
            ) {
                automatic = false
                keyboardScrollJob?.cancel()
                showSettings = true
            }
            .focusRequester(focus)
            .readerSpreadKeyboard(
                enabled = !isContinuous,
                blocked = editingInfo || showSettings || qualityAdjustment.active || showImageMenu || showBookmarks || showCatalog || restoring || !routeActive || externalModalVisible,
                rtl = dir == ReadingDirection.RIGHT_TO_LEFT, zoom = activeZoom,
                pageScroll = activePageScroll,
                animateScroll = tools.pageAnimation,
                onInteraction = { automatic = false }, onForward = { turnPage(true) }, onBackward = { turnPage(false) }
            )
            .readerKeyboardNavigation(
                enabled = isContinuous && services?.platform is DesktopReaderKeyboard,
                direction = dir,
                blocked = editingInfo || !routeActive || externalModalVisible || showSettings || qualityAdjustment.active || showImageMenu || showBookmarks || showCatalog || restoring || viewportCorrection.active
            ) { command ->
                showControls = false
                automatic = false
                if (command.movement == ReaderKeyboardMovement.PAGE) {
                    turnPage(command.forward)
                } else if (keyboardScrollJob?.isActive != true) {
                    if (command.forward && !list.canScrollForward || !command.forward && !list.canScrollBackward) turnPage(command.forward)
                    else keyboardScrollJob = scope.launch {
                        val viewport = (list.layoutInfo.viewportEndOffset - list.layoutInfo.viewportStartOffset).coerceAtLeast(0)
                        val distance = if (command.movement == ReaderKeyboardMovement.SMALL_SCROLL) keyboardStep else viewport * 0.9f
                        val delta = if (command.forward) distance else -distance
                        scrollContinuousBy(delta)
                    }
                }
            }
            .onFocusChanged { if (!it.isFocused) pressedVolumeKeys.clear() }
            .onPreviewKeyEvent { event ->
                if (!routeActive || editingInfo || qualityAdjustment.active || showSettings || showImageMenu || showBookmarks || showCatalog || externalModalVisible || !tools.volumeKeys || (event.key != Key.VolumeUp && event.key != Key.VolumeDown)) false
                else {
                    if (event.type == KeyEventType.KeyUp) pressedVolumeKeys.remove(event.key)
                    if (event.type == KeyEventType.KeyDown && pressedVolumeKeys.add(event.key)) {
                        automatic = false
                        turnPage(event.key == Key.VolumeDown)
                    }
                    true
                }
            }
            .focusable()
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalReaderSharpness provides displayedSharpness,
            LocalReaderCtrlWheelPinchSteps provides services?.platform?.ctrlWheelPinchStepsPerDoubling,
            LocalReaderRestoreEngine provides restoreEngine,
            LocalReaderRestoreSelection provides effectiveRestoreSelection,
            LocalReaderRestoreStatus provides { key, status -> restoreStatuses[key] = status },
            LocalReaderSharpenStatus provides { key, applied -> sharpenStatuses[key] = applied }) {
        ReaderContent(
            pages = pages, spreads = spreads,
            pageShapes = widePages,
            onSpreadDisplayReady = { displayReadySpreadKey = it },
            modifier = Modifier.drawWithContent {
                // 重排后旧下标可能指向别组，等锚点所在组完成测量再绘制。
                val expectedIndex = when {
                    isContinuous || pages.isEmpty() || pager.isScrollInProgress -> -1
                    restoredPages.isEmpty() && pendingInitialPage.value != null -> initialTarget
                    restoredPages.isEmpty() -> pages.indexOfFirst { it.key == anchor }.takeIf { it >= 0 } ?: initialTarget
                    restoredPages != pages || restoredSpreads != spreads -> pages.indexOfFirst { it.key == anchor }
                    else -> -1
                }
                val expectedKey = if (expectedIndex < 0) null else spreads[spreads.spreadIndex(expectedIndex)].key(pages)
                if (expectedKey == null || pager.layoutInfo.visiblePagesInfo.any {
                    it.index == pager.currentPage && it.key == expectedKey
                }) drawContent()
            },
            onDimensions = { key, width, height ->
                val wide = readerWideImage(width, height)
                if (widePages[key] != wide) widePages[key] = wide
            },
            onZoomAvailable = { activeZoom = it },
            onPageScrollAvailable = { activePageScroll = it },
            isContinuous = isContinuous,
            isRtl = dir == ReadingDirection.RIGHT_TO_LEFT,
            contentScale = PageScale.fromName(pageScale).toContentScale(),
            pagerState = pager,
            listState = list,
            continuousNestedScrollConnection = nested,
            // Local function references compare equal even when their captured page window changes.
            // Lambdas let rememberUpdatedState in the gesture modifiers receive the new window.
            onForward = { turnPage(true) },
            onBackward = { turnPage(false) },
            onShowMenu = { if (!qualityAdjustment.active) showControls = !showControls },
            onImageLongPress = { selected ->
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                qualityAdjustment.finish()
                automatic = false; selectedSource = selected.source
                selectedTitle =
                    "${selected.chapterName} - 第${selected.page + 1}页"; showImageMenu = true
            },
            onBottomAreaTap = { if (!qualityAdjustment.active) showControls = !showControls },
            imageLoader = loader,
            imageQuality = services?.platform?.imageQuality,
            qualityAdjusting = qualityAdjustment.active,
            tools = tools,
            onUserInteraction = { focus.requestFocus(); viewportCorrection.invalidate(); viewportAnchor.invalidate(); automatic = false; pendingChapter = null; restoring = false },
            onImageReady = { if (it in latestRetainedPageKeys) readyImages[it] = true },
            onImageError = { if (it in latestRetainedPageKeys) readyImages[it] = false },
            trackedPageKeys = retainedPageKeys,
            commentContent = { comment ->
                ReaderChapterComments(
                    comment,
                    comicPathWord = shareComicPathWord.orEmpty(),
                    onClosed = { onCloseComments(comment.chapterUuid) },
                    onShowControls = { showControls = !showControls },
                    refreshVersion = commentRefreshVersion,
                    modifier = Modifier.fillMaxSize(),
                    viewModel = services!!.chapterComments(comment.chapterUuid),
                    commentsViewModel = services.inlineComments(comment.chapterUuid),
                    paged = !isContinuous,
                    rtl = dir == ReadingDirection.RIGHT_TO_LEFT,
                    onForward = { automatic = false; turnPage(true) },
                    onBackward = { automatic = false; turnPage(false) }
                )
            })
        }
        AnimatedVisibility(
            showControls && !qualityAdjustment.active,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            val pairingTarget = if (spreadEnabled && measuredPosition != null) readerQuickPairingTarget(
                pages, spreads.getOrNull(pager.currentPage), tools.pairingRestarts,
                widePages.filterValues { it }.keys
            ) else null
            val pairingChapter = page?.chapterUuid
            val pairingUndo = pairingTarget != null && pairingTarget in tools.pairingRestarts[pairingChapter].orEmpty()
            ReaderTopBar(
                displayedPage?.chapterName ?: chapterName,
                page?.let { current -> bookmarks.any { it.chapterUuid == current.chapterUuid && it.page == current.page } }
                    ?: false,
                onBack = onBack, onBookmark = {
                    if (page?.source == null) toast.showToast("返回图片页后可添加书签")
                    else onToggleBookmark(page.chapterUuid, page.page, anchorFraction)
                }, onSettings = { showSettings = true },
                onAdjustPairing = if (spreadEnabled) ({
                    if (pairingTarget != null && pairingChapter != null) {
                        automatic = false
                        onToolsChange { current ->
                            val boundaries = current.pairingRestarts[pairingChapter].orEmpty()
                            val updated = if (pairingTarget in boundaries) boundaries - pairingTarget
                                else (boundaries + pairingTarget).distinct().sorted()
                            current.copy(pairingRestarts = if (updated.isEmpty()) current.pairingRestarts - pairingChapter
                                else current.pairingRestarts + (pairingChapter to updated))
                        }
                        if (pairingUndo) {
                            toast.showToast("已撤销第 ${pairingTarget + 1} 页的配页调整")
                        } else {
                            toast.showSnackbar("已从第 ${pairingTarget + 1} 页重新配对", "撤销") {
                                onToolsChange { current ->
                                    val boundaries = current.pairingRestarts[pairingChapter].orEmpty()
                                    val restored = boundaries - pairingTarget
                                    current.copy(pairingRestarts = if (restored.isEmpty()) current.pairingRestarts - pairingChapter
                                        else current.pairingRestarts + (pairingChapter to restored))
                                }
                            }
                        }
                    }
                }) else null,
                pairingEnabled = pairingTarget != null && !restoring && !dragging && !pager.isScrollInProgress,
                pairingUndo = pairingUndo,
                shareTarget = page?.let { current ->
                    shareComicPathWord?.let { comic ->
                        ShareTarget.chapter(comic, current.chapterUuid, current.chapterName)
                    }
                })
        }
        if (editingInfo || (!showControls && !qualityAdjustment.active && displayedPage?.source != null)) {
            val current = displayedPage ?: page
            val pageLabel = current?.let {
                readerRestingPageLabel(displayedPosition?.rangeLabel ?: (it.page + 1).coerceAtMost(it.imageCount).toString(), it.imageCount)
            }.orEmpty()
            ReaderLiveInfoOverlay(
                current?.chapterName ?: chapterName, pageLabel, tools.readingInfo, services?.platform,
                deviceStatusActive = routeActive && reportingState.isAtLeast(Lifecycle.State.RESUMED),
                onFinishEdit = if (editingInfo) { draft ->
                    if (draft != tools.readingInfo) onToolsChange { it.copy(readingInfo = draft) }
                    editingInfo = false
                } else null
            )
        }
        AnimatedVisibility(
            showControls && !qualityAdjustment.active && displayedPage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            fun sliderTarget() = pages.indexOfFirst {
                it.chapterUuid == displayedPage?.chapterUuid && it.source != null && it.page == sliderPreview.roundToInt()
            }
            ReaderBottomBar(
                displayedPage?.imageCount ?: 0,
                if (dragging) sliderPreview else displayedPage?.page?.toFloat() ?: 0f,
                visiblePageLabel = displayedPosition?.rangeLabel.takeUnless { dragging },
                previewRangeLabel = if (dragging && spreadEnabled) sliderTarget().takeIf { it >= 0 }?.let { target ->
                    spreads.getOrNull(spreads.spreadIndex(target))?.rawPageRange(pages)
                } else null,
                onSliderValueChange = { automatic = false; dragging = true; sliderPreview = it },
                onSliderValueChangeFinished = {
                    dragging = false
                    val target = sliderTarget()
                    if (target >= 0) jump(target)
                },
                onPrevious = { automatic = false; previousChapter() },
                onNext = { automatic = false; nextChapter() },
                onCatalog = { automatic = false; showCatalog = true; onLoadCatalog() },
                onBookmarks = { automatic = false; showBookmarks = true },
                onComments = { automatic = false; page?.let { onComments(it.chapterUuid) } },
                commentsEnabled = commentsAllowed && page?.chapterUuid !in closedChapters,
                commentCount = chapterCommentsState?.page?.total,
                showCommentsAction = commentsFeatureEnabled,
                autoRunning = automatic,
                onAuto = {
                    if (page?.source == null) toast.showToast("返回图片页后可开始自动阅读")
                    else {
                        automatic = !automatic; showControls = false
                    }
                })
        }
        if (qualityAdjustment.active) ReaderQualityPreviewPanel(
            onBack = ::returnFromQualityAdjustment,
            modifier = if (viewportWidth >= 900.dp)
                Modifier.align(Alignment.CenterEnd).padding(16.dp).width(420.dp)
                    .heightIn(max = (viewportHeight - 32.dp).coerceAtLeast(120.dp))
            else Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).widthIn(max = 460.dp).fillMaxWidth()
                .heightIn(max = (viewportHeight * .7f).coerceAtLeast(120.dp))
        ) {
            ReaderQualityControls(tools, restoreEngine.unavailableReason, activeRestoreStatuses, onToolsChange,
                sharpnessStatus = if (sharpness > 0f && readerSharpnessAvailable()) {
                    if (activeSharpenKeys.any { sharpenStatuses[it] == false }) "当前部分图片未应用锐化（图片过大或渲染不可用）"
                    else if (sharpnessApplied) "当前图片已启用锐化" else "等待当前图片加载"
                } else null)
        }
        if (appending) ReaderOverlayText(
            "正在加载下一章…", color = Color.White, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(12.dp)
        )
    }
    val currentFirstPageSingle by rememberUpdatedState(firstPageSingle)
    val hasImageCutout = readerImageCutout() != null
    if (showSettings) ReaderSettingsDialog(
        dir,
        PageScale.fromName(pageScale),
        ScreenOrientationSetting.fromName(screenOrientation),
        onReadingDirectionChange = { onReadingDirectionChange(it.name) },
        onPageScaleChange = { onPageScaleChange(it.name) },
        onScreenOrientationChange = { onScreenOrientationChange(it.name) },
        onResetPreferences = onResetPreferences,
        onDismiss = { showSettings = false },
        leadingSettings = {
            ReaderSpreadOptions(tools, onToolsChange, page?.chapterUuid, page?.page ?: 0,
                page?.imageCount ?: 0, spreadEnabled, isContinuous, tools.pageLayout, onPageLayoutChange)
            if (hasImageCutout) ReaderSettingSwitch(Icons.Outlined.AspectRatio, "漫画避让屏幕挖孔", tools.avoidImageCutout,
                first = false, last = false) { enabled -> onToolsChange { it.copy(avoidImageCutout = enabled) } }
        },
        onQualitySelected = { beginQualityAdjustment() },
        qualityEnabled = page?.source != null,
        onInfoSelected = {
            automatic = false
            keyboardScrollJob?.cancel()
            showSettings = false
            showControls = false
            editingInfo = true
        },
        pageLayout = tools.pageLayout,
        turnSettings = { ReaderToolsOptions(tools, onToolsChange) },
        loadingSettings = { ReaderLoadingOptions(tools, onToolsChange) },
        pairingSettings = {
            val current = displayedPage ?: page
            ReaderPairingOption(tools, onToolsChange, current?.chapterUuid, current?.page ?: 0,
                current?.imageCount ?: 0, { currentFirstPageSingle }, onFirstPageSingleChange, chapterName = current?.chapterName)
        },
        helpSettings = { ReaderOperationHelp() })
    if (showBookmarks) {
        val group = chapters.firstOrNull { it.uuid == displayedPage?.chapterUuid }?.group
        ReaderBookmarksDialog(bookmarks, onSelect = { mark ->
            showBookmarks = false
            onBookmarkSelected(mark)
        }, onDismiss = { showBookmarks = false },
            isCurrentPage = { mark -> displayedPosition?.containsBookmark(mark, group) == true })
    }
    if (showCatalog) ReaderCatalogDialog(
        catalog, page?.chapterUuid.orEmpty(),
        onSelect = { showCatalog = false; onSelectCatalog(it) },
        onRetry = onLoadCatalog, onDismiss = { showCatalog = false })
    if (showImageMenu) ReaderImageActionDialog(
        metadataText(selectedTitle), selectedSource,
        onRefresh = { showImageMenu = false; onRefresh() }, onDismiss = { showImageMenu = false },
        viewModel = services!!.imageActions,
        platform = services.platform
    )
}

// ── Previews ──────────────────────────────────────────────────────

@Preview(showBackground = true, name = "阅读器 - 加载中")
@Composable
private fun ReaderLoadingPreview() {
    CopyManga_NeoTheme {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            CircularWavyProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        }
    }
}

@Preview(showBackground = true, name = "阅读器 - 加载失败")
@Composable
private fun ReaderErrorPreview() {
    CopyManga_NeoTheme {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            Text(
                "加载失败：网络连接超时",
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp)
            )
        }
    }
}

@Preview(showBackground = true, name = "阅读器 - 阅读内容")
@Composable
private fun ReaderSuccessContentPreview() {
    CopyManga_NeoTheme {
        val mock =
            remember { (1..5).map { "https://devtool.tech/api/placeholder/500/700?bgColor=%23653356&fontSize=100" } }
        ReaderSuccessContent(
            images = mock,
            chapterName = "第 128 话",
            readingDirection = "RIGHT_TO_LEFT",
            pageScale = "FIT_SCREEN",
            screenOrientation = "SYSTEM_DEFAULT",
            onPrevChapter = {},
            onNextChapter = {},
            hasPrevChapter = true,
            hasNextChapter = true,
            onRefresh = {},
            onReadingDirectionChange = {},
            onPageScaleChange = {},
            onScreenOrientationChange = {},
            pendingInitialPage = remember { mutableStateOf(null) }
        )
    }
}
