package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import com.rchdliang.copymanga_neo.multiplatform.ui.components.coverImageModel
import com.rchdliang.copymanga_neo.multiplatform.ui.components.RouteImageScope
import com.rchdliang.copymanga_neo.multiplatform.ui.components.routeImageModel
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.pager.PagerDefaults
import com.rchdliang.copymanga_neo.multiplatform.ui.components.mouseDragScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import coil3.compose.LocalPlatformContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImagePainter
import coil3.compose.SubcomposeAsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.rchdliang.copymanga_neo.multiplatform.resources.Res
import com.rchdliang.copymanga_neo.multiplatform.resources.preview_reader_page
import com.rchdliang.copymanga_neo.domain.model.ReaderToolsSettings
import com.rchdliang.copymanga_neo.multiplatform.ui.preview.PreviewImage
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun readerImageCutout(): PaddingValues? {
    val padding = WindowInsets.displayCutout.asPaddingValues()
    return padding.takeIf {
        it.calculateTopPadding() > 0.dp || it.calculateBottomPadding() > 0.dp ||
            it.calculateLeftPadding(LayoutDirection.Ltr) > 0.dp || it.calculateRightPadding(LayoutDirection.Ltr) > 0.dp
    }
}

/** 图片页与章末评论页共享稳定索引，评论页独立处理触摸和滚动。 */
@Composable
internal fun ReaderContent(
    pages: List<ReaderPageEntry>,
    spreads: List<ReaderSpread>,
    onDimensions: (String, Float, Float) -> Unit,
    onZoomAvailable: (ReaderZoomState) -> Unit,
    isContinuous: Boolean,
    isRtl: Boolean,
    contentScale: ContentScale,
    pagerState: PagerState,
    listState: LazyListState,
    continuousNestedScrollConnection: NestedScrollConnection,
    onForward: () -> Unit,
    onBackward: () -> Unit,
    onShowMenu: () -> Unit,
    onImageLongPress: (ReaderPageEntry) -> Unit,
    onBottomAreaTap: () -> Unit,
    imageLoader: ImageLoader,
    tools: ReaderToolsSettings,
    onUserInteraction: () -> Unit,
    commentContent: @Composable (ReaderPageEntry) -> Unit,
    modifier: Modifier = Modifier,
    onImageReady: (String) -> Unit = {},
    trackedPageKeys: Set<String> = pages.map { it.key }.toSet(),
    imageQuality: ReaderImageQuality? = null,
    qualityAdjusting: Boolean = false,
    pageShapes: Map<String, Boolean>? = null,
    onPageScrollAvailable: (ScrollState?) -> Unit = {},
    onSpreadDisplayReady: (String) -> Unit = {},
    onImageError: (String) -> Unit = {},
) {
    val zoomScope = rememberCoroutineScope()
    val currentInteraction by rememberUpdatedState(onUserInteraction)
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    currentInteraction()
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                    } while (event.changes.any { it.pressed })
                }
            }) {
        if (pages.isEmpty()) {
            Text("暂无图片", color = Color.White, modifier = Modifier.align(Alignment.Center))
        } else if (isContinuous) {
            val insets = if (tools.avoidImageCutout) WindowInsets.displayCutout else WindowInsets(0)
            val edges = insets.asPaddingValues()
            val zoom = remember { ReaderZoomState() }
            androidx.compose.runtime.SideEffect { onZoomAvailable(zoom) }
            SideEffect { onPageScrollAvailable(null) }
            var height by remember { mutableIntStateOf(0) }
            val visibleIndex by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex } }
            DisposableEffect(zoom) { onDispose { zoom.stopFling() } }
            LaunchedEffect(pages.getOrNull(visibleIndex)?.key) {
                if (pages.getOrNull(visibleIndex)?.source == null) zoom.reset()
            }
            fun touchedPage(y: Float): ReaderPageEntry? {
                val center = height / 2f
                val sceneY = (y - center - zoom.offset.y) / zoom.scale + center + listState.layoutInfo.viewportStartOffset
                val item = listState.layoutInfo.visibleItemsInfo.firstOrNull {
                    sceneY >= it.offset && sceneY < it.offset + it.size
                }
                return item?.let { pages.getOrNull(it.index) }
            }
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .onSizeChanged {
                        height = it.height; zoom.updateViewport(it)
                    }
                    .readerWheelZoom(
                        zoom, imageQuality != null, READER_CONTINUOUS_MAX_SCALE, onUserInteraction,
                        enabledAt = { touchedPage(it.y)?.source != null }
                    )
                    .readerImageZoomable(
                        zoom, zoomScope, !qualityAdjusting, READER_CONTINUOUS_MAX_SCALE,
                        isContentScrolling = { listState.isScrollInProgress },
                        enabledAt = { touchedPage(it.y)?.source != null })
                    .readerTapGestures(
                        isRtl = false,
                        isContinuous = true,
                        onForward = if (qualityAdjusting) onShowMenu else onForward,
                        onBackward = if (qualityAdjusting) onShowMenu else onBackward,
                        onShowMenu = onShowMenu,
                        onLongPress = { position ->
                            touchedPage(position.y)?.takeIf { it.source != null }
                                ?.let(onImageLongPress)
                        },
                        onBottomAreaTap = onBottomAreaTap,
                        onDoubleTap = {
                            if (touchedPage(it.y)?.source != null) zoom.toggleZoom(
                                it,
                                READER_CONTINUOUS_MAX_SCALE
                            )
                        },
                        allowTap = zoom::allowTap
                    )
            ) {
                val viewportHeight = maxHeight
                LazyColumn(
                    contentPadding = PaddingValues(
                        top = if (pages.first().source != null) edges.calculateTopPadding() else 0.dp,
                        bottom = if (pages.last().source != null) edges.calculateBottomPadding() else 0.dp
                    ),
                    state = listState, userScrollEnabled = !qualityAdjusting, modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoom.scale; scaleY = zoom.scale
                            translationX = zoom.offset.x; translationY = zoom.offset.y
                        }
                        .nestedScroll(continuousNestedScrollConnection)
                        .mouseDragScroll(listState, Orientation.Vertical, enabled = !qualityAdjusting)
                ) {
                    itemsIndexed(pages, key = { _, page -> page.key }) { index, page ->
                        if (page.source == null) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(viewportHeight)
                            ) { commentContent(page) }
                        } else ReaderImageItem(
                            page.page, page.source,
                            if (contentScale == ContentScale.FillHeight) ContentScale.FillWidth else contentScale, true,
                            index == visibleIndex, false, zoomState = zoom,
                            imageLoader = imageLoader,
                            imageQuality = imageQuality,
                            enhancementPageKey = page.key,
                            tools = tools,
                            onReady = { onImageReady(page.key) },
                            onImageError = { onImageError(page.key) },
                            trackReadiness = page.key in trackedPageKeys,
                            modifier = Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal))
                        )
                    }
                }
            }
        } else {
            ReaderSpreadContent(pages, spreads, pagerState, isRtl, contentScale, imageLoader, tools,
                onForward, onBackward, onShowMenu, onImageLongPress, onUserInteraction,
                onImageReady, onDimensions, onZoomAvailable, commentContent, imageQuality, onPageScrollAvailable, pageShapes, onSpreadDisplayReady)
        }
    }
}

