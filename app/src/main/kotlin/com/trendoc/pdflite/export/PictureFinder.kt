package com.trendoc.pdflite.export

import com.trendoc.pdflite.documents.TextBox

private const val CELLS_ACROSS = 100
private const val LEAST_RANGE = 34
private const val TEXT_MARGIN = 0.35f
private const val LEAST_SIDE = 0.07f
private const val LEAST_FILL = 0.4f
private const val MOST_AREA = 0.85f

fun findPictures(image: ColorImage, text: List<TextBox>): List<TextBox> {
    val cell = maxOf(image.width / CELLS_ACROSS, 4)
    val columns = image.width / cell
    val rows = image.height / cell
    if (columns < 3 || rows < 3) return emptyList()
    val busy = BooleanArray(columns * rows) { isBusy(image, it % columns * cell, it / columns * cell, cell) }
    clearText(busy, columns, rows, cell, image, text)
    val solid = opened(busy, columns, rows)
    val least = (columns * LEAST_SIDE).toInt()
    return regions(solid, columns, rows)
        .filter { it.width >= least && it.height >= least }
        .filter { it.cells >= it.width * it.height * LEAST_FILL }
        .filter { it.width * it.height <= columns * rows * MOST_AREA }
        .let(::merged)
        .map {
            TextBox(
                (it.left * cell).toFloat() / image.width,
                (it.top * cell).toFloat() / image.height,
                ((it.right + 1) * cell).toFloat() / image.width,
                ((it.bottom + 1) * cell).toFloat() / image.height
            )
        }
}

fun isInPicture(box: TextBox, pictures: List<TextBox>): Boolean {
    val x = (box.left + box.right) / 2
    val y = (box.top + box.bottom) / 2
    return pictures.any { x in it.left..it.right && y in it.top..it.bottom }
}

private fun isBusy(image: ColorImage, left: Int, top: Int, size: Int): Boolean {
    var darkest = 255
    var lightest = 0
    for (y in top until minOf(top + size, image.height)) {
        for (x in left until minOf(left + size, image.width)) {
            val luma = image.pixels[y * image.width + x].luma
            darkest = minOf(darkest, luma)
            lightest = maxOf(lightest, luma)
        }
    }
    return lightest - darkest >= LEAST_RANGE
}

private fun clearText(busy: BooleanArray, columns: Int, rows: Int, cell: Int, image: ColorImage, text: List<TextBox>) {
    text.forEach { box ->
        val margin = (box.bottom - box.top) * image.height * TEXT_MARGIN
        val left = ((box.left * image.width - margin) / cell).toInt().coerceIn(0, columns - 1)
        val right = ((box.right * image.width + margin) / cell).toInt().coerceIn(0, columns - 1)
        val top = ((box.top * image.height - margin) / cell).toInt().coerceIn(0, rows - 1)
        val bottom = ((box.bottom * image.height + margin) / cell).toInt().coerceIn(0, rows - 1)
        for (row in top..bottom) {
            for (column in left..right) busy[row * columns + column] = false
        }
    }
}

private fun opened(busy: BooleanArray, columns: Int, rows: Int): BooleanArray {
    val result = BooleanArray(busy.size)
    for (row in 0..rows - 3) {
        for (column in 0..columns - 3) {
            val block = (0 until 9).map { (row + it / 3) * columns + column + it % 3 }
            if (block.all { busy[it] }) block.forEach { result[it] = true }
        }
    }
    return result
}

private class Region(val left: Int, val top: Int, val right: Int, val bottom: Int, val cells: Int) {
    val width = right - left + 1
    val height = bottom - top + 1

    fun overlaps(other: Region) =
        left <= other.right && other.left <= right && top <= other.bottom && other.top <= bottom

    fun joined(other: Region) = Region(
        minOf(left, other.left),
        minOf(top, other.top),
        maxOf(right, other.right),
        maxOf(bottom, other.bottom),
        cells + other.cells
    )
}

private fun regions(set: BooleanArray, columns: Int, rows: Int): List<Region> {
    val seen = BooleanArray(set.size)
    val result = mutableListOf<Region>()
    val queue = ArrayDeque<Int>()
    for (start in set.indices) {
        if (!set[start] || seen[start]) continue
        seen[start] = true
        queue.add(start)
        var left = columns
        var right = 0
        var top = rows
        var bottom = 0
        var cells = 0
        while (queue.isNotEmpty()) {
            val at = queue.removeLast()
            val x = at % columns
            val y = at / columns
            cells++
            left = minOf(left, x)
            right = maxOf(right, x)
            top = minOf(top, y)
            bottom = maxOf(bottom, y)
            for (row in maxOf(y - 2, 0)..minOf(y + 2, rows - 1)) {
                for (column in maxOf(x - 2, 0)..minOf(x + 2, columns - 1)) {
                    val next = row * columns + column
                    if (set[next] && !seen[next]) {
                        seen[next] = true
                        queue.add(next)
                    }
                }
            }
        }
        result.add(Region(left, top, right, bottom, cells))
    }
    return result
}

private fun merged(found: List<Region>): List<Region> {
    val result = found.toMutableList()
    var first = 0
    while (first < result.size) {
        val other = (first + 1 until result.size).firstOrNull { result[first].overlaps(result[it]) }
        if (other == null) {
            first++
        } else {
            result[first] = result[first].joined(result.removeAt(other))
            first = 0
        }
    }
    return result
}
