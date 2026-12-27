package com.trendoc.pdflite.ui.scan

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class EnhanceTest {
    private fun gray(level: Int) = 0xFF000000.toInt() or (level shl 16) or (level shl 8) or level

    @Test
    fun nothingChosenChangesNothing() {
        val pixels = intArrayOf(gray(10), gray(200), gray(30), gray(90))
        val before = pixels.copyOf()
        enhancePixels(pixels, 2, 2, Enhancement())
        assertArrayEquals(before, pixels)
    }

    @Test
    fun grayscaleEvensTheChannels() {
        val pixels = intArrayOf(0xFFFF0000.toInt())
        enhancePixels(pixels, 1, 1, Enhancement(grayscale = true))
        assertEquals(gray(76), pixels[0])
    }

    @Test
    fun contrastStretchesAWashedOutPage() {
        val pixels = IntArray(100) { if (it < 50) gray(90) else gray(190) }
        enhancePixels(pixels, 10, 10, Enhancement(contrast = true))
        assertEquals(gray(0), pixels[0])
        assertEquals(gray(255), pixels[99])
    }

    @Test
    fun sharpenDeepensAnEdgeAndKeepsFlatAreas() {
        val pixels = IntArray(36) { if (it % 6 < 3) gray(100) else gray(150) }
        enhancePixels(pixels, 6, 6, Enhancement(sharpen = true))
        assertEquals(gray(100), pixels[0])
        assertEquals(gray(75), pixels[2])
        assertEquals(gray(175), pixels[3])
    }
}
