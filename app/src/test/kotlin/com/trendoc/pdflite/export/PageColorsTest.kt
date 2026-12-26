package com.trendoc.pdflite.export

import com.trendoc.pdflite.documents.TextBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageColorsTest {
    private val pixels = IntArray(200 * 200) { 0xF4F4F4 }

    private fun fill(left: Int, top: Int, width: Int, height: Int, color: Int) {
        for (y in top until top + height) for (x in left until left + width) pixels[y * 200 + x] = color
    }

    private fun image() = ColorImage(pixels, 200, 200)

    @Test
    fun plainPaperHasNoBackground() {
        assertTrue(backgroundTiles(image()).isEmpty())
    }

    @Test
    fun aColouredBarKeepsItsColour() {
        fill(0, 80, 200, 40, 0x2060A0)
        val tiles = backgroundTiles(image())
        assertTrue(tiles.isNotEmpty())
        assertTrue(tiles.all { it.color == 0x2060A0 && it.top >= 72 && it.top < 128 })
    }

    @Test
    fun denseTextOnPaperIsNotShaded() {
        for (x in 20 until 180 step 5) fill(x, 90, 3, 20, 0x101010)
        assertTrue(backgroundTiles(image()).isEmpty())
        assertEquals(WHITE, surroundColor(image(), TextBox(0.1f, 0.45f, 0.9f, 0.55f), paperLuma(image())))
    }

    @Test
    fun colourReachesTheRightEdge() {
        fill(100, 80, 100, 40, 0x2060A0)
        assertEquals(200, backgroundTiles(image()).maxOf { it.left + it.width })
    }

    @Test
    fun colouredTextKeepsItsColour() {
        fill(40, 40, 6, 20, 0xC01010)
        fill(60, 40, 6, 20, 0xC01010)
        assertEquals(0xC01010, inkColor(image(), TextBox(0.15f, 0.18f, 0.4f, 0.32f), WHITE))
    }

    @Test
    fun faintGreyTextIsMadeBlack() {
        fill(40, 40, 6, 20, 0x505050)
        assertEquals(BLACK, inkColor(image(), TextBox(0.15f, 0.18f, 0.4f, 0.32f), WHITE))
    }
}
