package com.trendoc.pdflite.ui.scan

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrightnessTest {
    @Test
    fun zeroLevelChangesNothing() {
        assertArrayEquals(IntArray(256) { it }, brightnessTable(0f))
    }

    @Test
    fun brighteningLiftsMidTonesAndKeepsBlackAndWhite() {
        val table = brightnessTable(1f)
        assertEquals(0, table[0])
        assertEquals(255, table[255])
        assertTrue(table[80] > 120)
    }

    @Test
    fun alphaIsPreserved() {
        val pixels = intArrayOf(0xFF404040.toInt())
        applyBrightness(pixels, brightnessTable(1f))
        assertEquals(0xFF, pixels[0] ushr 24)
    }

    @Test
    fun onlyDimPhotosGetASuggestion() {
        assertEquals(0f, suggestedBrightness(intArrayOf(0xFFDCDCDC.toInt())), 0f)
        assertEquals(0.35f, suggestedBrightness(intArrayOf(0xFF303030.toInt())), 0.001f)
    }
}
