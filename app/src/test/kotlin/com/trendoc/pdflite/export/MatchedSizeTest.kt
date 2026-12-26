package com.trendoc.pdflite.export

import org.junit.Assert.assertEquals
import org.junit.Test

class MatchedSizeTest {
    @Test
    fun shortEntriesJoinTheUsualSize() {
        assertEquals(10f, matchedSize(6f, 10f, "C+"), 0.001f)
    }

    @Test
    fun longerSmallPrintStaysSmall() {
        assertEquals(7.08f, matchedSize(6f, 10f, "Disclaimer text"), 0.001f)
    }

    @Test
    fun headingsStayLarge() {
        assertEquals(17.7f, matchedSize(15f, 10f, "TITLE"), 0.001f)
    }
}
