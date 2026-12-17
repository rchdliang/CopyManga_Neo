/*
 * Portions adapted from Kixyu Book MeasuredReaderLayout.kt.
 * Copyright (c) 2026 kkyu9527. MIT License; see assets/licenses/kixyubook-MIT.txt.
 * https://github.com/kkyu9527/kixyubook
 */
package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocaleList
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rchdliang.copymanga_neo.domain.model.NovelReaderPreferences
import com.rchdliang.copymanga_neo.domain.reading.NovelPageBlock
import com.rchdliang.copymanga_neo.domain.reading.NovelReaderDocument
import com.rchdliang.copymanga_neo.domain.reading.NovelReaderEntry
import com.rchdliang.copymanga_neo.domain.reading.NovelReaderPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.math.ceil
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

internal fun novelFont(value: String): FontFamily = when (value) {
    "SERIF" -> FontFamily.Serif
    "SANS" -> FontFamily.SansSerif
    else -> FontFamily.Default
}

@Composable
internal fun novelTextStyle(preferences: NovelReaderPreferences): TextStyle {
    val platform = LocalNovelReaderPlatform.current
    val weight = preferences.fontWeight.coerceIn(100, 900)
    val family = remember(platform, preferences.systemFont, weight) {
        preferences.systemFont?.let { platform?.systemFontFamily(it, weight) }
    }
    return TextStyle(
        fontFamily = family ?: novelFont(preferences.font),
        fontWeight = FontWeight(weight),
        fontSize = preferences.fontSize.sp,
        lineHeight = (preferences.fontSize * preferences.lineHeight).sp
    )
}

internal data class NovelPagination(
    val pages: List<NovelReaderPage> = emptyList(),
    val complete: Boolean = false
)

internal fun NovelReaderPage.covers(document: NovelReaderDocument, location: NovelReaderLocation): Boolean =
    if (document.imageItem(location.section) != null) {
        blocks.any { (it.entry as? NovelReaderEntry.Image)?.section?.key == location.section }
    } else containsText(location.line, location.character)

/** Skiko 保持在界面协程分帧排版，Android 使用后台测量。位置变化只影响发布时机。 */
@Composable
internal fun rememberNovelPagination(
    document: NovelReaderDocument,
    preferences: NovelReaderPreferences,
    widthPx: Int,
    heightPx: Int,
    location: NovelReaderLocation = NovelReaderLocation()
): NovelPagination {
    val background = LocalNovelReaderPlatform.current?.supportsBackgroundTextMeasurement == true
    val latestLocation by rememberUpdatedState(location)
    val density = LocalDensity.current
    val resolver = LocalFontFamilyResolver.current
    val direction = LocalLayoutDirection.current
    val locales = LocalLocaleList.current
    val style = novelTextStyle(preferences)
    val measurer =
        remember(document, preferences, style, widthPx, heightPx, density, resolver, locales, direction) {
            TextMeasurer(resolver, locales, density, direction, cacheSize = 0)
        }
    val spacing = with(density) { preferences.paragraphSpacing.dp.roundToPx() }
    val preview = LocalInspectionMode.current
    var result by remember(measurer) {
        mutableStateOf(
            if (preview && widthPx > 0 && heightPx > 0) {
                NovelPagination(runNovelPreview {
                    paginateNovel(
                        document,
                        measurer,
                        style,
                        widthPx,
                        heightPx,
                        spacing
                    )
                }, true)
            } else NovelPagination()
        )
    }
    LaunchedEffect(measurer, background, preview) {
        if (preview || widthPx <= 0 || heightPx <= 0) return@LaunchedEffect
        val pages = withContext(if (background) Dispatchers.Default else EmptyCoroutineContext) {
            paginateNovel(
                document, measurer, style, widthPx, heightPx, spacing,
                frameBound = !background,
                priority = { it.covers(document, latestLocation) }
            ) { pages ->
                if (background) withContext(Dispatchers.Main) { result = NovelPagination(pages) }
                else result = NovelPagination(pages)
            }
        }
        result = NovelPagination(pages, true)
    }
    return result
}

