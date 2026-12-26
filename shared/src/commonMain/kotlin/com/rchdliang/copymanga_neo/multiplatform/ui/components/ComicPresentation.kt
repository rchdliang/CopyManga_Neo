package com.rchdliang.copymanga_neo.multiplatform.ui.components

import com.rchdliang.copymanga_neo.multiplatform.ui.components.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rchdliang.copymanga_neo.domain.model.ComicSummary
import com.rchdliang.copymanga_neo.domain.model.ComicCoverVisibility
import com.rchdliang.copymanga_neo.domain.model.ComicLoadingMode
import com.rchdliang.copymanga_neo.domain.model.DownloadKind
import com.rchdliang.copymanga_neo.domain.model.NovelBook
import com.rchdliang.copymanga_neo.domain.model.asTheme
import com.rchdliang.copymanga_neo.domain.model.blocks
import com.rchdliang.copymanga_neo.domain.model.withFallback
import com.rchdliang.copymanga_neo.multiplatform.ui.preview.PreviewAwareAsyncImage
import kotlin.math.roundToInt

internal data class ComicExpansion(
    val id: String, val path: String, val name: String, val cover: String?,
    val subtitle: String?, val status: String?, val bounds: Rect, val onClick: () -> Unit,
    val novel: NovelBook? = null, val rank: Int? = null, val coverKind: DownloadKind? = null,
    val showCoverLabels: Boolean = true,
    val compactOverlay: Boolean = false,
    val statusColor: Color = Color.Unspecified,
    val statusContainerColor: Color = Color.Unspecified
)

internal class ComicPresentationContext(
    val state: State<ComicPresentationUiState>,
    val preload: (List<String>, Boolean) -> Unit,
    val retry: (String) -> Unit,
    val expand: (ComicExpansion) -> Unit,
    val expandedId: String?,
    val onSourceMovedOrRemoved: (String) -> Unit,
    val novelState: NovelPreviewUiState = NovelPreviewUiState(),
    val preloadNovels: (List<NovelBook>, Boolean) -> Unit = { _, _ -> },
    val retryNovel: (NovelBook) -> Unit = {},
    val loadCard: suspend (String) -> Unit = {}
) {
    val cacheScope by derivedStateOf { state.value.cacheScope }
    val loading by derivedStateOf { state.value.takeIf { it.ready }?.loading }
    val blockedNovels by derivedStateOf { state.value.blockedNovels }
    val blockedThemes by derivedStateOf { state.value.blocked }
    val blockedComics by derivedStateOf { state.value.blockedComics }
    val hideBlocked by derivedStateOf { state.value.hideBlocked }

    // 只有当前卡片实际展示的字段变化时才使它失效。
    @Composable
    fun <T> observe(path: String?, select: (ComicPresentationUiState) -> T): T =
        remember(state, path, select) {
            derivedStateOf(structuralEqualityPolicy()) { select(state.value) }
        }.value
}

@Composable
internal fun visibleComics(books: List<ComicSummary>, detailed: Boolean = false): List<ComicSummary> {
    val context = LocalComicPresentation.current ?: return books
    return context.observe(null) { it.visibleComics(books, detailed) }
}

@Composable
internal fun visibleNovels(books: List<NovelBook>, detailed: Boolean = false): List<NovelBook> {
    val context = LocalComicPresentation.current ?: return books
    return context.observe(null) { it.visibleNovels(books, detailed, context.novelState.books) }
}

internal val LocalComicPresentation = staticCompositionLocalOf<ComicPresentationContext?> { null }

/** 根层绘制预览，独立于 LazyRow 的测量与裁剪，不挤动相邻卡片。 */
@Composable
fun ComicPresentationHost(
    viewModel: ComicPresentationViewModel,
    novelPreview: NovelPreviewViewModel,
    content: @Composable () -> Unit
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle()
    val novelState by novelPreview.state.collectAsStateWithLifecycle()
    BookPresentationHost(
        state, viewModel::preload, viewModel::retry,
        novelState, novelPreview::show, novelPreview::retry,
        onNovelPreload = novelPreview::preload,
        onNovelBookRetry = novelPreview::retryBook,
        loadCard = viewModel::loadCard,
        content = content
    )
}

