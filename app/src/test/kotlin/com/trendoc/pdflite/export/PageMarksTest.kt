package com.trendoc.pdflite.export

import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import com.trendoc.pdflite.documents.TextWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageMarksTest {
    private val pixels = IntArray(600 * 400) { 230 }

    private fun fill(left: Int, top: Int, width: Int, height: Int) {
        for (y in top until top + height) for (x in left until left + width) pixels[y * 600 + x] = 20
    }

    private fun image() = GrayImage(pixels, 600, 400)

    @Test
    fun findsATableGrid() {
        listOf(100, 150, 200).forEach { fill(50, it, 401, 2) }
        listOf(50, 250, 450).forEach { fill(it, 100, 2, 102) }
        assertEquals(6, findTableRules(image()).size)
    }

    @Test
    fun ignoresALoneLine() {
        fill(50, 100, 400, 2)
        assertEquals(emptyList<Rule>(), findTableRules(image()))
    }

    @Test
    fun findsABulletBeforeALine() {
        fill(70, 106, 8, 8)
        val bulleted = TextLine("plants", 1f, TextBox(100f / 600, 100f / 400, 200f / 600, 120f / 400))
        val plain = bulleted.copy(text = "forces", box = TextBox(100f / 600, 200f / 400, 200f / 600, 220f / 400))
        assertEquals(setOf(bulleted), findBullets(image(), listOf(bulleted, plain)).keys)
    }

    @Test
    fun wordsKeepTheirOwnColumns() {
        val words = listOf(
            TextWord("ENGLISH", 1f, TextBox(0.1f, 0.1f, 0.3f, 0.12f)),
            TextWord("75", 1f, TextBox(0.6f, 0.1f, 0.65f, 0.12f))
        )
        val line = TextLine("ENGLISH 75", 1f, TextBox(0.1f, 0.1f, 0.65f, 0.12f), words)
        assertEquals(listOf(0.1f, 0.6f), wordLines(line).map { it.box.left })
    }

    @Test
    fun aDimlyLitPageIsNotTreatedAsDark() {
        pixels.fill(100)
        assertFalse(isOnDarkBackground(image(), TextBox(0.1f, 0.1f, 0.5f, 0.2f)))
    }

    @Test
    fun weightIsOnlyJudgedForCrispInk() {
        val box = TextBox(100f / 600, 100f / 400, 300f / 600, 130f / 400)
        (110 until 280 step 10).forEach { fill(it, 105, 3, 20) }
        assertTrue(strokeWeight(image(), TextLine("abc", 1f, box)) > 0f)
        for (i in pixels.indices) if (pixels[i] == 20) pixels[i] = 110
        assertEquals(0f, strokeWeight(image(), TextLine("abc", 1f, box)), 0f)
    }

    @Test
    fun aBannerIsFilledToItsEdges() {
        fill(50, 100, 500, 40)
        val area = darkArea(image(), TextBox(200f / 600, 110f / 400, 400f / 600, 130f / 400))
        assertEquals(TextBox(50f / 600, 100f / 400, 550f / 600, 140f / 400), area)
    }
}