/** 改编 Kixyu 的真实文字测量分页。只在页首省略整行空白，不裁剪正文缩进。 */
internal suspend fun paginateNovel(
    document: NovelReaderDocument,
    measurer: TextMeasurer,
    style: TextStyle,
    widthPx: Int,
    heightPx: Int,
    spacingPx: Int,
    frameBound: Boolean = false,
    priority: (NovelReaderPage) -> Boolean = { false },
    publish: suspend (List<NovelReaderPage>) -> Unit = {}
): List<NovelReaderPage> {
    // IDE 预览没有帧时钟，必须同步完成。单次 Skia 测量不可中断，在调用边界检查预算。
    var slice = if (frameBound) TimeSource.Monotonic.markNow() else null
    suspend fun checkpoint() {
        currentCoroutineContext().ensureActive()
        val start = slice ?: return
        if (start.elapsedNow() >= 3.milliseconds) {
            withFrameNanos { }
            slice = TimeSource.Monotonic.markNow()
        }
    }
    val constraints = Constraints(maxWidth = widthPx.coerceAtLeast(1))
    suspend fun measure(text: String, start: Int, end: Int): TextLayoutResult {
        checkpoint()
        val layout = measurer.measure(
            text.substring(start, end), style, overflow = TextOverflow.Clip, constraints = constraints
        )
        checkpoint()
        return layout
    }
    val pages = mutableListOf<NovelReaderPage>()
    var blocks = mutableListOf<NovelPageBlock>()
    var leadingBlankLines = IntRange.EMPTY
    var used = 0
    suspend fun flush() {
        if (blocks.isEmpty()) return
        val page = NovelReaderPage(blocks.toList(), leadingBlankLines)
        pages += page
        leadingBlankLines = IntRange.EMPTY
        blocks = mutableListOf()
        used = 0
        if (pages.size == 1 || pages.size % 16 == 0 || priority(page)) publish(pages.toList())
    }
    for (entry in document.entries) {
        checkpoint()
        if (entry is NovelReaderEntry.Image) {
            val imageHeight = (widthPx * 1.15f).toInt().coerceIn(1, heightPx)
            if (used + imageHeight + spacingPx > heightPx && blocks.isNotEmpty()) flush()
            val gap = spacingPx.coerceAtMost((heightPx - imageHeight).coerceAtLeast(0))
            blocks += NovelPageBlock(entry, heightPx = imageHeight, spacingPx = gap)
            used += imageHeight + gap
            if (used >= heightPx) flush()
            continue
        }
        entry as NovelReaderEntry.Text
        val text = entry.text.ifEmpty { "\u00a0" }
        var offset = 0
        while (offset < text.length) {
            // 上一页不足一行时会 flush 后重试，必须在重试时也判断页首。
            if (blocks.isEmpty() && entry.text.isBlank()) {
                val first = if (leadingBlankLines.isEmpty()) entry.line else leadingBlankLines.first
                leadingBlankLines = first..entry.line
                break
            }
            val available = (heightPx - used).coerceAtLeast(0)
            var end = (offset + 4096).coerceAtMost(text.length)
            if (end < text.length && text[end].isLowSurrogate() && text[end - 1].isHighSurrogate()) end--
            var layout = measure(text, offset, end)
            while (end < text.length && layout.size.height <= available) {
                end = (offset + (end - offset) * 2).coerceAtMost(text.length)
                if (end < text.length && text[end].isLowSurrogate() && text[end - 1].isHighSurrogate()) end--
                layout = measure(text, offset, end)
            }
            var fitting = -1
            for (line in 0 until layout.lineCount) {
                if (layout.getLineBottom(line) <= available) fitting = line else break
            }
            if (fitting < 0 && blocks.isNotEmpty()) {
                flush()
                continue
            }
            fitting = fitting.coerceAtLeast(0)
            var next = offset + layout.getLineEnd(fitting, visibleEnd = false)
            if (next < text.length && next > 0 && text[next].isLowSurrogate() && text[next - 1].isHighSurrogate()) next--
            if (next <= offset) {
                next =
                    offset + if (text[offset].isHighSurrogate() && offset + 1 < text.length && text[offset + 1].isLowSurrogate()) 2 else 1
            }
            val measuredHeight = ceil(layout.getLineBottom(fitting)).toInt().coerceAtLeast(1)
            val gap = if (next == text.length) spacingPx.coerceAtMost(
                (available - measuredHeight).coerceAtLeast(0)
            ) else 0
            blocks += NovelPageBlock(
                entry, if (entry.text.isEmpty()) 0 else offset,
                if (entry.text.isEmpty()) "" else text.substring(offset, next), measuredHeight, gap
            )
            used += measuredHeight + gap
            offset = next
            if (offset < text.length || used >= heightPx) flush()
        }
    }
    flush()
    return pages.ifEmpty { listOf(NovelReaderPage(emptyList(), leadingBlankLines)) }
}

/** Preview pagination has no suspending publisher; execute it synchronously without JVM runBlocking. */
private fun <T> runNovelPreview(block: suspend () -> T): T {
    var completed: Result<T>? = null
    block.startCoroutine(object : Continuation<T> {
        override val context = EmptyCoroutineContext
        override fun resumeWith(result: Result<T>) { completed = result }
    })
    return checkNotNull(completed) { "Preview pagination must not suspend" }.getOrThrow()
}
