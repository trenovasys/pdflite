package com.trendoc.pdflite.export

import com.trendoc.pdflite.documents.TextLine
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin

data class LinePlacement(val x: Float, val y: Float, val length: Float, val size: Float, val cos: Float, val sin: Float)

private const val BASELINE_DROP = 0.3f
private const val NO_TAIL_GAIN = 1.18f
private const val TAILS = "gjpqyQ()[]{},;|/_@$"

fun tailCorrection(text: String): Float = if (text.none { it in TAILS }) NO_TAIL_GAIN else 1f

private const val SHORT_TEXT = 6
private const val SMALLEST_SHORT = 0.65f
private const val SMALLEST_SAME = 0.8f
private const val LARGEST_SAME = 1.18f

private const val SHORT_OVERHANG = 1.25f

private fun isShort(text: String) = text.trim().length <= SHORT_TEXT

fun widestSize(natural: Float, length: Float, text: String): Float =
    length / natural * if (isShort(text)) SHORT_OVERHANG else 1f

fun matchedSize(height: Float, usual: Float, text: String): Float {
    val captured = height * tailCorrection(text)
    val smallest = if (isShort(text)) SMALLEST_SHORT else SMALLEST_SAME
    return if (captured in usual * smallest..usual * LARGEST_SAME) usual else captured
}

fun placeLine(line: TextLine, pageWidth: Float, pageHeight: Float): LinePlacement {
    val tangent = line.slope * pageHeight / pageWidth
    val boxWidth = (line.box.right - line.box.left) * pageWidth
    val boxHeight = (line.box.bottom - line.box.top) * pageHeight
    val height = maxOf(boxHeight - abs(tangent) * boxWidth, boxHeight * 0.4f)
    val angle = atan(tangent)
    val cos = cos(angle)
    val sin = sin(angle)
    val length = boxWidth / cos
    val centreX = (line.box.left + line.box.right) / 2 * pageWidth
    val centreY = pageHeight - (line.box.top + line.box.bottom) / 2 * pageHeight
    val x = centreX - cos * length / 2 - sin * height * BASELINE_DROP
    val y = centreY + sin * length / 2 - cos * height * BASELINE_DROP
    return LinePlacement(x, y, length, height, cos, sin)
}
