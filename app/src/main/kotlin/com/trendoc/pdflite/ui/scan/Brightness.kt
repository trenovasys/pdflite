package com.trendoc.pdflite.ui.scan

import kotlin.math.pow
import kotlin.math.roundToInt

private const val TARGET_LUMA = 130f
private const val MAX_SUGGESTED = 0.35f
private const val STRENGTH = 0.55f

fun brightnessTable(level: Float): IntArray {
    val gamma = 1f - STRENGTH * level.coerceIn(0f, 1f)
    return IntArray(256) { (255f * (it / 255f).pow(gamma)).roundToInt() }
}

fun applyBrightness(pixels: IntArray, table: IntArray) {
    for (i in pixels.indices) {
        val color = pixels[i]
        pixels[i] = (color and 0xFF000000.toInt()) or
            (table[color shr 16 and 0xFF] shl 16) or
            (table[color shr 8 and 0xFF] shl 8) or
            table[color and 0xFF]
    }
}

fun suggestedBrightness(pixels: IntArray): Float {
    if (pixels.isEmpty()) return 0f
    var total = 0L
    for (color in pixels) {
        total += ((color shr 16 and 0xFF) * 299 + (color shr 8 and 0xFF) * 587 + (color and 0xFF) * 114) / 1000
    }
    val mean = total.toFloat() / pixels.size
    return ((TARGET_LUMA - mean) / 100f).coerceIn(0f, MAX_SUGGESTED)
}
