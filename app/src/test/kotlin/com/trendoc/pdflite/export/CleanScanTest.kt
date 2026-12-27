package com.trendoc.pdflite.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DARK = 0xFF202020.toInt()
private const val PAPER = 0xFF808080.toInt()

class CleanScanTest {
    private fun scene(width: Int, height: Int, inside: (Int, Int) -> Boolean) =
        ColourImage(IntArray(width * height) { if (inside(it % width, it / width)) PAPER else DARK }, width, height)

    @Test
    fun anOpenBookGivesTwoPages() {
        val book = scene(400, 240) { x, y -> x in 40..359 && y in 40..199 && x !in 198..201 }

        val pages = findBookPages(book)

        assertEquals(2, pages.size)
        assertEquals(0.1f, pages[0][0].x, 0.06f)
        assertEquals(0.9f, pages[1][1].x, 0.06f)
    }

    @Test
    fun aFlatLandscapeSheetStaysWhole() {
        assertEquals(1, findBookPages(scene(400, 240) { x, y -> x in 40..359 && y in 30..209 }).size)
    }

    @Test
    fun aLineRuledDownTheMiddleIsNotASpine() {
        val table = scene(400, 240) { x, y -> x in 40..359 && y in 30..209 && !(x in 198..201 && y in 60..179) }

        assertEquals(1, findBookPages(table).size)
    }

    @Test
    fun aSinglePageStaysOnePage() {
        assertEquals(1, findBookPages(scene(240, 400) { x, y -> x in 30..209 && y in 40..359 }).size)
    }

    @Test
    fun aPictureWithNoPaperGivesNothing() {
        assertTrue(findBookPages(scene(200, 200) { _, _ -> false }).isEmpty())
    }

    @Test
    fun dimPaperBecomesNearlyWhiteAndInkStaysDark() {
        val page = ColourImage(IntArray(160 * 160) { if (it % 160 in 70..73) DARK else PAPER }, 160, 160)

        whiten(page)

        assertTrue((page.pixels[0] and 0xFF) > 230)
        assertTrue((page.pixels[71] and 0xFF) < 80)
    }
}
