package com.trendoc.pdflite.ui.scan

import kotlin.math.abs

private const val SMALLEST_PAGE = 0.25f
private const val SMALLEST_COLOURED = 0.4f
private const val LARGEST_PAGE = 0.97f
private const val LEAST_FILL = 0.88f
private const val MOST_FILL = 1.12f
private val CHROMA_LEVELS = listOf(1f, 0.6f, 0.4f, 0.25f)

private class Candidate(val corners: List<CropPoint>, val area: Float)

fun findPageCorners(luma: IntArray, width: Int, height: Int, chroma: IntArray? = null): List<CropPoint>? {
    if (width < 16 || height < 16) return null
    val candidates = listOfNotNull(standingOut(luma, width, height, 1f)) +
        CHROMA_LEVELS.mapNotNull { level -> chroma?.let { standingOut(it, width, height, level) } }
            .filter { it.area >= SMALLEST_COLOURED }
    return candidates
        .maxByOrNull { it.area }
        ?.corners
}

private fun standingOut(plane: IntArray, width: Int, height: Int, level: Float): Candidate? {
    val smooth = blurred(plane, width, height)
    val threshold = (otsuThreshold(smooth) * level).toInt()
    val bright = BooleanArray(width * height) { smooth[it] > threshold }
    val page = largestRegion(eroded(bright, width, height), width, height) ?: return null

    val first = IntArray(height) { width }
    val last = IntArray(height) { -1 }
    var topLeft = page[0]
    var topRight = page[0]
    var bottomRight = page[0]
    var bottomLeft = page[0]
    fun sum(i: Int) = i % width + i / width
    fun difference(i: Int) = i % width - i / width
    for (i in page) {
        val x = i % width
        val y = i / width
        first[y] = minOf(first[y], x)
        last[y] = maxOf(last[y], x)
        if (sum(i) < sum(topLeft)) topLeft = i
        if (sum(i) > sum(bottomRight)) bottomRight = i
        if (difference(i) > difference(topRight)) topRight = i
        if (difference(i) < difference(bottomLeft)) bottomLeft = i
    }
    val corners = listOf(topLeft, topRight, bottomRight, bottomLeft).map {
        CropPoint((it % width).toFloat() / (width - 1), (it / width).toFloat() / (height - 1))
    }
    if (!isConvexQuad(corners)) return null

    var doubled = 0f
    corners.indices.forEach {
        val a = corners[it]
        val b = corners[(it + 1) % 4]
        doubled += a.x * b.y - b.x * a.y
    }
    val area = abs(doubled) / 2
    if (area < SMALLEST_PAGE || area > LARGEST_PAGE) return null
    val filled = (0 until height).sumOf { if (last[it] < 0) 0 else last[it] - first[it] + 1 }.toFloat() / (width * height)
    return Candidate(corners, area).takeIf { filled / area in LEAST_FILL..MOST_FILL }
}

private fun blurred(luma: IntArray, width: Int, height: Int) = IntArray(width * height) { i ->
    val x = i % width
    val y = i / width
    var total = 0
    for (dy in -1..1) for (dx in -1..1) {
        total += luma[(y + dy).coerceIn(0, height - 1) * width + (x + dx).coerceIn(0, width - 1)]
    }
    total / 9
}

private fun otsuThreshold(values: IntArray): Int {
    val histogram = IntArray(256)
    values.forEach { histogram[it.coerceIn(0, 255)]++ }
    val total = values.size.toDouble()
    val sum = histogram.indices.sumOf { it.toDouble() * histogram[it] }
    var below = 0.0
    var belowSum = 0.0
    var best = 0.0
    var threshold = 255
    for (level in 0..254) {
        below += histogram[level]
        belowSum += level.toDouble() * histogram[level]
        if (below == 0.0 || below == total) continue
        val gap = belowSum / below - (sum - belowSum) / (total - below)
        val spread = below * (total - below) * gap * gap
        if (spread > best) {
            best = spread
            threshold = level
        }
    }
    return threshold
}

private fun eroded(mask: BooleanArray, width: Int, height: Int) = BooleanArray(width * height) { i ->
    val x = i % width
    val y = i / width
    mask[i] &&
        (x == 0 || mask[i - 1]) &&
        (x == width - 1 || mask[i + 1]) &&
        (y == 0 || mask[i - width]) &&
        (y == height - 1 || mask[i + width])
}

private fun largestRegion(mask: BooleanArray, width: Int, height: Int): IntArray? {
    val seen = BooleanArray(mask.size)
    val queue = IntArray(mask.size)
    var best: IntArray? = null
    for (start in mask.indices) {
        if (!mask[start] || seen[start]) continue
        var head = 0
        var tail = 0
        fun visit(i: Int) {
            if (mask[i] && !seen[i]) {
                seen[i] = true
                queue[tail++] = i
            }
        }
        visit(start)
        while (head < tail) {
            val i = queue[head++]
            if (i % width > 0) visit(i - 1)
            if (i % width < width - 1) visit(i + 1)
            if (i >= width) visit(i - width)
            if (i < width * (height - 1)) visit(i + width)
        }
        if (tail > (best?.size ?: 0)) best = queue.copyOf(tail)
    }
    return best
}