@Composable
internal fun BookPresentationHost(
    state: State<ComicPresentationUiState>,
    preload: (List<String>, Boolean) -> Unit,
    retry: (String) -> Unit,
    novelState: NovelPreviewUiState,
    onNovelPreview: (NovelBook?) -> Unit,
    onNovelRetry: () -> Unit,
    onNovelPreload: (List<NovelBook>, Boolean) -> Unit = { _, _ -> },
    onNovelBookRetry: (NovelBook) -> Unit = {},
    loadCard: suspend (String) -> Unit = {},
    content: @Composable () -> Unit
) {
    var expansion by remember { mutableStateOf<ComicExpansion?>(null) }
    var opened by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val selected = expansion
    val progress = remember(selected?.id) { Animatable(0f) }
    LaunchedEffect(selected?.id, opened) {
        if (selected != null) {
            progress.animateTo(if (opened) 1f else 0f, tween(240))
            if (!opened && expansion?.id == selected.id) expansion = null
        }
    }
    fun clearPreview() {
        opened = false
        expansion = null
    }
    val scroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available != Offset.Zero && expansion != null) clearPreview()
                return Offset.Zero
            }
        }
    }
    val cacheScope by remember(state) { derivedStateOf { state.value.cacheScope } }
    LaunchedEffect(cacheScope, novelState.epoch) { clearPreview() }
    LaunchedEffect(opened, expansion?.id) {
        onNovelPreview(expansion?.novel.takeIf { opened })
    }
    val context = remember(
        state, preload, retry, selected?.id, novelState, onNovelPreload, onNovelBookRetry, loadCard
    ) {
        ComicPresentationContext(state, preload, retry, {
            expansion = it
            opened = true
            if (it.novel == null && !it.path.startsWith("novel:")) preload(listOf(it.path), true)
        }, selected?.id, { sourceId -> if (expansion?.id == sourceId) clearPreview() },
            novelState = novelState, preloadNovels = onNovelPreload, retryNovel = onNovelBookRetry, loadCard = loadCard)
    }
    CompositionLocalProvider(LocalComicPresentation provides context) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { origin = it.boundsInRoot().topLeft }
                .nestedScroll(scroll)
                .pointerInput(expansion, origin) {
                    if (expansion != null) awaitEachGesture {
                        val down = awaitFirstDown(false, PointerEventPass.Initial)
                        val source = expansion ?: return@awaitEachGesture
                        val targetWidth = minOf(source.bounds.width * 3, size.width - 32.dp.toPx())
                        val left = (source.bounds.left - origin.x).coerceIn(
                            16.dp.toPx(),
                            (size.width - targetWidth - 16.dp.toPx()).coerceAtLeast(16.dp.toPx())
                        )
                        val rect = Rect(
                            left,
                            source.bounds.top - origin.y,
                            left + targetWidth,
                            source.bounds.bottom - origin.y
                        )
                        if (!rect.contains(down.position)) {
                            down.consume()
                            waitForUpOrCancellation()
                            opened = false
                        }
                    }
                }) {
            content()
            // 在导航内容之后注册，返回键优先收起预览。
            BackHandler(expansion != null, isTransient = true) { opened = false }
            if (selected != null) {
                val density = LocalDensity.current
                val coverWidth = with(density) { selected.bounds.width.toDp() }
                val height = with(density) { selected.bounds.height.toDp() }
                val fullWidth = minOf(coverWidth * 3, maxWidth - 32.dp)
                val endX = with(density) {
                    (selected.bounds.left - origin.x).coerceIn(
                        16.dp.toPx(),
                        (constraints.maxWidth - fullWidth.toPx() - 16.dp.toPx()).coerceAtLeast(16.dp.toPx())
                    )
                }
                val startX = selected.bounds.left - origin.x
                val startY = selected.bounds.top - origin.y
                val cardShape = if (selected.compactOverlay) MaterialTheme.shapes.medium else MaterialTheme.shapes.large
                Row(
                    Modifier
                        .offset {
                            IntOffset(
                                (startX + (endX - startX) * progress.value).roundToInt(),
                                startY.roundToInt()
                            )
                        }
                        .width(coverWidth + (fullWidth - coverWidth) * progress.value)
                        .height(height)
                        .zIndex(10f)
                        .shadow(8.dp, cardShape)
                        .clip(cardShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable { clearPreview(); selected.onClick() }) {
                    val preview = novelState.book?.takeIf { it.path == selected.novel?.path } ?: selected.novel
                    val visibility = context.observe(selected.path) { it.visibility(selected.path, detailed = true, novel = preview) }
                    val badgePadding = if (selected.compactOverlay) 4.dp else 6.dp
                    Box(Modifier.width(coverWidth).fillMaxHeight()) {
                        ComicCoverImage(
                            path = selected.path,
                            model = selected.cover,
                            contentDescription = metadataText(selected.name),
                            modifier = Modifier.matchParentSize(),
                            shape = cardShape, visibility = visibility
                        )
                        if (selected.rank != null && visibility == ComicCoverVisibility.VISIBLE) {
                            Text(
                                text = "# ${selected.rank}",
                                modifier = Modifier.align(Alignment.TopEnd).padding(badgePadding)
                                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1
                            )
                        }
                        if (selected.coverKind != null && selected.rank == null) {
                            val colors = MaterialTheme.colorScheme
                            val isNovel = selected.coverKind == DownloadKind.NOVEL
                            MetadataPill(
                                if (isNovel) "小说" else "漫画",
                                Modifier.align(Alignment.TopEnd).padding(badgePadding),
                                compact = true,
                                shape = MaterialTheme.shapes.extraSmall,
                                containerColor = if (isNovel) colors.tertiary else colors.primary,
                                contentColor = if (isNovel) colors.onTertiary else colors.onPrimary
                            )
                        }
                    }
                    val informationModifier = Modifier
                        .wrapContentWidth(Alignment.Start, unbounded = true)
                        .width(fullWidth - coverWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            alpha = ((progress.value - 0.25f) / 0.75f).coerceIn(0f, 1f)
                        }
                    val resolvedStatusColor = if (selected.statusColor != Color.Unspecified) selected.statusColor
                    else MaterialTheme.colorScheme.onSurfaceVariant
                    val novel = selected.novel
                    if (novel != null) {
                        val resolved = novelState.book?.takeIf { it.path == novel.path }
                        val book = resolved?.withFallback(novel) ?: novel
                        val authors = book.authors.joinToString(" / ") { it.name }.ifBlank { selected.subtitle.orEmpty() }
                        val blockedThemes = state.value.blocked.takeIf { it.isNotEmpty() }?.let { blocked ->
                            book.themes.filter { blocked.blocks(it.asTheme()) }.mapTo(mutableSetOf()) { it.name }
                        }.orEmpty()
                        BookCardInformation(
                            modifier = informationModifier,
                            title = selected.name,
                            subtitle = authors.takeIf { it.isNotBlank() },
                            statusText = selected.status,
                            statusColor = resolvedStatusColor,
                            statusContainerColor = selected.statusContainerColor,
                            compact = selected.compactOverlay,
                            themes = book.themes.map { it.name },
                            blockedThemes = blockedThemes,
                            brief = book.brief,
                            popular = book.popular, updated = book.updated,
                            loading = if (resolved != null) novelState.loading else book.brief.isBlank(),
                            error = novelState.error.takeIf { resolved != null },
                            onRetry = onNovelRetry
                        )
                    } else ComicCardInformation(
                        path = selected.path,
                        modifier = informationModifier,
                        title = selected.name,
                        subtitle = selected.subtitle,
                        statusText = selected.status,
                        statusColor = resolvedStatusColor,
                        statusContainerColor = selected.statusContainerColor,
                        compact = selected.compactOverlay
                    )
                }
            }
        }
    }
}

