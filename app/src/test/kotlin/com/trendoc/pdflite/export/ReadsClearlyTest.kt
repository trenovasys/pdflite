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
    fun correctedTextIsAlwaysTyped() {
        assertTrue(readsClearly(page(0.5f, edited = "Energy transfers")))
    }
}
