package com.trendoc.pdflite.ui.scan

import kotlin.math.roundToInt

data class Enhancement(
    val grayscale: Boolean = false,
    val contrast: Boolean = false,
    val sharpen: Boolean = false
) {
    val isNone get() = !grayscale && !contrast && !sharpen
}

private const val CLIPPED_SHARE = 0.01f
private const val SMALLEST_RANGE = 40
private const val SHARPEN_AMOUNT = 0.5f

private fun lumaOf(color: Int) =
    ((color shr 16 and 0xFF) * 299 + (color shr 8 and 0xFF) * 587 + (color and 0xFF) * 114) / 1000

fun contrastTable(histogram: IntArray): IntArray {
    val clipped = (histogram.sum() * CLIPPED_SHARE).toInt()
    fun edge(levels: IntProgression): Int {
        var seen = 0
        for (level in levels) {
            seen += histogram[level]
            if (seen > clipped) return level
        }
        return levels.last
    }
    val low = edge(0..255)
    val high = edge(255 downTo 0)
    if (high - low < SMALLEST_RANGE) return IntArray(256) { it }
    return IntArray(256) { ((it - low) * 255f / (high - low)).roundToInt().coerceIn(0, 255) }
}

fun enhanceRows(
    width: Int,
    height: Int,
    enhancement: Enhancement,
    read: (Int, IntArray) -> Unit,
    write: (Int, IntArray) -> Unit
) {
    if (enhancement.isNone || width <= 0 || height <= 0) return
    var previous = IntArray(width)
    var current = IntArray(width)
    var next = IntArray(width)
    val table = if (enhancement.contrast) {
        val histogram = IntArray(256)
        for (y in 0 until height) {
            read(y, current)
            current.forEach { histogram[lumaOf(it)]++ }
        }
        contrastTable(histogram)
    } else {
        null
    }

    fun prepare(y: Int, into: IntArray) {
        read(y, into)
        for (x in into.indices) {
            val color = into[x]
            var red = color shr 16 and 0xFF
            var green = color shr 8 and 0xFF
            var blue = color and 0xFF
            if (enhancement.grayscale) {
                red = lumaOf(color)
                green = red
                blue = red
            }
            if (table != null) {
                red = table[red]
                green = table[green]
                blue = table[blue]
            }
            into[x] = (color and 0xFF000000.toInt()) or (red shl 16) or (green shl 8) or blue
        }
    }

    val output = IntArray(width)
    prepare(0, current)
    current.copyInto(previous)
    for (y in 0 until height) {
        if (y + 1 < height) prepare(y + 1, next) else current.copyInto(next)
        if (enhancement.sharpen) {
            for (x in 0 until width) {
                val centre = current[x]
                val left = current[maxOf(x - 1, 0)]
                val right = current[minOf(x + 1, width - 1)]
                var result = centre and 0xFF000000.toInt()
                for (shift in 16 downTo 0 step 8) {
                    val value = centre shr shift and 0xFF
                    val around = (previous[x] shr shift and 0xFF) + (next[x] shr shift and 0xFF) +
                        (left shr shift and 0xFF) + (right shr shift and 0xFF)
                    val sharpened = (value + (value * 4 - around) * SHARPEN_AMOUNT).roundToInt().coerceIn(0, 255)
                    result = result or (sharpened shl shift)
                }
                output[x] = result
            }
            write(y, output)
        } else {
            write(y, current)
        }
        val spare = previous
        previous = current
        current = next
        next = spare
    }
}

fun enhancePixels(pixels: IntArray, width: Int, height: Int, enhancement: Enhancement) {
    enhanceRows(
        width,
        height,
        enhancement,
        { y, row -> pixels.copyInto(row, 0, y * width, (y + 1) * width) },
        { y, row -> row.copyInto(pixels, y * width) }
    )
}
