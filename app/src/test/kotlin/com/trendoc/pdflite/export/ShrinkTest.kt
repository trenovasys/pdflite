package com.trendoc.pdflite.export

import org.junit.Assert.assertEquals
import org.junit.Test

class ShrinkTest {
    @Test
    fun everyPixelCountsTowardsTheSmallerPicture() {
        val source = IntArray(8 * 4) { if (it % 2 == 0) 0xFF000000.toInt() else 0xFFC8C8C8.toInt() }

        val small = shrunk(8, 4, 4) { top, rows, into -> source.copyInto(into, 0, top * 8, (top + rows) * 8) }

        assertEquals(4, small.width)
        assertEquals(2, small.height)
        small.pixels.forEach { assertEquals(0xFF646464.toInt(), it) }
    }
}
