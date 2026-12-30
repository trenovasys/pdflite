package com.trendoc.pdflite.ui.capture

import com.trendoc.pdflite.documents.CapturePage
import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.documents.TextBlock
import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import com.trendoc.pdflite.ui.scan.Enhancement
import com.trendoc.pdflite.ui.scan.CropPoint
import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureReviewTest {
    private fun page(id: String) = CapturePage(
        id = id,
        corners = listOf(CropPoint(0f, 0f), CropPoint(1f, 0f), CropPoint(1f, 1f), CropPoint(0f, 1f)),
        brightness = 0f,
        enhancement = Enhancement()
    )

    private fun text(confidence: Float) = PageText(
        listOf(TextBlock(listOf(TextLine("Printed text", confidence, TextBox(0.1f, 0.1f, 0.9f, 0.2f)))))
    )

    @Test
    fun onlyRecognizedLowConfidencePagesAreFlagged() {
        val pages = listOf(page("a"), page("b"), page("c"))
        val texts = mapOf("a" to text(0.9f), "b" to text(0.5f))
        assertEquals(listOf(2), pagesNeedingTypedReview(pages, texts))
    }

    @Test
    fun editedTextIsNotFlaggedForReview() {
        val pages = listOf(page("a"))
        val texts = mapOf("a" to text(0.5f).copy(edited = "Corrected text"))
        assertEquals(emptyList<Int>(), pagesNeedingTypedReview(pages, texts))
    }
}
