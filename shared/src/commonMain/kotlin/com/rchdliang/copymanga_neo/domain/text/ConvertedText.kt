package com.rchdliang.copymanga_neo.domain.text

/** A whole line and the UTF-16 boundaries recorded by its dictionary passes. */
class ConvertedText internal constructor(
    val original: String,
    val text: String,
    private val stages: List<ConversionOffsets>
) {
    fun displayOffset(source: Int, end: Boolean = false): Int =
        stages.fold(original.boundary(source, end)) { at, stage -> stage.map(at, end, reverse = false) }

    fun sourceOffset(display: Int, end: Boolean = false): Int =
        stages.foldRight(text.boundary(display, end)) { stage, at -> stage.map(at, end, reverse = true) }
}

private fun String.boundary(offset: Int, end: Boolean): Int {
    val at = offset.coerceIn(0, length)
    if (at in 1 until length && this[at].isLowSurrogate() && this[at - 1].isHighSurrogate()) {
        return if (end) at + 1 else at - 1
    }
    return at
}

private fun String.width(at: Int) =
    if (this[at].isHighSurrogate() && getOrNull(at + 1)?.isLowSurrogate() == true) 2 else 1

/** Only width changes need storage. A many-to-many replacement has two stable outer boundaries. */
internal class ConversionOffsets {
    private data class Span(val source: Int, val sourceEnd: Int, val display: Int, val displayEnd: Int)

    private val spans = mutableListOf<Span>()
    val changed get() = spans.isNotEmpty()

    private fun add(source: Int, sourceEnd: Int, length: Int) {
        val delta = spans.lastOrNull()?.let { it.displayEnd - it.sourceEnd } ?: 0
        val display = source + delta
        spans += Span(source, sourceEnd, display, display + length)
    }

    fun record(input: String, start: Int, end: Int, output: String, base: Int) {
        if (end - start == 1 && output.length == 1) return
        var i = start
        var j = 0
        while (i < end && j < output.length) {
            i += input.width(i)
            j += output.width(j)
        }
        if (i == end && j == output.length) {
            i = start
            j = 0
            while (i < end) {
                val before = input.width(i)
                val after = output.width(j)
                if (before != after) add(base + i, base + i + before, after)
                i += before
                j += after
            }
        } else {
            // Keep identical affixes selectable. For an insertion/deletion, attach the
            // unmatched part to an adjacent code point so both spans stay nonempty.
            var first = start
            var prefix = 0
            while (first < end && prefix < output.length) {
                val width = input.width(first)
                if (first + width >= end || prefix + width >= output.length ||
                    !input.regionMatches(first, output, prefix, width)) break
                first += width
                prefix += width
            }
            var last = end
            var tail = output.length
            while (last > first && tail > prefix) {
                val previous = input.boundary(last - 1, end = false)
                val width = last - previous
                if (previous <= first || tail - width <= prefix ||
                    !input.regionMatches(previous, output, tail - width, width)) break
                last = previous
                tail -= width
            }
            add(base + first, base + last, tail - prefix)
        }
    }

    fun map(offset: Int, end: Boolean, reverse: Boolean): Int {
        val index = spans.binarySearchBy(offset) { if (reverse) it.display else it.source }
        if (index >= 0) return spans[index].let { if (reverse) it.source else it.display }
        val span = spans.getOrNull(-index - 2) ?: return offset
        val fromEnd = if (reverse) span.displayEnd else span.sourceEnd
        val toEnd = if (reverse) span.sourceEnd else span.displayEnd
        return when {
            offset >= fromEnd -> toEnd + (offset - fromEnd)
            end -> toEnd
            reverse -> span.source
            else -> span.display
        }
    }
}
