package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import coil3.size.Dimension
import coil3.size.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReaderTiledImagePlanTest {
    @Test
    fun needsTilingOnlyWhenSampledImageFallsShortOfTargetViewport() {
        assertFalse(
            readerImageNeedsTiling(
                decodedWidth = 800,
                decodedHeight = 1200,
                isSampled = false,
                requestedSize = Size(800, 1200),
            )
        )
        assertFalse(
            readerImageNeedsTiling(
                decodedWidth = 800,
                decodedHeight = 1200,
                isSampled = true,
                requestedSize = Size(Dimension.Pixels(800), Dimension.Undefined),
            )
        )
        assertTrue(
            readerImageNeedsTiling(
                decodedWidth = 182,
                decodedHeight = 4096,
                isSampled = true,
                requestedSize = Size(Dimension.Pixels(1080), Dimension.Undefined),
            )
        )
        assertFalse(
            readerImageNeedsTiling(
                decodedWidth = 80,
                decodedHeight = 1800,
                isSampled = true,
                requestedSize = Size(Dimension.Pixels(1080), Dimension.Pixels(1800)),
            )
        )
        assertTrue(
            readerImageNeedsTiling(
                decodedWidth = 4096,
                decodedHeight = 4096,
                isSampled = true,
                requestedSize = Size(Dimension.Pixels(6000), Dimension.Pixels(6000)),
            )
        )
    }

    @Test
    fun planVisibleReaderTilesMapsVisibleRegionWithContiguousBoundedTiles() {
        val drawn = computeDrawnImageRect(
            layoutSize = IntSize(800, 18000),
            sourceWidth = 800,
            sourceHeight = 18000,
            contentScale = ContentScale.FillWidth,
            alignment = Alignment.Center,
            layoutDirection = LayoutDirection.Ltr,
        )
        val visible = Rect(0f, 5000f, 800f, 6200f)
        val tiles = planVisibleReaderTiles(
            sourceWidth = 800,
            sourceHeight = 18000,
            drawnRect = drawn,
            visibleLocalRect = visible,
            effectiveScale = 1f,
        )
        assertTrue(tiles.isNotEmpty())
        assertTrue(tiles.size <= READER_TILE_MAX_CACHED)
        assertTrue(tiles.all { it.targetWidth <= READER_TILE_MAX_PIXELS && it.targetHeight <= READER_TILE_MAX_PIXELS })
        assertTrue(tiles.any { it.srcTop <= 5000 && it.srcBottom > 5000 })
        assertTrue(tiles.any { it.srcTop < 6200 && it.srcBottom >= 6200 })

        val orderedRows = tiles.sortedBy { it.row }
        for (i in 0 until orderedRows.lastIndex) {
            if (orderedRows[i].row + 1 == orderedRows[i + 1].row && orderedRows[i].col == orderedRows[i + 1].col) {
                assertEquals(orderedRows[i].srcBottom, orderedRows[i + 1].srcTop)
            }
        }
    }

    @Test
    fun planVisibleReaderTilesNeverUpscalesBeyondSourceResolution() {
        val scale = quantizeTileScale(displayedWidthPx = 3200f, sourceWidth = 800)
        assertEquals(1f, scale)
        val drawn = ReaderDrawnImageRect(0f, 0f, 400f, 6000f)
        val tiles = planVisibleReaderTiles(
            sourceWidth = 800,
            sourceHeight = 12000,
            drawnRect = drawn,
            visibleLocalRect = Rect(0f, 1000f, 400f, 1600f),
            effectiveScale = 4f,
        )
        assertTrue(tiles.isNotEmpty())
        assertTrue(tiles.all { it.scalePermille == 1000 })
        assertTrue(tiles.all { it.targetWidth == it.srcRight - it.srcLeft })
        assertTrue(tiles.all { it.targetHeight == it.srcBottom - it.srcTop })
    }
}
