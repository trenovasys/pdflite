package com.trendoc.pdflite.ui.scan

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

fun defaultScanName(timeMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
    val format = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US)
    format.timeZone = timeZone
    return "Scan_${format.format(Date(timeMillis))}.pdf"
}
