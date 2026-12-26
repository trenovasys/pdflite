package com.trendoc.pdflite.export

import com.trendoc.pdflite.documents.TextBox
import kotlin.math.abs

const val WHITE = 0xFFFFFF
const val BLACK = 0x000000

private const val TILE = 8
private const val REACH = 16
private const val PAPER_SHARE = 82
private const val GREY_SPREAD = 36
private const val DARKEST = 60
private const val INK_LUMA = 120
private const val LEAST_CONTRAST = 60
private const val SURROUND = 4

class ColorImage(val pixels: IntArray, val width: Int, val height: Int)

class Tile(val left: Int, val top: Int, val width: Int, val height: Int, val color: Int)

val Int.red get() = this shr 16 and 0xFF
val Int.green get() = this shr 8 and 0xFF
val Int.blue get() = this and 0xFF
val Int.luma get() = (red * 3 + green * 6 + blue) / 10
private val Int.spread get() = maxOf(red, green, blue) - minOf(red, green, blue)

private fun medianColor(colors: List<Int>): Int = colors.sortedBy { it.luma }[(colors.size - 1) / 2] and WHITE

fun paperLuma(image: ColorImage): Int {
    val step = maxOf(image.pixels.size / 4000, 1)
    val sample = (image.pixels.indices step step).map { image.pixels[it].luma }.sorted()
    return if (sample.isEmpty()) 255 else sample[sample.size / 2]
}

private fun clean(color: Int, paper: Int): Int = when {
    color.spread >= GREY_SPREAD -> color
    color.luma * 100 >= paper * PAPER_SHARE && paper > INK_LUMA -> WHITE
    color.luma < DARKEST && paper > INK_LUMA -> BLACK
    else -> color
}

fun colorAt(image: ColorImage, x: Int, y: Int, paper: Int): Int {
    val sample = mutableListOf<Int>()
    for (row in maxOf(y - REACH, 0)..minOf(y + REACH, image.height - 1) step 3) {
        for (column in maxOf(x - REACH, 0)..minOf(x + REACH, image.width - 1) step 3) {
            sample.add(image.pixels[row * image.width + column])
        }
    }
    return background(sample, paper)
}

private fun background(sample: List<Int>, paper: Int): Int {
    val sorted = sample.sortedBy { it.luma }
    val light = sorted[(sorted.size - 1) * 3 / 4] and WHITE
    return if (clean(light, paper) == WHITE) WHITE else clean(sorted[(sorted.size - 1) / 2] and WHITE, paper)
}

private fun close(first: Int, second: Int) =
    abs(first.red - second.red) + abs(first.green - second.green) + abs(first.blue - second.blue) <= 18

fun backgroundTiles(image: ColorImage): List<Tile> {
    val paper = paperLuma(image)
    val tiles = mutableListOf<Tile>()
    for (top in 0 until image.height step TILE) {
        val height = minOf(TILE, image.height - top)
        var start = 0
        var color = WHITE
        for (left in 0 until image.width step TILE) {
            val next = colorAt(image, left + TILE / 2, top + height / 2, paper)
            val same = if (color == WHITE) next == WHITE else next != WHITE && close(color, next)
            if (!same) {
                if (color != WHITE) tiles.add(Tile(start, top, left - start, height, color))
                start = left
                color = next
            }
        }
        if (color != WHITE) tiles.add(Tile(start, top, image.width - start, height, color))
    }
    return tiles
}

private fun pixelsIn(image: ColorImage, box: TextBox): List<Int> {
    val left = (box.left * image.width).toInt().coerceIn(0, image.width - 1)
    val right = (box.right * image.width).toInt().coerceIn(left, image.width - 1)
    val top = (box.top * image.height).toInt().coerceIn(0, image.height - 1)
    val bottom = (box.bottom * image.height).toInt().coerceIn(top, image.height - 1)
    return (top..bottom).flatMap { y -> (left..right).map { x -> image.pixels[y * image.width + x] } }
}

fun boxColor(image: ColorImage, box: TextBox, paper: Int): Int = clean(medianColor(pixelsIn(image, box)), paper)

fun surroundColor(image: ColorImage, box: TextBox, paper: Int): Int {
    val above = TextBox(box.left, box.top - SURROUND.toFloat() / image.height, box.right, box.top)
    val below = TextBox(box.left, box.bottom, box.right, box.bottom + SURROUND.toFloat() / image.height)
    return background(pixelsIn(image, above) + pixelsIn(image, below), paper)
}

fun inkColor(image: ColorImage, box: TextBox, behind: Int): Int {
    val sample = pixelsIn(image, box)
    val background = medianColor(sample).luma
    val farthest = sample.maxOf { abs(it.luma - background) }
    val strokes = sample.filter { abs(it.luma - background) * 10 >= farthest * 7 }
    val ink = medianColor(strokes)
    return readable(ink, behind)
}

fun readable(ink: Int, behind: Int): Int {
    val dark = behind.luma < INK_LUMA
    val grey = ink.spread < GREY_SPREAD
    return when {
        abs(ink.luma - behind.luma) < LEAST_CONTRAST -> if (dark) WHITE else BLACK
        grey && !dark && ink.luma < INK_LUMA -> BLACK
        grey && dark && ink.luma > INK_LUMA -> WHITE
        else -> ink
    }
}
