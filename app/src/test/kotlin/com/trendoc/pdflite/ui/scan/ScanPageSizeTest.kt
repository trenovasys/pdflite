package com.trendoc.pdflite.ui.scan

import org.junit.Assert.assertEquals
import org.junit.Test

class ScanPageSizeTest {
    @Test
    fun portraitPageUsesA4Height() {
        val (width, height) = scanPageSize(1000, 2000)
        assertEquals(421f, width, 0.01f)
        assertEquals(842f, height, 0.01f)
    }

    @Test
    fun landscapePageUsesA4Width() {
        val (width, height) = scanPageSize(2000, 1000)
        assertEquals(842f, width, 0.01f)
        assertEquals(421f, height, 0.01f)
    }
}
