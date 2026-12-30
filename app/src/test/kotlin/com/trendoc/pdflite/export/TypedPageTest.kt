package com.trendoc.pdflite.export

import com.trendoc.pdflite.documents.PlacedLine
import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SIZE = 400

class TypedPageTest {
    private val pixels = IntArray(SIZE * SIZE) { WHITE }

    private fun image() = ColorImage(pixels, SIZE, SIZE)

    private fun line(text: String, left: Float, top: Float, height: Float = 0.03f, confidence: Float = 0.9f) =
        PlacedLine(TextLine(text, confidence, TextBox(left, top, left + 0.5f, top + height)), text, false)

    @Test
    fun linesOfOneParagraphShareTheirEdgeAndSize() {
        val page = typePage(
            listOf(line("first part of a line", 0.1f, 0.2f), line("second part of it", 0.11f, 0.235f, 0.033f)),
            image(),
            emptyList()
        )

        assertEquals(1, page.lines.map { it.left }.distinct().size)
        assertEquals(1, page.lines.map { it.size }.distinct().size)
    }

    @Test
    fun unsureReadingsAndPictureTextAreLeftOut() {
        val page = typePage(
            listOf(line("kept", 0.1f, 0.1f), line("scribble", 0.1f, 0.3f, confidence = 0.1f), line("inside", 0.1f, 0.6f)),
            image(),
            listOf(TextBox(0f, 0.5f, 1f, 0.8f))
        )

        assertEquals(listOf("kept"), page.lines.map { it.placed.text })
    }

    @Test
    fun textOnAColouredBoxGetsOnePanel() {
        for (y in 60 until 200) for (x in 0 until SIZE) pixels[y * SIZE + x] = 0x90C8E0

        val page = typePage(
            listOf(line("one item", 0.2f, 0.2f), line("another item", 0.2f, 0.3f)),
            image(),
            emptyList()
        )

        assertEquals(1, page.panels.size)
        assertTrue(page.panels[0].box.top < 0.2f && page.panels[0].box.bottom > 0.33f)
    }

    @Test
    fun largeTextIsAHeading() {
        val page = typePage(
            listOf(line("Title", 0.1f, 0.05f, 0.07f), line("body text", 0.1f, 0.2f), line("more body", 0.1f, 0.4f)),
            image(),
            emptyList()
        )

        assertEquals(listOf("Title"), page.lines.filter { it.heading }.map { it.placed.text })
    }

    @Test
    fun crowdedLinesDoNotOverlap() {
        val page = typePage(
            listOf(line("one", 0.1f, 0.2f), line("two", 0.1f, 0.205f), line("three", 0.1f, 0.21f)),
            image(),
            emptyList()
        )

        page.lines.zipWithNext { first, second -> assertTrue(second.middle - first.middle >= first.size) }
    }
}
