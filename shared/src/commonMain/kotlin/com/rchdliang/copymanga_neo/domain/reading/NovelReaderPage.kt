package com.rchdliang.copymanga_neo.domain.reading

/** A fragment is measured in display coordinates. Reading records always use sourceStart. */
data class NovelPageBlock(
    val entry: NovelReaderEntry,
    val displayStart: Int = 0,
    val text: String = "",
    val heightPx: Int,
    val spacingPx: Int = 0
) {
    val sourceStart: Int get() = (entry as? NovelReaderEntry.Text)?.let {
        it.display?.sourceOffset(it.line, displayStart)
    } ?: displayStart

    fun containsSource(line: Int, character: Int): Boolean {
        val paragraph = entry as? NovelReaderEntry.Text ?: return false
        if (paragraph.line != line) return false
        val offset = paragraph.display?.displayOffset(line, character) ?: character
        val end = displayStart + text.length
        return offset in displayStart until end || offset == end && end == paragraph.text.length
    }
}

data class NovelReaderPage(
    val blocks: List<NovelPageBlock>,
    // 页首省略的空行仍属于本页，保留原始书签和进度坐标。
    val leadingBlankLines: IntRange = IntRange.EMPTY
) {
    fun containsText(line: Int, character: Int): Boolean =
        line in leadingBlankLines || blocks.any { it.containsSource(line, character) }
}

fun novelPageFor(pages: List<NovelReaderPage>, line: Int, character: Int, section: String): Int {
    if (section.isNotEmpty()) {
        val imagePage = pages.indexOfFirst { page ->
            page.blocks.any { (it.entry as? NovelReaderEntry.Image)?.section?.key == section }
        }
        if (imagePage >= 0) return imagePage
    }
    val exact = pages.indexOfFirst { it.containsText(line, character) }
    if (exact >= 0) return exact
    val following = pages.indexOfFirst { page ->
        page.blocks.any {
            val text = it.entry as? NovelReaderEntry.Text
            text != null && (text.line > line || text.line == line && it.sourceStart >= character)
        }
    }
    return if (following >= 0) following else pages.lastIndex.coerceAtLeast(0)
}
