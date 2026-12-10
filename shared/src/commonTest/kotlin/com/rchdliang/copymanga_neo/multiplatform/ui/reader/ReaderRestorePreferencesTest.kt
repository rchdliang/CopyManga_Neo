package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.rchdliang.copymanga_neo.domain.model.ReaderToolsSettings
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoItem
import com.rchdliang.copymanga_neo.data.local.portable.PortableBackupCodec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.*

class ReaderRestorePreferencesTest {
    @Test fun readingInfoKeepsReleaseColorsAndRoundTripsGrayLevels() {
        val release = Json.decodeFromString<ReaderToolsSettings>(
            """{"readingInfo":{"items":{"PAGES":{"position":"BOTTOM_RIGHT","darkText":true},"CLOCK":{"position":"TOP_LEFT"}}}}"""
        )
        assertEquals(0, release.readingInfo[ReaderInfoItem.PAGES].resolvedGray)
        assertEquals(255, release.readingInfo[ReaderInfoItem.CLOCK].resolvedGray)
        assertTrue(release.avoidImageCutout)
        assertEquals(12, release.readingInfo.horizontalMarginDp)
        assertEquals(6, release.readingInfo.topMarginDp)
        assertEquals(6, release.readingInfo.bottomMarginDp)
        val updated = release.copy(avoidImageCutout = false, readingInfo = release.readingInfo.update(ReaderInfoItem.CLOCK) {
            it.withGray(143).copy(fontSizeSp = 21, outlineDp = 3)
        }.copy(horizontalMarginDp = 21, topMarginDp = 9, bottomMarginDp = 17))
        val backup = PortableBackupCodec.tools(updated)
        val restored = PortableBackupCodec.tools(backup)
        assertEquals(updated, restored)
        assertFalse(PortableBackupCodec.tools(JsonObject(backup - "avoidImageCutout"), fallbackAvoidImageCutout = false).avoidImageCutout)
        assertEquals(143, restored.readingInfo[ReaderInfoItem.CLOCK].resolvedGray)
        assertEquals(release.readingInfo,
            PortableBackupCodec.tools(JsonObject(backup - "readingInfo"), release.readingInfo).readingInfo)
    }

    @Test fun defaultsAndIndependentLevelsSurviveSaveAndBackup() {
        val defaults = ReaderToolsSettings()
        assertEquals(ReaderRestoreLevel.M, defaults.restoreSelection().level)
        var value = defaults.withRestoreMode(ReaderRestoreMode.RESTORE).withRestoreLevel(ReaderRestoreLevel.UL)
        value = value.withRestoreMode(ReaderRestoreMode.SOFT)
        assertEquals(ReaderRestoreLevel.M, value.restoreSelection().level)
        value = value.withRestoreLevel(ReaderRestoreLevel.S).withRestoreMode(ReaderRestoreMode.OFF)
        assertEquals("UL", value.restoreLevel)
        assertEquals("S", value.restoreSoftLevel)
        assertEquals(ReaderRestoreLevel.S, value.restoreSelection().level)
        val json = Json { encodeDefaults = true }
        assertEquals(value, json.decodeFromString<ReaderToolsSettings>(json.encodeToString(value)))
        assertEquals(value, PortableBackupCodec.tools(PortableBackupCodec.tools(value)))
        assertEquals(ReaderRestoreLevel.UL, value.withRestoreMode(ReaderRestoreMode.RESTORE).restoreSelection().level)
        assertEquals(ReaderRestoreLevel.M, json.decodeFromString<ReaderToolsSettings>("{}").restoreSelection().level)
    }

    @Test fun adjustmentMaximizesOnceAndRestoresPriorZoomAndPanOnExit() {
        val zoom = ReaderZoomState()
        zoom.updateViewport(IntSize(1000, 800))
        zoom.transform(2f, zoom.viewportCenter(), Offset(20f, -40f), READER_MAX_SCALE)
        val entryView = zoom.snapshot()
        val state = ReaderQualityAdjustmentState()
        state.begin("page", zoom)
        assertEquals(READER_MAX_SCALE, zoom.scale)
        zoom.transform(.4f, zoom.viewportCenter(), Offset.Zero, READER_MAX_SCALE)
        zoom.pan(Offset(50f, 20f))
        val observing = zoom.snapshot()
        state.begin("page", zoom)
        assertEquals(observing, zoom.snapshot())
        state.finish()
        assertEquals(entryView, zoom.snapshot())
        assertFalse(state.active)
    }

    @Test fun changingPageAndClosingRestoreEachPagesEntryView() {
        val first = ReaderZoomState().apply { updateViewport(IntSize(1000, 800)) }
        val second = ReaderZoomState().apply { updateViewport(IntSize(1000, 800)) }
        second.transform(2f, second.viewportCenter(), Offset(50f, 20f), READER_MAX_SCALE)
        val firstEntry = first.snapshot()
        val secondEntry = second.snapshot()
        val state = ReaderQualityAdjustmentState()
        state.begin("first", first, Offset(250f, 400f))
        assertEquals(1250f, first.offset.x)
        state.begin("second", second)
        assertEquals(firstEntry, first.snapshot())
        assertEquals(5f, second.scale)
        state.finish()
        assertEquals(secondEntry, second.snapshot())
    }

    @Test fun continuousMaximumAppliesOnceEvenWhenViewportArrivesLater() {
        val state = ReaderQualityAdjustmentState()
        state.begin("page", null, maximum = READER_CONTINUOUS_MAX_SCALE)
        val zoom = ReaderZoomState().apply { updateViewport(IntSize(1000, 800)) }
        zoom.transform(1.5f, zoom.viewportCenter(), Offset(30f, -20f), READER_CONTINUOUS_MAX_SCALE)
        val entryView = zoom.snapshot()
        state.attach(zoom)
        assertEquals(3f, zoom.scale)
        zoom.transform(.5f, zoom.viewportCenter(), Offset(40f, 20f), 3f)
        val observing = zoom.snapshot()
        state.begin("page", zoom, maximum = 3f)
        assertEquals(observing, zoom.snapshot())
        val replacement = ReaderZoomState().apply { updateViewport(IntSize(1000, 800)) }
        state.attach(replacement)
        assertEquals(entryView, zoom.snapshot())
        assertEquals(observing, replacement.snapshot())
        state.finish()
        assertEquals(entryView, replacement.snapshot())
        state.begin("page", replacement, maximum = 3f)
        assertEquals(3f, replacement.scale)
    }
}