/** 完整预载覆盖当前页所有已加载条目。 */
@Composable
fun ComicPreloadEffect(paths: List<String>, batchKey: Any? = null) {
    val context = LocalComicPresentation.current
    if (context?.loading?.mode == ComicLoadingMode.FULL) {
        val previous = remember(batchKey, context.cacheScope, context.loading, context.blockedThemes, LocalRouteActive.current) {
            mutableSetOf<String>()
        }
        val blocked = context.blockedComics
        ActiveRouteLaunchedEffect(paths, batchKey, context.cacheScope, context.loading, context.blockedThemes, blocked) {
            previous.removeAll(blocked)
            val added = paths.filter { it !in blocked && (batchKey == null || previous.add(it)) }
            if (added.isNotEmpty()) context.preload(added, false)
        }
    }
}

/** 轻小说横卡列表进入后限速补全当前已加载作品的标签、简介与更新时间。 */
@Composable
fun NovelPreloadEffect(books: List<NovelBook>, batchKey: Any? = null) {
    val context = LocalComicPresentation.current ?: return
    if (context.loading?.mode != ComicLoadingMode.FULL) return
    val previous = remember(batchKey, context.novelState.epoch, context.loading, context.blockedThemes, LocalRouteActive.current) {
        mutableSetOf<String>()
    }
    val blocked = context.blockedNovels
    ActiveRouteLaunchedEffect(books, batchKey, context.novelState.epoch, context.loading, context.blockedThemes, blocked) {
        previous.removeAll(blocked)
        val added = books.filter { it.path !in blocked && (batchKey == null || previous.add(it.path)) }
        if (added.isNotEmpty()) context.preloadNovels(added, false)
    }
}

