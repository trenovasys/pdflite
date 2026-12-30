package com.trendoc.pdflite.util

import org.junit.Assert.assertEquals
import org.junit.Test

class SharedPdfTest {
    @Test
    fun theRealNameIsKept() {
        assertEquals("Grade 4 Science.pdf", sharedPdfName("Grade 4 Science.pdf"))
    }

    @Test
    fun aNameCannotLeaveTheSharingFolder() {
        assertEquals("_.._notes.pdf", sharedPdfName("../../notes"))
    }

    @Test
    fun aMissingNameGetsAPlainOne() {
        assertEquals("document.pdf", sharedPdfName(null))
    }
}
