package com.trendoc.pdflite.export

import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.documents.TextBlock
import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import com.trendoc.pdflite.documents.correctedLines
import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureExportTest {
    private val lines = listOf(listOf("We", "hope", "thot"), listOf("you", "enjoy", "it"))

    @Test
    fun correctedWordsStayOnTheirLine() {
        val edited = "We hope that you really enjoy it".split(' ')
        assertEquals(listOf("We hope that", "you really enjoy it"), correctedLines(lines, edited))
    }

    @Test
    fun removedWordsLeaveTheirLine() {
        assertEquals(listOf("We thot", ""), correctedLines(lines, listOf("We", "thot")))
    }

    @Test
    fun placedLinesUseTheOriginalBoxAndTheCorrection() {
        val box = TextBox(0.1f, 0.1f, 0.9f, 0.2f)
        val text = PageText(listOf(TextBlock(listOf(TextLine("thot", 0.4f, box, slope = 0.05f)))), edited = "that")
        val placed = text.placedLines().single()
        assertEquals("that", placed.text)
        assertEquals(box, placed.line.box)
    }

    @Test
    fun aLevelLineSitsInsideItsBox() {
        val at = placeLine(TextLine("a", 1f, TextBox(0.1f, 0.1f, 0.6f, 0.2f)), 100f, 200f)
        assertEquals(10f, at.x, 0.01f)
        assertEquals(50f, at.length, 0.01f)
        assertEquals(20f, at.size, 0.01f)
        assertEquals(164f, at.y, 0.01f)
    }
}
