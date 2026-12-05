package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.compose.rememberConstraintsSizeResolver
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.size.SizeResolver
import com.rchdliang.copymanga_neo.domain.model.ComicCoverVisibility
import com.rchdliang.copymanga_neo.domain.model.fullResolutionCoverUrl
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.boundsInGallery
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.galleryImageBounds
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.imageGalleryDialogProperties
import kotlin.math.roundToInt

internal typealias BookCoverMenu = @Composable (title: String, source: String?, refresh: () -> Unit, dismiss: () -> Unit) -> Unit
internal val LocalBookCoverMenu = staticCompositionLocalOf<BookCoverMenu?> { null }

class BookCoverImage internal constructor(internal val painter: AsyncImagePainter, internal val refresh: () -> Unit)

/** 仅由已打开的详情页持有；滚动移除页头或打开大图时复用同一个请求。 */
@Composable
internal fun rememberDetailCoverOriginal(cover: String?, comicPathWord: String? = null): BookCoverImage? {
    if (cover.isNullOrBlank() || !LocalRouteActive.current || LocalInspectionMode.current) return null
    val original = remember(cover) { fullResolutionCoverUrl(cover) }
    if (original == cover || comicVisibility(comicPathWord) == ComicCoverVisibility.PENDING) return null
    val viewport = LocalWindowInfo.current.containerSize
    if (viewport.width <= 0 || viewport.height <= 0) return null
    val size = remember(viewport) { SizeResolver(coil3.size.Size(viewport.width, viewport.height)) }
    return rememberBookCoverImage(original, size)
}

@Composable
private fun rememberBookCoverImage(url: String, size: SizeResolver): BookCoverImage {
    val context = LocalPlatformContext.current
    var refreshKey by remember(url, size) { mutableIntStateOf(0) }
    val request = remember(context, url, size, refreshKey) {
        ImageRequest.Builder(context).data(url).size(size).apply {
            if (refreshKey > 0) {
                memoryCachePolicy(CachePolicy.WRITE_ONLY)
                diskCachePolicy(CachePolicy.WRITE_ONLY)
            }
        }.build()
    }
    val painter = key(url, size, refreshKey) {
        rememberAsyncImagePainter(model = routeImageModel(coverImageModel(request)), imageLoader = requireAppImageLoader(),
            contentScale = ContentScale.Fit, filterQuality = FilterQuality.Medium)
    }
    return remember(painter) { BookCoverImage(painter) { refreshKey++ } }
}

@Composable
internal fun BookCoverDialog(
    title: String, cover: String, comicPathWord: String?,
    source: LayoutCoordinates?, thumbnail: Painter?, prefetched: BookCoverImage? = null,
    motion: Animatable<Float, AnimationVector1D> = remember { Animatable(0f) },
    onDismiss: () -> Unit
) {
    val platform = LocalUiPlatform.current
    val properties = remember(platform) { imageGalleryDialogProperties(platform) }
    var start by remember { mutableStateOf<Rect?>(null) }
    var laidOut by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var showMenu by rememberSaveable(cover) { mutableStateOf(false) }
    var menuSource by rememberSaveable(cover) { mutableStateOf<String?>(null) }
    val menu = LocalBookCoverMenu.current
    val close = { closing = true }
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(laidOut, closing) {
        if (!laidOut) return@LaunchedEffect
        if (closing) {
            motion.animateTo(0f, tween(220))
            dismiss()
        } else {
            motion.animateTo(1f, tween(300))
        }
    }

    AppDialog(onDismissRequest = close, properties = properties) {
        platform?.ImmersiveDialogEffect()
        val bounds = rememberConstraintsSizeResolver()
        BoxWithConstraints(
            Modifier.fillMaxSize().then(bounds)
                .onGloballyPositioned {
                    start = source?.boundsInGallery(it)
                    laidOut = true
                }
                .background(Color.Black.copy(alpha = motion.value))
                .clickable(interactionSource = null, indication = null, onClickLabel = "返回详情页", onClick = close),
            contentAlignment = AbsoluteAlignment.TopLeft
        ) {
            if (!laidOut) return@BoxWithConstraints
            val visibility = comicVisibility(comicPathWord)
            val viewport = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())

            RouteImageScope {
                val image = if (visibility == ComicCoverVisibility.PENDING) null else prefetched ?: rememberBookCoverImage(cover, bounds)
                val state = image?.painter?.state?.collectAsState()?.value
                val success = state as? AsyncImagePainter.State.Success
                val loaded = success?.painter
                val reveal = remember(cover) { Animatable(0f) }
                LaunchedEffect(loaded, closing) {
                    if (loaded != null && !closing) reveal.animateTo(1f, tween(240))
                }
                val fraction = motion.value
                val mix = minOf(reveal.value, fraction)
                val thumbnailSize = thumbnail?.intrinsicSize?.takeIf { it.isSpecified && !it.isEmpty() }
                    ?: start?.size ?: Size(3f, 4f)
                val originalSize = loaded?.intrinsicSize?.takeIf { it.isSpecified && !it.isEmpty() } ?: thumbnailSize
                val thumbnailBounds = galleryImageBounds(viewport, thumbnailSize, 1f, Offset.Zero)
                val originalBounds = galleryImageBounds(viewport, originalSize, 1f, Offset.Zero)
                val target = lerp(thumbnailBounds, originalBounds, reveal.value)
                val frame = lerp(start ?: target, target, fraction)
                val density = LocalDensity.current
                Box(
                    Modifier.absoluteOffset { IntOffset(frame.left.roundToInt(), frame.top.roundToInt()) }
                        .size(with(density) { frame.width.toDp() }, with(density) { frame.height.toDp() })
                        .clip(RoundedCornerShape(12.dp * (1f - fraction)))
                        .combinedClickable(
                            interactionSource = null, indication = null,
                            onClick = close, onLongClickLabel = "图片操作",
                            onLongClick = if (menu != null && image != null && !closing) {
                                {
                                    menuSource = success?.result?.request?.data?.toString() ?: cover.takeIf { thumbnail != null }
                                    showMenu = true
                                }
                            } else null
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        visibility == ComicCoverVisibility.PENDING -> ComicPending(comicPathWord, Modifier.fillMaxSize())
                        thumbnail != null || loaded != null -> {
                            val blurred = visibility == ComicCoverVisibility.BLURRED
                            val description = metadataText(title)
                            Box(Modifier.fillMaxSize().semantics { contentDescription = description }
                                .then(if (blurred) Modifier.blur(18.dp) else Modifier)) {
                                if (thumbnail != null && mix < 1f) {
                                    Image(thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                }
                                if (loaded != null && mix > 0f) {
                                    Image(loaded, null, Modifier.fillMaxSize().graphicsLayer { alpha = mix }
                                        .background(Color.Black), contentScale = ContentScale.Crop)
                                }
                            }
                            if (blurred) ComicCoverBlurOverlay()
                        }
                        state is AsyncImagePainter.State.Error -> Text("封面加载失败", color = Color.White)
                        else -> CircularProgressIndicator(color = Color.White)
                    }
                }
                if (menu != null) AppToastHost {
                    if (showMenu) {
                        menu(
                            metadataText(title), menuSource.takeIf { visibility == ComicCoverVisibility.VISIBLE },
                            { showMenu = false; image?.refresh?.invoke() }, { showMenu = false })
                    }
                }
            }
        }
    }
}
