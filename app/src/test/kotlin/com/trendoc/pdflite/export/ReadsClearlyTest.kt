package com.trendoc.pdflite.export

import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.documents.TextBlock
import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadsClearlyTest {
    private fun page(confidence: Float, edited: String? = null) = PageText(
        listOf(TextBlock(listOf(TextLine("Energy transfers", confidence, TextBox(0.1f, 0.1f, 0.9f, 0.15f))))),
        edited
    )

    @Test
    fun clearPrintIsTyped() {
        assertTrue(readsClearly(page(0.9f)))
    }

    @Test
    fun aDoubtfulPageStaysAPicture() {
        assertFalse(readsClearly(page(0.5f)))
        assertFalse(readsClearly(null))
    }

    @Test
    fun fragmentedCharacterRecognitionIsRejectedEvenWithHighConfidence() {
        val fragmented = PageText(
            listOf(TextBlock(listOf(TextLine(
                "T h i s i s a b a d l y s p l i t s e n t e n c e",
                0.98f,
                TextBox(0.1f, 0.1f, 0.9f, 0.15f)
            ))))
        )
        assertFalse(readsClearly(fragmented))
    }

    @Test
    fun normalSentenceWithHighConfidenceRemainsEligible() {
        val readable = PageText(
            listOf(TextBlock(listOf(TextLine(
                "Energy transfers from one object to another object.",
                0.96f,
                TextBox(0.1f, 0.1f, 0.9f, 0.15f)
            ))))
        )
        assertTrue(readsClearly(readable))
    }

    @Test
    fun shortButValidPrintedTextCanBeTyped() {
        val short = PageText(
            listOf(TextBlock(listOf(TextLine(
                "Food chains",
                0.98f,
                TextBox(0.1f, 0.1f, 0.9f, 0.15f)
            ))))
        )
        assertTrue(readsClearly(short))
    }

    @Test
    fun punctuationOnlyTextIsNotTyped() {
        val punctuation = PageText(
            listOf(TextBlock(listOf(TextLine(
                "---",
                0.99f,
                TextBox(0.1f, 0.1f, 0.9f, 0.15f)
            ))))
        )
        assertFalse(readsClearly(punctuation))
    }

    @Test
    fun correctedTextIsAlwaysTyped() {
        assertTrue(readsClearly(page(0.5f, edited = "Energy transfers")))
    }
}
