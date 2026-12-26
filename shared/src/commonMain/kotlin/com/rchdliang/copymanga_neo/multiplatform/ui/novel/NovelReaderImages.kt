package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import com.rchdliang.copymanga_neo.multiplatform.ui.components.PagerChangeHaptics
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalAppHaptics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import com.rchdliang.copymanga_neo.multiplatform.ui.components.BackHandler

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.onClick
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import com.rchdliang.copymanga_neo.multiplatform.ui.components.metadataText
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.rememberReaderDecodeSize
import com.rchdliang.copymanga_neo.multiplatform.ui.components.coverImageModel
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalUiPlatform
import coil3.size.Size
import coil3.compose.rememberConstraintsSizeResolver
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.foundation.layout.BoxWithConstraints
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LabelWithPill
import com.rchdliang.copymanga_neo.multiplatform.ui.components.EmptyContent
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow

import com.rchdliang.copymanga_neo.multiplatform.ui.components.AppDialog
import com.rchdliang.copymanga_neo.multiplatform.ui.components.MouseDragLazyVerticalGrid
import com.rchdliang.copymanga_neo.multiplatform.ui.components.RouteImageScope
import com.rchdliang.copymanga_neo.multiplatform.ui.components.routeImageModel
import com.rchdliang.copymanga_neo.multiplatform.ui.components.LocalRouteActive
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.pager.PagerDefaults
import com.rchdliang.copymanga_neo.multiplatform.ui.components.mouseDragScroll
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import coil3.compose.SubcomposeAsyncImageContent
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import coil3.compose.LocalPlatformContext
import androidx.compose.ui.platform.LocalInspectionMode
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.multiplatform.ui.components.requireAppImageLoader
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.readerScaleGestures
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import com.rchdliang.copymanga_neo.multiplatform.resources.Res
import com.rchdliang.copymanga_neo.multiplatform.resources.preview_reader_page
import com.rchdliang.copymanga_neo.domain.model.NovelReadingVolume
import com.rchdliang.copymanga_neo.domain.model.NovelSection
import com.rchdliang.copymanga_neo.domain.reading.novelImagePanLimits
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.readerImageData
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/** 正文、分页与图集共用原地址/本地缓存；预览只读取本地示例图。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NovelReaderImage(
    volume: NovelReadingVolume,
    image: NovelSection,
    modifier: Modifier = Modifier,
    blurred: Boolean = false,
    decodeSize: Size? = null,
    isGridPreview: Boolean = false,
    source: NovelGallerySource? = LocalNovelGallerySource.current,
    preview: Painter? = null,
    onDecodedSize: (IntSize) -> Unit = {}
) {
    val thumbnail = source?.let { remember(it, image.key) { NovelGalleryThumbnail() } }
    val imageModifier = if (source != null && thumbnail != null) {
        SideEffect { thumbnail.blurred = blurred }
        DisposableEffect(source, image.key) {
            source.thumbnails[image.key] = thumbnail
            onDispose { if (source.thumbnails[image.key] === thumbnail) source.thumbnails.remove(image.key) }
        }
        modifier.onGloballyPositioned { thumbnail.coordinates = it }
            .graphicsLayer { alpha = if (!blurred && source.hiddenKey == image.key) 0f else 1f }
    } else modifier
    if (LocalInspectionMode.current) {
        val painter = painterResource(Res.drawable.preview_reader_page)
        SideEffect { thumbnail?.painter = painter }
        Image(
            painter, image.name,
            imageModifier.then(if (blurred) Modifier.blur(24.dp) else Modifier),
            contentScale = ContentScale.Fit
        )
        return
    }
    val context = LocalPlatformContext.current
    val platform = LocalUiPlatform.current
    val imageQuality = if (isGridPreview) platform?.illustrationPreviewQuality else platform?.coverImageQuality
    var retry by remember(image.key) { mutableIntStateOf(0) }
    val localImage = volume.cachedImages[image.image]
    var localFailed by remember(image.key, localImage, retry) { mutableStateOf(false) }
    val source = if (localFailed) image.image else localImage ?: image.image
    val bounds = rememberConstraintsSizeResolver()
    var previousPainter by remember(source, retry) { mutableStateOf<Painter?>(null) }
    val request = remember(context, source, retry, decodeSize, isGridPreview) {
        ImageRequest.Builder(context)
            .data(source?.let(::readerImageData))
            .apply {
                if (decodeSize != null) size(decodeSize)
                // Keep the prefiltered thumbnail when the gallery caches a larger decode of the same source.
                if (isGridPreview) memoryCacheKeyExtra("novel_illustration_grid", "true")
            }
            .memoryCacheKeyExtra("novel_reader_retry", retry.toString())
            .build()
    }
    RouteImageScope {
        SubcomposeAsyncImage(
            imageLoader = requireAppImageLoader(),
            model = routeImageModel(coverImageModel(request, bounds, imageQuality)), contentDescription = image.name,
            modifier = imageModifier.then(bounds),
            contentScale = ContentScale.Fit,
            filterQuality = if (decodeSize == null) FilterQuality.Medium else FilterQuality.High,
            onError = {
                if (source == localImage && localImage != null && image.image != localImage) localFailed = true
            },
            onSuccess = {
                thumbnail?.painter = it.painter
                if (decodeSize != null) previousPainter = it.painter
                onDecodedSize(
                    IntSize(
                        it.result.image.width,
                        it.result.image.height
                    )
                )
            },
            success = {
                SubcomposeAsyncImageContent(modifier = if (blurred) Modifier.blur(24.dp) else Modifier)
            },
            loading = {
                val previous = previousPainter ?: preview
                if (previous != null) Image(previous, image.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                else Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) { LoadingIndicator() }
            },
            error = {
                val previous = previousPainter
                if (previous != null) Image(previous, image.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                else Column(
                    Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("插图暂时无法加载", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { retry++ }) {
                        Text(
                            "重试",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        )
    }
}

@Composable
internal fun NovelReaderImageHeader(
    count: Int,
    blurred: Boolean?,
    onBlurChange: (Boolean) -> Unit,
    exporting: Boolean,
    onExport: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LabelWithPill("本卷插图", "$count 张", Modifier.weight(1f).padding(vertical = 8.dp),
            style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        IconToggleButton(
            checked = blurred == true,
            enabled = blurred != null,
            onCheckedChange = onBlurChange
        ) {
            Icon(
                if (blurred == true) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                if (blurred == true) "关闭本书插图预览模糊" else "模糊本书插图预览"
            )
        }
        IconButton(onClick = onExport, enabled = count > 0 && !exporting) {
            if (exporting) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            else Icon(Icons.Outlined.FolderZip, "打包导出本卷全部插图")
        }
    }
}

@Composable
internal fun ColumnScope.NovelReaderImageGrid(
    volume: NovelReadingVolume,
    images: List<NovelSection>,
    blurred: Boolean = false,
    source: NovelGallerySource? = null,
    onOpen: (String) -> Unit
) {
    if (images.isEmpty()) {
        EmptyContent(Icons.Outlined.Collections, "本卷暂无插图", Modifier.weight(1f).fillMaxWidth())
        return
    }
    MouseDragLazyVerticalGrid(
        columns = GridCells.Adaptive(128.dp),
        state = source?.grid ?: rememberLazyGridState(),
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(images, key = { _, image -> image.key }) { index, image ->
            Surface(onClick = { onOpen(image.key) }, shape = MaterialTheme.shapes.large,
                modifier = Modifier.semantics { if (blurred) stateDescription = "预览已模糊" },
                color = MaterialTheme.colorScheme.surfaceBright) {
                Column {
                    Box(Modifier.fillMaxWidth().aspectRatio(.75f).clipToBounds()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                        NovelReaderImage(volume, image, Modifier.fillMaxSize(), blurred = blurred,
                            isGridPreview = true, source = source)
                        if (blurred) Surface(shape = androidx.compose.foundation.shape.CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = .88f)) {
                            Icon(Icons.Outlined.VisibilityOff, null, Modifier.padding(6.dp).size(20.dp))
                        }
                    }
                    Text(metadataText(image.name.ifBlank { "插图 ${index + 1}" }), Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** 图集独立于正文和插图列表，工具栏显隐不改变图片的显示区域。 */