@Composable
internal fun ReaderImageItem(
    pageNumber: Int,
    path: String,
    contentScale: ContentScale,
    isContinuous: Boolean,
    isActivePage: Boolean,
    enableZoom: Boolean,
    zoomState: ReaderZoomState = remember(path) { ReaderZoomState() },
    isContentScrolling: () -> Boolean = { false },
    imageLoader: ImageLoader,
    tools: ReaderToolsSettings,
    imageQuality: ReaderImageQuality? = null,
    onReady: () -> Unit = {},
    onDimensions: (Float, Float) -> Unit = { _, _ -> },
    trackReadiness: Boolean = true,
    enhancementPageKey: String = path,
    imageAlignment: Alignment = Alignment.Center,
    onImageError: () -> Unit = {},
    paired: Boolean = false,
    wrapImageHeight: Boolean = isContinuous,
    modifier: Modifier = Modifier,
) {
    if (LocalInspectionMode.current) {
        PreviewImage(
            contentDescription = null,
            drawable = Res.drawable.preview_reader_page,
            contentScale = contentScale,
                alignment = imageAlignment,
            modifier = if (wrapImageHeight) modifier.fillMaxWidth() else modifier.fillMaxSize()
        )
        return
    }
    val context = LocalPlatformContext.current
    var retryKey by rememberSaveable(path) { mutableIntStateOf(0) }
    val data: Any = readerImageData(path)
    var automaticRetries by remember(path) { mutableIntStateOf(0) }
    var lastSuccess by remember(data, retryKey) { mutableStateOf<AsyncImagePainter.State.Success?>(null) }

    val zoomScope = rememberCoroutineScope()

    // 离开当前页时重置缩放，回到默认显示
    LaunchedEffect(zoomState, isActivePage, enableZoom) {
        if (enableZoom && !isActivePage) {
            zoomState.reset()
        }
    }

    val imageModifier = if (wrapImageHeight) Modifier.fillMaxWidth() else Modifier.fillMaxSize()
    val placeholderModifier = if (wrapImageHeight) {
        Modifier
            .fillMaxWidth()
            .height(300.dp)
    } else {
        Modifier.fillMaxSize()
    }

    ReaderImageRequestLayout(
        imageQuality,
        zoomState.scale,
        modifier.then(imageModifier)
    ) { decodeOptions ->
        val request = remember(data, retryKey, decodeOptions) {
            ImageRequest.Builder(context)
                .data(data)
                .memoryCacheKeyExtra("retry_hash", retryKey.toString())
                .diskCachePolicy(if (retryKey > 0) CachePolicy.WRITE_ONLY else CachePolicy.ENABLED)
                .apply { decodeOptions.applyTo(this) }
                .build()
        }
        RouteImageScope {
            SubcomposeAsyncImage(
                model = routeImageModel(if (imageQuality == null) coverImageModel(request) else request),
                imageLoader = imageLoader,
                contentDescription = null,
                modifier = imageModifier,
                contentScale = contentScale,
                alignment = imageAlignment,
                filterQuality = FilterQuality.High,
                onState = { if (it is AsyncImagePainter.State.Success) lastSuccess = it },
            ) {
                val imageState by painter.state.collectAsState()
                // 升级解码或窗口变化时保留旧图；失败也不打断已经可以阅读的页面。
                val displayState = if (imageState !is AsyncImagePainter.State.Success)
                    lastSuccess ?: imageState else imageState
                when (val result = displayState) {
                    is AsyncImagePainter.State.Loading -> {
                        Box(
                            modifier = placeholderModifier,
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = (pageNumber + 1).toString(),
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Spacer(Modifier.height(12.dp))
                                CircularWavyProgressIndicator(color = Color.White)
                            }
                        }
                    }

                    is AsyncImagePainter.State.Error -> {
                        val error = result
                        val risk = com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRiskControl.current
                        val riskControlled = remember(error) {
                            generateSequence(error.result.throwable) { it.cause }
                                .any { it is com.rchdliang.copymanga_neo.domain.repository.RiskControlException }
                        }
                        LaunchedEffect(path, retryKey, isActivePage) {
                            onImageError()
                            if (isActivePage && !riskControlled && automaticRetries < tools.imageRetries) {
                                delay((700L * (automaticRetries + 1)).milliseconds)
                                automaticRetries++
                                retryKey++
                            }
                        }
                        Box(
                            modifier = placeholderModifier.clickable {
                                if (riskControlled) risk?.resumeByUser()
                                automaticRetries = 0
                                retryKey++
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (riskControlled) "触发风控，请求受限，请稍后点按重试"
                                else com.rchdliang.copymanga_neo.data.remote.portable.networkErrorMessage(error.result.throwable)
                                    ?.let { "$it，点按重试" } ?: "图片加载失败，点按重试",
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )
                        }
                    }

                    is AsyncImagePainter.State.Success -> {
                        LaunchedEffect(
                            path,
                            retryKey,
                            trackReadiness
                        ) {
                            if (trackReadiness) {
                                androidx.compose.runtime.withFrameNanos { }
                                onReady()
                            }
                        }
                        val image = result.result.image
                        LaunchedEffect(path, image.width, image.height) {
                            onDimensions(image.width.toFloat(), image.height.toFloat())
                        }
                        if (paired && readerWideImage(image.width.toFloat(), image.height.toFloat())) {
                            return@SubcomposeAsyncImage
                        }
                        val needsTiling = readerImageNeedsTiling(
                            decodedWidth = image.width,
                            decodedHeight = image.height,
                            isSampled = result.result.isSampled,
                            requestedSize = decodeOptions.size,
                        )
                        val tiledImage = rememberReaderTiledImage(
                            enabled = needsTiling,
                            data = data,
                            diskCacheKey = result.result.diskCacheKey,
                            retryKey = retryKey,
                            imageLoader = imageLoader,
                            overviewWidth = image.width,
                            overviewHeight = image.height,
                            zoomState = zoomState,
                            contentScale = contentScale,
                            alignment = imageAlignment,
                        )
                        val currentPainter = if (needsTiling) result.painter else readerRestorePainter(
                            original = result.painter,
                            source = result.result.image, pageKey = enhancementPageKey, active = isActivePage)
                        val sharpness = if (isActivePage) LocalReaderSharpness.current else 0f
                        if (enableZoom) {
                            // 分页模式：单个图片缩放
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clipToBounds()
                                    .onSizeChanged(zoomState::updateViewport)
                                    .then(
                                        Modifier.readerImageZoomable(
                                            state = zoomState,
                                            scope = zoomScope,
                                            isContinuous = isContinuous,
                                            maxScale = READER_MAX_SCALE,
                                            isContentScrolling = isContentScrolling
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = currentPainter,
                                    contentDescription = null,
                                    modifier = imageModifier
                                        .graphicsLayer {
                                            scaleX = zoomState.scale
                                            scaleY = zoomState.scale
                                            translationX = zoomState.offset.x
                                            translationY = zoomState.offset.y
                                        }
                                        .readerTiledImageOverlay(tiledImage, zoomState, contentScale, imageAlignment)
                                        .readerSharpen(sharpness, enhancementPageKey),
                                    contentScale = contentScale,
                alignment = imageAlignment
                                )
                            }
                        } else {
                            // 连续模式：缩放在 LazyColumn 层面，单个图片直接显示
                            Image(
                                painter = currentPainter,
                                contentDescription = null,
                                modifier = imageModifier
                                    .readerTiledImageOverlay(tiledImage, zoomState, contentScale, imageAlignment)
                                    .readerSharpen(sharpness, enhancementPageKey),
                                contentScale = contentScale,
                alignment = imageAlignment
                            )
                        }
                    }

                    // Empty 先于 Loading；零高条目会让 LazyColumn 在末页图片就绪前反复将它移出组合。
                    AsyncImagePainter.State.Empty -> Spacer(placeholderModifier)
                }
            }
        }
    }
}
