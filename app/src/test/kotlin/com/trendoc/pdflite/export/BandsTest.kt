package com.trendoc.pdflite.export

import org.junit.Assert.assertEquals
import org.junit.Test

private const val PAGE_WHITE = 0xFFFFFFFF.toInt()
private const val BAND_RED = 0xFFC00000.toInt()

class BandsTest {
    private fun page(inside: (Int, Int) -> Boolean) =
        ColorImage(IntArray(800 * 400) { if (inside(it % 800, it / 800)) BAND_RED else PAGE_WHITE }, 800, 400)

    @Test
    fun aFilledHeadingRowIsFoundAcrossItsWholeWidth() {
        val colors = page { x, y -> x in 40..759 && y in 40..99 && !(x in 60..200 && y in 60..79 && x % 3 == 0) }

        val bands = findBands(colors, emptyList())

        assertEquals(1, bands.size)
        assertEquals(0.05f, bands[0].box.left, 0.01f)
        assertEquals(0.95f, bands[0].box.right, 0.01f)
        assertEquals(0xC00000, bands[0].color)
    }

    @Test
    fun aRoundShapeIsNotABand() {
        val colors = page { x, y -> (x - 400) * (x - 400) + (y - 200) * (y - 200) < 150 * 150 }

        assertEquals(0, findBands(colors, emptyList()).size)
    }
}
