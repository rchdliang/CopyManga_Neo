package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import com.rchdliang.copymanga_neo.domain.model.NovelSection
import com.rchdliang.copymanga_neo.domain.reading.NovelReaderDocument
import com.rchdliang.copymanga_neo.domain.reading.NovelTextDocument
import kotlin.test.Test
import kotlin.test.assertEquals

class NovelProgressSeekTest {
    private fun document(text: String, sections: List<NovelSection> = emptyList()) =
        NovelReaderDocument(NovelTextDocument.decode(text.encodeToByteArray(), "UTF-8"), sections)

    @Test fun progressLocatesCharactersWithinALineAndBothVolumeEnds() {
        val volume = document("abcdefgh")
        assertEquals(NovelReaderLocation(), volume.locationAtProgress(0f))
        assertEquals(NovelReaderLocation(0, 6), volume.locationAtProgress(.75f))
        assertEquals(NovelReaderLocation(0, 8), volume.locationAtProgress(1f))
        assertEquals(NovelReaderLocation(), document("").locationAtProgress(1f))
    }

    @Test fun progressRespectsUtf16BoundariesAndATrailingIllustration() {
        val volume = document("one\nA🙂B\nthree", listOf(NovelSection("end", "插图", 2, 3, 3, "preview://end")))
        assertEquals(NovelReaderLocation(1, 1), volume.locationAtProgress(.5f))
        assertEquals(NovelReaderLocation(2, fraction = 1.0, section = "end"), volume.locationAtProgress(1f))
    }

    @Test fun anIllustratedLineStartsAtItsImageAndCanStillBeSoughtWithinTheText() {
        val volume = document("one\nabcdefgh\nthree\nfour", listOf(NovelSection("inline", "插图", 2, 1, 1, "preview://inline")))
        assertEquals(NovelReaderLocation(1, section = "inline"), volume.locationAtProgress(.25f))
        assertEquals(NovelReaderLocation(1, 4), volume.locationAtProgress(.375f))
    }
}