@Composable
internal fun NovelReaderGallery(
    volume: NovelReadingVolume,
    images: List<NovelSection>,
    selectedKey: String,
    saving: Boolean = false,
    onSave: (NovelSection) -> Unit = {},
    source: NovelGallerySource? = null,
    peeking: Boolean = false,
    onPeekChange: ((Boolean) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    if (images.isEmpty() || !LocalRouteActive.current) return
    val pager = rememberPagerState(
        initialPage = images.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0),
        pageCount = { images.size }
    )
    PagerChangeHaptics(pager, LocalAppHaptics.current::novelPage)
    val page = pager.currentPage.coerceIn(images.indices)
    val selected = images[page]
    val scope = rememberCoroutineScope()
    val motion = remember { Animatable(if (source == null) 1f else 0f) }
    var galleryLayout by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var thumbnailBounds by remember { mutableStateOf<Rect?>(null) }
    var closing by remember { mutableStateOf(false) }
    val interactive by remember { derivedStateOf { !closing && motion.value == 1f } }
    val dismiss by rememberUpdatedState(onDismiss)
    val requestClose = { onPeekChange?.invoke(false); closing = true }
    if (LocalUiPlatform.current != null) BackHandler(isTransient = true, onBack = requestClose)
    DisposableEffect(source) {
        onDispose { source?.hiddenKey = null }
    }
    LaunchedEffect(galleryLayout != null, closing) {
        val layout = galleryLayout ?: return@LaunchedEffect
        if (closing) {
            if (pager.isScrollInProgress) pager.scrollToPage(page)
            source?.reveal(page, selected.key, changedPage = selected.key != selectedKey)
            thumbnailBounds = source?.boundsIn(selected.key, layout)
            source?.hiddenKey = selected.key
            motion.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
            dismiss()
        } else if (motion.value < 1f) {
            thumbnailBounds = source?.boundsIn(selected.key, layout)
            source?.hiddenKey = selected.key
            motion.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
            source?.hiddenKey = null
        }
    }
    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var pointerDown by remember { mutableStateOf(false) }
    var pointerActivity by remember { mutableIntStateOf(0) }
    val idleTimeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        originalTimeoutMillis = GalleryIdleTimeoutMillis, containsIcons = true, containsText = true, containsControls = true
    ) ?: GalleryIdleTimeoutMillis
    val canAutoHide = interactive && controlsVisible && !pointerDown && !peeking && !saving && !pager.isScrollInProgress
    LaunchedEffect(canAutoHide, selected.key, pointerActivity, idleTimeout) {
        if (canAutoHide) {
            delay(idleTimeout.milliseconds)
            controlsVisible = false
        }
    }
    var currentScale by remember(selected.key) { mutableFloatStateOf(1f) }
    var showScale by remember(selected.key) { mutableStateOf(false) }
    LaunchedEffect(currentScale) {
        showScale = currentScale > 1f
        if (showScale) {
            delay(1000.milliseconds)
            showScale = false
        }
    }

    val platform = LocalUiPlatform.current
    val dialogProperties = remember(platform) { imageGalleryDialogProperties(platform) }
    AppDialog(onDismissRequest = requestClose, properties = dialogProperties) {
        LocalUiPlatform.current?.ImmersiveDialogEffect()
        MaterialTheme(colorScheme = GalleryColors) {
            Box(Modifier.fillMaxSize().onGloballyPositioned { galleryLayout = it }.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        pointerDown = event.changes.any { it.pressed }
                        if (!pointerDown && (event.type == PointerEventType.Move || event.type == PointerEventType.Scroll)) {
                            pointerActivity++
                        }
                    }
                }
            }.drawBehind {
                if (!peeking) drawRect(GalleryColors.surface, alpha = motion.value)
            }) {
                HorizontalPager(
                    state = pager,
                    key = { images[it].key },
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (peeking) 0f else 1f }.mouseDragScroll(
                        pager, Orientation.Horizontal, enabled = currentScale == 1f && interactive,
                        flingBehavior = PagerDefaults.flingBehavior(pager)
                    ),
                    userScrollEnabled = currentScale == 1f && interactive
                ) { index ->
                    NovelGalleryPage(
                        volume, images[index], active = index == page,
                        thumbnail = { thumbnailBounds }, progress = { motion.value },
                        preview = source?.thumbnails?.get(images[index].key),
                        onTap = { controlsVisible = !controlsVisible },
                        onTapMargin = requestClose,
                        onScaleChange = { scale ->
                            currentScale = scale
                            controlsVisible = scale == 1f
                        }
                    )
                }
                if (peeking) {
                    Box(Modifier.matchParentSize().pointerInput(Unit) {
                        awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
                    })
                }
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    AnimatedVisibility(
                        visible = interactive && controlsVisible && !peeking,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 20.dp),
                        enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 3 },
                        exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 3 }
                    ) {
                        NovelGalleryToolbar(
                            title = metadataText(selected.name.ifBlank { "插图 ${page + 1}" }),
                            page = page, count = images.size, saving = saving, onDismiss = requestClose,
                            onPrevious = { scope.launch { pager.animateScrollToPage(page - 1) } },
                            onNext = { scope.launch { pager.animateScrollToPage(page + 1) } },
                            onSave = { onSave(selected) },
                            modifier = Modifier.widthIn(max = 406.dp).fillMaxWidth()
                        )
                    }
                    if (interactive && !controlsVisible && showScale && !peeking) {
                        Surface(
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 22.dp),
                            shape = CircleShape, color = GalleryColors.surfaceContainer, border = GalleryBorder
                        ) {
                            Text("${(currentScale * 100).roundToInt()}%", Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                                style = MaterialTheme.typography.labelMedium, color = GalleryColors.onSurface)
                        }
                    }
                    if (onPeekChange != null) {
                        AnimatedVisibility(
                            visible = interactive && controlsVisible,
                            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
                            enter = fadeIn(tween(180)) + slideInHorizontally(tween(180)) { it / 3 },
                            exit = fadeOut(tween(150)) + slideOutHorizontally(tween(150)) { it / 3 }
                        ) {
                            NovelGalleryPeekButton(peeking, onPeekChange)
                        }
                    }
                }
                if (!interactive) {
                    Box(Modifier.matchParentSize().pointerInput(Unit) {
                        awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
                    })
                }
            }
        }
    }
}

