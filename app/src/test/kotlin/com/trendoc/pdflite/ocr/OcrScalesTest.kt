package com.trendoc.pdflite.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.documents.TextBlock
import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import org.junit.Test

class OcrScalesTest {
    @Test
    fun smallPagesAreEnlargedAndRetried() {
        assertEquals(listOf(2f, 3f), ocrScales(1000))
    }

    @Test
    fun largePagesStartAtTheirOwnSize() {
        assertEquals(1f, ocrScales(3000).first())
        assertTrue(ocrScales(3000).all { it * 3000 <= 4000f })
    }

    @Test
    fun enlargementIsLimited() {
        assertEquals(listOf(3f), ocrScales(200))
    }

    @Test
    fun emptyImagesAreNotRead() {
        assertTrue(ocrScales(0).isEmpty())
    }
    private fun page(text: String, confidence: Float = 0.9f) = PageText(
        listOf(TextBlock(listOf(TextLine(text, confidence, TextBox(0.1f, 0.1f, 0.9f, 0.2f)))))
    )

    @Test
    fun enhancedRetryIsSkippedForClearCompleteText() {
        assertTrue(!needsEnhancedRetry(page("Energy is the ability to do work and cause changes.")))
    }

    @Test
    fun enhancedRetryRunsForLowConfidenceText() {
        assertTrue(needsEnhancedRetry(page("Energy is the ability to do work and cause changes.", 0.55f)))
    }

    @Test
    fun enhancedRetryRunsForFragmentedText() {
        assertTrue(needsEnhancedRetry(page("T h e p l a n t s m a k e f o o d i n l e a v e s")))
    }

    @Test
    fun enhancedRetryRunsWhenVeryLittleTextWasRecognized() {
        assertTrue(needsEnhancedRetry(page("Short text")))
    }
}
