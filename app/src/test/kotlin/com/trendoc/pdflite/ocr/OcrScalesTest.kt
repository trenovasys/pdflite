package com.trendoc.pdflite.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrScalesTest {
    @Test
    fun smallPagesAreEnlargedAndRetried() {
        assertEquals(listOf(2f, 3f), ocrScales(1000))
    }

    @Test
    fun largePagesStartAtTheirOwnSize() {
        assertEquals(1f, ocrScales(3000).first())
        assertTrue(ocrScales(3000).all { it * 3000 <= 4000f })
    }

    @Test
    fun enlargementIsLimited() {
        assertEquals(listOf(3f), ocrScales(200))
    }

    @Test
    fun emptyImagesAreNotRead() {
        assertTrue(ocrScales(0).isEmpty())
    }
}