private const val GalleryIdleTimeoutMillis = 2500L

private val GalleryColors = darkColorScheme(
    surface = Color(0xFF131416), surfaceContainer = Color(0xF22A2B30),
    onSurface = Color(0xFFF2F1F4), onSurfaceVariant = Color(0xFFCAC8D3)
)
private val GalleryBorder = BorderStroke(1.dp, Color.White.copy(alpha = .14f))

@Composable
private fun NovelGalleryPeekButton(peeking: Boolean, onPeekChange: (Boolean) -> Unit) {
    val changePeek by rememberUpdatedState(onPeekChange)
    Surface(
        modifier = Modifier.pointerInput(Unit) {
            detectTapGestures(onPress = {
                changePeek(true)
                try { tryAwaitRelease() } finally { changePeek(false) }
            })
        }.onFocusChanged { if (!it.hasFocus) changePeek(false) }
            .onKeyEvent { event ->
                if (event.key != Key.Spacebar && event.key != Key.Enter) return@onKeyEvent false
                changePeek(event.type == KeyEventType.KeyDown)
                true
            }.focusable().semantics {
                role = Role.Button
                contentDescription = if (peeking) "松开恢复大图" else "按住看正文"
                onClick(label = if (peeking) "恢复大图" else "查看正文") { changePeek(!peeking); true }
            },
        shape = RoundedCornerShape(14.dp), color = GalleryColors.surfaceContainer, contentColor = GalleryColors.onSurface,
        border = GalleryBorder, shadowElevation = 3.dp
    ) {
        Box(Modifier.size(width = 60.dp, height = 60.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Visibility, null, Modifier.size(32.dp))
        }
    }
}

