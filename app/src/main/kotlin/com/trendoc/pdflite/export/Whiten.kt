package com.trendoc.pdflite.export

import kotlin.math.exp

private const val CELLS_ACROSS = 32
private const val PAPER_PERCENTILE = 0.9f
private const val MAX_PAPER_COLOUR = 60
private const val LEAST_PAPER = 0.15f
private const val DARKEST_PAPER = 70
private const val PAPER_WHITE = 240f
private const val MOST_GAIN = 2f
private const val BLACK_POINT = 10
private const val SHOULDER = 215f

fun whiten(image: ColourImage) {
    val cell = maxOf(8, maxOf(image.width, image.height) / CELLS_ACROSS)
    val columns = (image.width + cell - 1) / cell
    val rows = (image.height + cell - 1) / cell
    var paper = FloatArray(columns * rows) { index ->
        paperLevel(image, index % columns * cell, index / columns * cell, cell)
    }
    if (paper.all { it < 0f }) return
    while (paper.any { it < 0f }) paper = averaged(paper, columns, rows, true)
    repeat(2) { paper = averaged(paper, columns, rows, false) }

    for (y in 0 until image.height) {
        val gridY = ((y + 0.5f) / cell - 0.5f).coerceIn(0f, rows - 1f)
        val top = gridY.toInt()
        val below = minOf(top + 1, rows - 1)
        for (x in 0 until image.width) {
            val gridX = ((x + 0.5f) / cell - 0.5f).coerceIn(0f, columns - 1f)
            val start = gridX.toInt()
            val next = minOf(start + 1, columns - 1)
            val across = gridX - start
            val upper = paper[top * columns + start] * (1 - across) + paper[top * columns + next] * across
            val lower = paper[below * columns + start] * (1 - across) + paper[below * columns + next] * across
            val level = upper + (lower - upper) * (gridY - top)
            val gain = (PAPER_WHITE / level).coerceIn(1f, MOST_GAIN)
            val i = y * image.width + x
            val colour = image.pixels[i]
            fun lift(value: Int) = rolledOff((value * gain - BLACK_POINT) * 255f / (255 - BLACK_POINT))
            image.pixels[i] = (colour and 0xFF000000.toInt()) or
                (lift(colour shr 16 and 0xFF) shl 16) or
                (lift(colour shr 8 and 0xFF) shl 8) or
                lift(colour and 0xFF)
        }
    }
}

private fun rolledOff(value: Float): Int {
    val room = 255f - SHOULDER
    val soft = if (value <= SHOULDER) value else SHOULDER + room * (1f - exp(-(value - SHOULDER) / room))
    return soft.toInt().coerceIn(0, 255)
}

private fun paperLevel(image: ColourImage, left: Int, top: Int, size: Int): Float {
    val histogram = IntArray(256)
    var counted = 0
    var seen = 0
    for (y in top until minOf(top + size, image.height)) {
        for (x in left until minOf(left + size, image.width)) {
            val colour = image.pixels[y * image.width + x]
            val red = colour shr 16 and 0xFF
            val green = colour shr 8 and 0xFF
            val blue = colour and 0xFF
            seen++
            if (maxOf(red, green, blue) - minOf(red, green, blue) > MAX_PAPER_COLOUR) continue
            val light = (red * 3 + green * 6 + blue) / 10
            if (light < DARKEST_PAPER) continue
            histogram[light]++
            counted++
        }
    }
    if (counted < seen * LEAST_PAPER) return -1f
    var remaining = (counted * (1 - PAPER_PERCENTILE)).toInt()
    for (level in 255 downTo 0) {
        remaining -= histogram[level]
        if (remaining < 0) return level.toFloat()
    }
    return -1f
}

private fun averaged(grid: FloatArray, columns: Int, rows: Int, onlyMissing: Boolean) = FloatArray(grid.size) { index ->
    if (onlyMissing && grid[index] >= 0f) return@FloatArray grid[index]
    var total = 0f
    var count = 0
    for (dy in -1..1) {
        for (dx in -1..1) {
            val x = index % columns + dx
            val y = index / columns + dy
            if (x in 0 until columns && y in 0 until rows && grid[y * columns + x] >= 0f) {
                total += grid[y * columns + x]
                count++
            }
        }
    }
    if (count == 0) -1f else total / count
}
