package com.trendoc.pdflite.export

import com.trendoc.pdflite.documents.PlacedLine
import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TypedLayoutSafetyTest {
    private fun line(left: Float, top: Float, right: Float, bottom: Float) = TypedLine(
        PlacedLine(TextLine("sample", 0.95f, TextBox(left, top, right, bottom)), "sample", false),
        left,
        right,
        (top + bottom) / 2f,
        bottom - top,
        false,
        WHITE
    )

    @Test
    fun separateTextRowsAreSafe() {
        assertTrue(hasSafeTypedLayout(TypedPage(emptyList(), listOf(
            line(0.1f, 0.1f, 0.8f, 0.14f),
            line(0.1f, 0.2f, 0.8f, 0.24f)
        ))))
    }

    @Test
    fun overlappingTextRowsAreRejected() {
        assertFalse(hasSafeTypedLayout(TypedPage(emptyList(), listOf(
            line(0.1f, 0.1f, 0.8f, 0.16f),
            line(0.12f, 0.12f, 0.75f, 0.18f)
        ))))
    }

    @Test
    fun emptyOrOutOfPageLayoutsAreRejected() {
        assertFalse(hasSafeTypedLayout(TypedPage(emptyList(), emptyList())))
        assertFalse(hasSafeTypedLayout(TypedPage(emptyList(), listOf(
            line(0.1f, 0.95f, 0.8f, 1.05f)
        ))))
    }
}
