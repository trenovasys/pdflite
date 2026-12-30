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


private const val ENHANCED_RETRY_MIN_CHARACTERS = 30
private const val ENHANCED_RETRY_CONFIDENCE = 0.78f
private const val ENHANCED_RETRY_SINGLE_LETTER_RATIO = 0.18f

/**
 * Retry low-quality OCR with a local contrast-normalized grayscale image.
 * This is deliberately a retry heuristic, not a claim that enhancement can
 * repair text that is blurred, occluded, handwritten or outside ML Kit's
 * supported scripts.
 */
internal fun needsEnhancedRetry(text: com.trendoc.pdflite.documents.PageText): Boolean {
    val lines = text.blocks.flatMap { it.lines }.filter { it.text.isNotBlank() }
    if (lines.isEmpty()) return true
    val characters = lines.sumOf { line -> line.text.count(Char::isLetterOrDigit) }
    if (characters < ENHANCED_RETRY_MIN_CHARACTERS) return true
    val confidence = lines.sumOf { (it.confidence * it.text.length).toDouble() } /
        lines.sumOf { it.text.length }.coerceAtLeast(1)
    if (confidence < ENHANCED_RETRY_CONFIDENCE) return true
    val words = lines.flatMap { it.text.trim().split(Regex("\\s+")).filter(String::isNotBlank) }
    val fragments = words.count { it.length == 1 && it[0].isLetter() && it !in setOf("a", "A", "I") }
    return words.isNotEmpty() && fragments.toFloat() / words.size > ENHANCED_RETRY_SINGLE_LETTER_RATIO
}
