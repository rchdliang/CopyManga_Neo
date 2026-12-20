package com.rchdliang.copymanga_neo.multiplatform.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExternalLinkTest {
    @Test
    fun parsesSupportedCopyMangaAndNovelLinks() {
        assertEquals(ExternalLink.Comic("abc"), parseExternalLink("https://www.copy3000.com/comic/abc"))
        assertEquals(ExternalLink.Comic("abc"), parseExternalLink("https://www.2026copy.com/comic/abc"))
        assertEquals(
            ExternalLink.Novel("xyz"),
            parseExternalLink("某漫画\nhttps://www.2025copy.com/book/xyz?a=1")
        )
        assertEquals(
            ExternalLink.Comic("abc"),
            parseExternalLink("https://copymanga.tv/comic/abc/chapter/uuid-1")
        )
        assertEquals(
            ExternalLink.Comic("abc"),
            parseExternalLink("https://m.mangacopy.com/h5/details/comic/abc")
        )
        assertEquals(ExternalLink.Novel("xyz"), parseExternalLink("copymanganeo://book/xyz"))
        assertEquals(
            ExternalLink.Comic("abc"),
            parseExternalLink("看看这部漫画 https://www.copy3000.com/comic/abc。")
        )
    }

    @Test
    fun rejectsUnsupportedOrInvalidLinks() {
        assertNull(parseExternalLink("https://github.com/comic/abc"))
        assertNull(parseExternalLink("https://www.copy3000.com/comic/..%2Fx"))
        assertNull(parseExternalLink("https://www.copy3000.com/comics"))
    }

    @Test
    fun validatesFactoryArguments() {
        assertEquals(ExternalLink.Novel("xyz"), ExternalLink.of("novel", "xyz"))
        assertNull(ExternalLink.of("x", "y"))
    }
}
