package com.trendoc.pdflite.export

import com.trendoc.pdflite.documents.TextBox
import kotlin.math.abs

private const val CELLS_ACROSS = 200
private const val SMALLEST_CELL = 4
private const val COLOURED = 40
private const val DARKER_THAN_PAPER = 90
private const val SAME_BAND = 60
private const val LEAST_FILLED = 0.85f
private const val NARROWEST = 0.04f
private const val SHORTEST = 3

fun findBands(colors: ColorImage, pictures: List<TextBox>): List<Panel> {
    val cell = maxOf(SMALLEST_CELL, colors.width / CELLS_ACROSS)
    val columns = colors.width / cell
    val rows = colors.height / cell
    if (columns == 0 || rows == 0) return emptyList()
    val cells = IntArray(columns * rows) { index ->
        val left = index % columns * cell
        val top = index / columns * cell
        val found = IntArray(cell * cell) { colors.pixels[(top + it / cell) * colors.width + left + it % cell] }
        found.sortedBy { it.luma }[found.size / 2] and WHITE
    }
    val paper = paperLuma(colors)
    fun coloured(color: Int) =
        maxOf(color.red, color.green, color.blue) - minOf(color.red, color.green, color.blue) >= COLOURED ||
            color.luma < paper - DARKER_THAN_PAPER
    fun near(first: Int, second: Int) =
        abs(first.red - second.red) + abs(first.green - second.green) + abs(first.blue - second.blue) <= SAME_BAND

    val seen = BooleanArray(cells.size)
    val bands = mutableListOf<Panel>()
    val queue = IntArray(cells.size)
    for (start in cells.indices) {
        if (seen[start] || !coloured(cells[start])) continue
        val seed = cells[start]
        var head = 0
        var tail = 0
        queue[tail++] = start
        seen[start] = true
        var left = columns
        var right = 0
        var top = rows
        var bottom = 0
        while (head < tail) {
            val index = queue[head++]
            val x = index % columns
            val y = index / columns
            left = minOf(left, x)
            right = maxOf(right, x + 1)
            top = minOf(top, y)
            bottom = maxOf(bottom, y + 1)
            fun visit(next: Int) {
                if (!seen[next] && near(cells[next], seed)) {
                    seen[next] = true
                    queue[tail++] = next
                }
            }
            if (x > 0) visit(index - 1)
            if (x < columns - 1) visit(index + 1)
            if (y > 0) visit(index - columns)
            if (y < rows - 1) visit(index + columns)
        }
        val wide = right - left
        val tall = bottom - top
        if (wide < columns * NARROWEST || tall < SHORTEST || tail < wide * tall * LEAST_FILLED) continue
        val box = TextBox(
            left * cell / colors.width.toFloat(),
            top * cell / colors.height.toFloat(),
            right * cell / colors.width.toFloat(),
            bottom * cell / colors.height.toFloat()
        )
        if (!isInPicture(box, pictures)) bands.add(Panel(box, seed))
    }
    return bands
}
