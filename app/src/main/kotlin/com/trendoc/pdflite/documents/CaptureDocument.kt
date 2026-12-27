package com.trendoc.pdflite.documents

import com.trendoc.pdflite.ui.scan.CropPoint
import com.trendoc.pdflite.ui.scan.Enhancement
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class CapturePage(
    val id: String,
    val corners: List<CropPoint>,
    val brightness: Float,
    val enhancement: Enhancement = Enhancement()
)

data class CaptureDocument(
    val id: String,
    val name: String,
    val createdAt: Long,
    val pages: List<CapturePage>
)

val fullFrameCorners = listOf(
    CropPoint(0f, 0f),
    CropPoint(1f, 0f),
    CropPoint(1f, 1f),
    CropPoint(0f, 1f)
)

fun defaultCaptureName(timeMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
    val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    format.timeZone = timeZone
    return "Capture ${format.format(Date(timeMillis))}"
}
