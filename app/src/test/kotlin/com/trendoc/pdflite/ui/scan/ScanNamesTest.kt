package com.trendoc.pdflite.ui.scan

import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class ScanNamesTest {
    @Test
    fun namesScanWithDateAndTime() {
        assertEquals("Scan_1970-01-01_0000.pdf", defaultScanName(0L, TimeZone.getTimeZone("UTC")))
    }

    @Test
    fun usesTheGivenTimeZone() {
        assertEquals("Scan_1970-01-01_0500.pdf", defaultScanName(0L, TimeZone.getTimeZone("GMT+05:00")))
    }
}
