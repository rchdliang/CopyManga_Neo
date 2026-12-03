package com.rchdliang.copymanga_neo.domain.reading

import com.rchdliang.copymanga_neo.domain.model.NovelTextRange
import com.rchdliang.copymanga_neo.domain.text.TraditionalChineseConverter
import com.rchdliang.copymanga_neo.domain.text.displayText

/** Convert each complete line at first use. The viewport, paginator and search share the result. */
class NovelDisplayDocument(val source: NovelTextDocument, val converter: TraditionalChineseConverter? = null) {
    private val converted = converter?.let { dictionary ->
        source.lines.map { line -> lazy { dictionary.convertWithOffsets(line) } }
    }
    val displayed = if (converted == null) source else NovelTextDocument(object : AbstractList<String>() {
        override val size get() = source.lines.size
        override fun get(index: Int) = converted[index].value.text
    })

    fun sourceOffset(line: Int, offset: Int, end: Boolean = false): Int =
        converted?.get(line)?.value?.sourceOffset(offset, end) ?: source.clampCharacter(line, offset)

    fun displayOffset(line: Int, offset: Int, end: Boolean = false): Int =
        converted?.get(line)?.value?.displayOffset(offset, end) ?: source.clampCharacter(line, offset)

    fun sourceRange(range: NovelTextRange) = range.copy(
        startCharacter = sourceOffset(range.startLine, range.startCharacter),
        endCharacter = sourceOffset(range.endLine, range.endCharacter, end = true)
    )

    fun displayRange(range: NovelTextRange) = range.copy(
        startCharacter = displayOffset(range.startLine, range.startCharacter),
        endCharacter = displayOffset(range.endLine, range.endCharacter, end = true)
    )

    fun quote(range: NovelTextRange, original: String): String? =
        if (source.textIn(range) == original) displayed.textIn(displayRange(range)) else null

    fun findMatches(query: String, limit: Int = 500, checkCancellation: () -> Unit = {}): NovelTextSearchResult {
        val result = displayed.findMatches(converter.displayText(query), limit, checkCancellation)
        if (converter == null) return result
        return result.copy(matches = result.matches.map { it.copy(range = sourceRange(it.displayRange)) })
    }

    fun matches(hit: NovelTextMatch, query: String): Boolean {
        val text = displayed.textIn(hit.displayRange) ?: return false
        return sourceRange(hit.displayRange) == hit.range && text.equals(
            converter.displayText(query),
            ignoreCase = true
        )
    }
}
