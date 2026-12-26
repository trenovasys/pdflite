package com.trendoc.pdflite.ocr

import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.documents.TextBlock
import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import org.junit.Assert.assertEquals
import org.junit.Test

class MergeReadingsTest {
    private fun page(vararg lines: TextLine) = PageText(lines.map { TextBlock(listOf(it)) })

    private fun line(text: String, left: Float, confidence: Float) =
        TextLine(text, confidence, TextBox(left, 0.1f, left + 0.1f, 0.12f))

    private fun texts(page: PageText) = page.blocks.flatMap { it.lines }.map { it.text }

    @Test
    fun addsWhatOnlyTheSecondReadingFound() {
        val merged = mergeReadings(page(line("D+", 0.1f, 0.8f)), page(line("B+", 0.5f, 0.6f)))
        assertEquals(listOf("D+", "B+"), texts(merged))
    }

    @Test
    fun keepsTheMoreConfidentOfTwoReadings() {
        val merged = mergeReadings(
            page(line("thot", 0.1f, 0.4f), line("same", 0.5f, 0.9f)),
            page(line("that", 0.1f, 0.9f), line("sane", 0.5f, 0.5f))
        )
        assertEquals(listOf("that", "same"), texts(merged))
    }
}
