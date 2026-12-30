package com.trendoc.pdflite.export

private const val MIN_HORIZONTAL_OVERLAP = 0.12f
private const val MIN_VERTICAL_OVERLAP = 0.15f
private const val MIN_AREA_OVERLAP = 0.08f
private const val PAGE_TOLERANCE = 0.03f

/**
 * Rejects typed reconstruction when its final text geometry is invalid or colliding.
 * The caller can preserve the original scan instead of exporting a visibly corrupted page.
 */
internal fun hasSafeTypedLayout(page: TypedPage): Boolean {
    if (page.lines.isEmpty()) return false

    val valid = page.lines.all { line ->
        line.left.isFinite() && line.right.isFinite() &&
            line.middle.isFinite() && line.size.isFinite() &&
            line.left >= -PAGE_TOLERANCE &&
            line.right <= 1f + PAGE_TOLERANCE &&
            line.left < line.right &&
            line.middle - line.size / 2f >= -PAGE_TOLERANCE &&
            line.middle + line.size / 2f <= 1f + PAGE_TOLERANCE &&
            line.size > 0f
    }
    if (!valid) return false

    for (firstIndex in page.lines.indices) {
        val first = page.lines[firstIndex]
        val firstTop = first.middle - first.size / 2f
        val firstBottom = first.middle + first.size / 2f
        val firstWidth = first.right - first.left
        for (secondIndex in firstIndex + 1 until page.lines.size) {
            val second = page.lines[secondIndex]
            val horizontal = minOf(first.right, second.right) - maxOf(first.left, second.left)
            if (horizontal <= 0f) continue
            val secondTop = second.middle - second.size / 2f
            val secondBottom = second.middle + second.size / 2f
            val vertical = minOf(firstBottom, secondBottom) - maxOf(firstTop, secondTop)
            if (vertical <= 0f) continue

            val width = minOf(firstWidth, second.right - second.left)
            val height = minOf(first.size, second.size)
            if (horizontal / width >= MIN_HORIZONTAL_OVERLAP &&
                vertical / height >= MIN_VERTICAL_OVERLAP &&
                horizontal * vertical / (width * height) >= MIN_AREA_OVERLAP
            ) return false
        }
    }
    return true
}
