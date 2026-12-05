package com.rchdliang.copymanga_neo.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals

class FullResolutionCoverUrlTest {
    @Test fun removesOnlyTheFilenameSizeSuffix() {
        val base = "https://cdn.example/book/cover/1770294774.jpg"
        assertEquals(base, fullResolutionCoverUrl("$base.328x422.jpg"))
        assertEquals(base, fullResolutionCoverUrl(base))
        val query = "?ref=a.jpg.328x422.jpg#b.png.80x80.png"
        assertEquals(base + query, fullResolutionCoverUrl("$base.328x422.WEBP$query"))
        assertEquals(base + query, fullResolutionCoverUrl(base + query))
        assertEquals("cover.328x422.jpg", fullResolutionCoverUrl("cover.328x422.jpg"))
    }
}
