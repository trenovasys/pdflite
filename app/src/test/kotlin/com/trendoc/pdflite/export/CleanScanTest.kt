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
    fun aDarkPictureBesideTheSpineStillSplits() {
        val book = scene(400, 240) { x, y ->
            x in 40..359 && y in 40..199 && x !in 198..201 && !(x in 60..197 && y in 40..53)
        }

        assertEquals(2, findBookPages(book).size)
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
    fun aWordCutByThePageEdgeWidensThePage() {
        val page = scene(240, 400) { x, y -> x in 30..209 && y in 40..359 }
        val cut = com.trendoc.pdflite.documents.TextBox(0.09f, 0.5f, 0.2f, 0.52f)

        val pages = findBookPages(page, print = listOf(cut))

        assertTrue(pages[0][0].x < cut.left)
        assertTrue(pages[0][3].x < cut.left)
    }

    @Test
    fun aSheetWithLinesRunningAcrossItIsNotABook() {
        val sheet = scene(400, 240) { x, y -> x in 40..359 && y in 40..199 && x !in 198..201 }
        val lines = listOf(0.2f, 0.5f, 0.7f).map { com.trendoc.pdflite.documents.TextBox(0.2f, it, 0.8f, it + 0.04f) }

        assertEquals(1, findBookPages(sheet, lines = lines).size)
    }

    @Test
    fun aPictureWithNoPaperGivesNothing() {
        assertTrue(findBookPages(scene(200, 200) { _, _ -> false }).isEmpty())
    }

    @Test
    fun faintPrintOnBrightPaperSurvives() {
        val faint = 0xFFC8C8C8.toInt()
        val bright = 0xFFEBEBEB.toInt()
        val page = ColourImage(IntArray(160 * 160) { if (it % 160 in 70..73) faint else bright }, 160, 160)

        whiten(page)

        assertTrue((page.pixels[0] and 0xFF) - (page.pixels[71] and 0xFF) >= 28)
    }

    @Test
    fun dimPaperBecomesNearlyWhiteAndInkStaysDark() {
        val page = ColourImage(IntArray(160 * 160) { if (it % 160 in 70..73) DARK else PAPER }, 160, 160)

        whiten(page)

        assertTrue((page.pixels[0] and 0xFF) > 230)
        assertTrue((page.pixels[71] and 0xFF) < 80)
    }
}
