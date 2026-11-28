package com.rchdliang.copymanga_neo.multiplatform.platform

import java.awt.image.BufferedImage
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class WindowsPublicClipboardTest {
    @Test fun readsUnicodeUntilFirstAlignedTerminatorWithinTheAllocation() {
        val expected = "AĀ中文😀"
        val text = (expected + '\u0000' + "padding").toByteArray(Charsets.UTF_16LE)
        assertEquals(expected, decodeWindowsClipboardText(text))
        assertEquals("", decodeWindowsClipboardText(byteArrayOf(0, 0, 55)))
        assertFailsWith<IllegalStateException> {
            decodeWindowsClipboardText(byteArrayOf(65, 0, 0))
        }
    }

    @Test fun bitmapV5PreservesRowOrderAlphaAndChannelMasks() {
        val image = BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB)
        val colors = intArrayOf(0xFF102030.toInt(), 0x80010203.toInt(), 0x00445566, 0x12345678)
        image.setRGB(0, 0, 2, 2, colors, 0, 2)
        val dib = ByteBuffer.wrap(windowsClipboardDib(image)).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(124 + 16, dib.capacity())
        assertEquals(124, dib.getInt(0))
        assertEquals(2, dib.getInt(4))
        assertEquals(-2, dib.getInt(8))
        assertEquals(1, dib.getShort(12).toInt())
        assertEquals(32, dib.getShort(14).toInt())
        assertEquals(3, dib.getInt(16))
        assertEquals(16, dib.getInt(20))
        assertEquals(0x00FF0000, dib.getInt(40))
        assertEquals(0x0000FF00, dib.getInt(44))
        assertEquals(0x000000FF, dib.getInt(48))
        assertEquals(0xFF000000.toInt(), dib.getInt(52))
        assertEquals(0x73524742, dib.getInt(56))
        dib.position(124)
        val pixels = IntArray(4)
        dib.asIntBuffer().get(pixels)
        assertContentEquals(colors, pixels)
    }
}
