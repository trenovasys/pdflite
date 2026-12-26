package com.trendoc.pdflite.ocr

private const val PREFERRED_SIDE = 2000f
private const val MAX_SCALE = 3f
private const val MAX_SIDE = 4000f
private const val DETAIL_SIDE = 3200f
private const val WORTH_REPEATING = 1.2f

fun detailScale(longSide: Int): Float? {
    val first = ocrScales(longSide).firstOrNull() ?: return null
    val detail = (DETAIL_SIDE / longSide).coerceAtMost(MAX_SCALE)
    return detail.takeIf { it >= first * WORTH_REPEATING }
}

fun ocrScales(longSide: Int): List<Float> {
    if (longSide <= 0) return emptyList()
    val first = (PREFERRED_SIDE / longSide).coerceIn(1f, MAX_SCALE)
    val retry = minOf(first * 1.5f, MAX_SCALE, maxOf(1f, MAX_SIDE / longSide))
    return if (retry > first) listOf(first, retry) else listOf(first)
}