@Composable
private fun NovelGalleryToolbar(
    title: String, page: Int, count: Int, saving: Boolean, onDismiss: () -> Unit,
    onPrevious: () -> Unit, onNext: () -> Unit, onSave: () -> Unit, modifier: Modifier
) {
    Surface(modifier, shape = RoundedCornerShape(30.dp), color = GalleryColors.surfaceContainer,
        contentColor = GalleryColors.onSurface, border = GalleryBorder, shadowElevation = 3.dp) {
        Row(Modifier.heightIn(min = 58.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "关闭大图", Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${page + 1} / $count", style = MaterialTheme.typography.bodySmall, color = GalleryColors.onSurfaceVariant)
            }
            IconButton(onClick = onPrevious, enabled = page > 0, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.ChevronLeft, "上一张插图", Modifier.size(22.dp))
            }
            IconButton(onClick = onNext, enabled = page + 1 < count, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.ChevronRight, "下一张插图", Modifier.size(22.dp))
            }
            VerticalDivider(Modifier.padding(horizontal = 4.dp).height(18.dp), color = Color.White.copy(alpha = .16f))
            IconButton(onClick = onSave, enabled = !saving, modifier = Modifier.size(48.dp)) {
                if (saving) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.SaveAlt, "另存为当前插图", Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun NovelGalleryPage(
    volume: NovelReadingVolume, image: NovelSection, active: Boolean,
    thumbnail: () -> Rect?, progress: () -> Float, preview: NovelGalleryThumbnail?,
    onTap: () -> Unit, onTapMargin: () -> Unit, onScaleChange: (Float) -> Unit
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var imageSize by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember(active) { mutableFloatStateOf(1f) }
    var offset by remember(active) { mutableStateOf(Offset.Zero) }
    fun inMargin(position: Offset): Boolean {
        val intrinsic = galleryIntrinsicSize(imageSize, preview) ?: return false
        return !galleryImageBounds(size.toSize(), intrinsic, scale, offset).contains(position)
    }
    fun clamp(position: Offset, zoom: Float): Offset {
        val (maxX, maxY) = novelImagePanLimits(size.width, size.height, imageSize.width, imageSize.height, zoom)
        return Offset(position.x.coerceIn(-maxX, maxX), position.y.coerceIn(-maxY, maxY))
    }
    fun transform(targetScale: Float, focus: Offset, pan: Offset) {
        val next = targetScale.coerceIn(1f, 5f)
        val ratio = next / scale
        val center = Offset(size.width / 2f, size.height / 2f)
        offset = clamp(offset * ratio + (focus - center) * (1f - ratio) + pan, next)
        if (scale != next) {
            scale = next
            if (active) onScaleChange(next)
        }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().clipToBounds()
            .onSizeChanged { size = it; offset = clamp(offset, scale) }
            .readerScaleGestures { factor, focus -> transform(scale * factor, focus, Offset.Zero) }
            .pointerInput(active) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var transforming = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.first()
                        if (event.changes.count { it.pressed } > 1 ||
                            (scale > 1f && change.pressed && (change.position - down.position).getDistance() > viewConfiguration.touchSlop)
                        ) transforming = true
                        if (transforming) {
                            val focus = event.calculateCentroid(useCurrent = false)
                            if (focus.isValid()) transform(scale * event.calculateZoom(), focus, event.calculatePan())
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(active) {
                detectTapGestures(
                    onTap = { position -> if (inMargin(position)) onTapMargin() else onTap() },
                    onDoubleTap = { focus ->
                        if (inMargin(focus)) onTapMargin()
                        else transform(if (scale > 1f) 1f else 2.5f, focus, Offset.Zero)
                    }
                )
            }
            .semantics { onClick(label = "显示或隐藏工具栏") { onTap(); true } }
    ) {
        NovelReaderImage(volume, image, Modifier.fillMaxSize()
            .galleryImageTransform(thumbnail, progress, { imageSize }, preview, { scale }, { offset }),
            source = null, preview = preview?.painter,
            decodeSize = rememberReaderDecodeSize(constraints, scale),
            onDecodedSize = { imageSize = it; offset = clamp(offset, scale) })
    }
}