@Composable
internal fun comicVisibility(
    path: String?, detailed: Boolean = false, novel: NovelBook? = null
): ComicCoverVisibility {
    val context = LocalComicPresentation.current ?: return ComicCoverVisibility.VISIBLE
    val visibility = context.observe(path) { it.visibility(path, detailed, novel) }
    if (path in LocalFallbackCards.current) return visibility
    val mode = context.loading?.mode
    if (path != null && path.startsWith("novel:")) {
        if (visibility != ComicCoverVisibility.BLURRED &&
            (mode == ComicLoadingMode.FULL || (detailed && mode == ComicLoadingMode.ON_DEMAND))) {
            val id = path.removePrefix("novel:")
            if (id.isNotBlank() && (novel != null || visibility == ComicCoverVisibility.PENDING)) {
                ActiveRouteLaunchedEffect(path, context.novelState.epoch, context.loading, context.blockedThemes, context.blockedNovels, detailed) {
                    if (mode == ComicLoadingMode.ON_DEMAND) kotlinx.coroutines.delay(200)
                    context.preloadNovels(listOf(novel ?: NovelBook(id, "", "", emptyList())), detailed)
                }
            }
        }
        return visibility
    }
    if (!path.isNullOrBlank() && visibility != ComicCoverVisibility.BLURRED &&
        (mode == ComicLoadingMode.FULL || (detailed && mode == ComicLoadingMode.ON_DEMAND))) {
        ActiveRouteLaunchedEffect(path, context.cacheScope, context.loading) {
            if (detailed) {
                kotlinx.coroutines.delay(200)
                context.loadCard(path)
            } else context.preload(listOf(path), false)
        }
    }
    return visibility
}

/** 未确认时只显示占位；失败后可主动重试，不泄露封面或标题。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ComicPending(path: String?, modifier: Modifier = Modifier) {
    val context = LocalComicPresentation.current
    val novelId = path?.takeIf { it.startsWith("novel:") }?.removePrefix("novel:")
    val failed = if (novelId != null) context?.novelState?.failures?.containsKey(novelId) == true
        else context?.observe(path) { it.failures.containsKey(path) } == true
    Box(
        modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        if (failed && path != null && context != null) TextButton(onClick = {
            if (novelId == null) context.retry(path)
            else context.retryNovel(NovelBook(novelId, "", "", emptyList()))
        }) {
            Text("重试", color = MaterialTheme.colorScheme.primary)
        } else LoadingIndicator(Modifier.size(40.dp), color = MaterialTheme.colorScheme.primary)
    }
}

/** 仅对图像施加模糊，图标和标题不参与模糊。 */
@Composable
internal fun ComicCoverImage(
    path: String?, model: Any?, contentDescription: String?, modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    error: androidx.compose.ui.graphics.painter.Painter? = null,
    onSuccess: ((coil3.compose.AsyncImagePainter.State.Success) -> Unit)? = null,
    shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.large,
    visibility: ComicCoverVisibility = comicVisibility(path)
) {
    Box(modifier.clip(shape)) {
        if (visibility == ComicCoverVisibility.PENDING) ComicPending(
            path,
            Modifier.matchParentSize()
        )
        else {
            PreviewAwareAsyncImage(
                model, contentDescription, Modifier
                    .matchParentSize()
                    .then(
                        if (visibility == ComicCoverVisibility.BLURRED) Modifier.blur(18.dp) else Modifier
                    ), contentScale, error = error, onSuccess = onSuccess
            )
            if (visibility == ComicCoverVisibility.BLURRED) ComicCoverBlurOverlay()
        }
    }
}

@Composable
internal fun BoxScope.ComicCoverBlurOverlay() {
    Box(
        Modifier
            .matchParentSize()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.2f))
    )
    Surface(
        modifier = Modifier
            .align(Alignment.Center)
            .size(44.dp),
        shape = androidx.compose.foundation.shape.CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                Icons.Outlined.VisibilityOff, "已模糊黑名单封面", Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
