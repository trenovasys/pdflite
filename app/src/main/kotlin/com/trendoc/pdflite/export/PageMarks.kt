package com.trendoc.pdflite.export

import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import com.trendoc.pdflite.documents.TextWord
import kotlin.math.abs

class GrayImage(val pixels: IntArray, val width: Int, val height: Int) {
    val darkLevel: Int by lazy {
        val step = maxOf(pixels.size / 4000, 1)
        val sample = (pixels.indices step step).map { pixels[it] }.sorted()
        val paper = if (sample.isEmpty()) 255 else sample[sample.size / 2]
        minOf(DARK_PAGE, paper * 55 / 100)
    }
}

data class Rule(val startX: Float, val startY: Float, val endX: Float, val endY: Float)

data class Bullet(val x: Float, val y: Float, val radius: Float)

private const val CONTRAST = 18
private const val FAINT_CONTRAST = 10
private const val NEARLY_FLAT = 3f
private const val WINDOW = 15
private const val COLUMN_GAP = 1.5f
private const val ALIGNED = 0.015f

private class Mask(val width: Int, val height: Int) {
    val set = BooleanArray(width * height)
    operator fun get(x: Int, y: Int) = x in 0 until width && y in 0 until height && set[y * width + x]
}

private class Blob(val left: Int, val top: Int, val right: Int, val bottom: Int, val points: List<Int>) {
    val width = right - left + 1
    val height = bottom - top + 1
}

private fun ink(image: GrayImage, contrast: Int = CONTRAST): Mask {
    val width = image.width
    val height = image.height
    val sums = LongArray((width + 1) * (height + 1))
    for (y in 0 until height) {
        var row = 0L
        for (x in 0 until width) {
            row += image.pixels[y * width + x]
            sums[(y + 1) * (width + 1) + x + 1] = sums[y * (width + 1) + x + 1] + row
        }
    }
    val mask = Mask(width, height)
    for (y in 0 until height) {
        val top = maxOf(y - WINDOW, 0)
        val bottom = minOf(y + WINDOW + 1, height)
        for (x in 0 until width) {
            val left = maxOf(x - WINDOW, 0)
            val right = minOf(x + WINDOW + 1, width)
            val sum = sums[bottom * (width + 1) + right] - sums[top * (width + 1) + right] -
                sums[bottom * (width + 1) + left] + sums[top * (width + 1) + left]
            val mean = sum / ((bottom - top) * (right - left))
            mask.set[y * width + x] = image.pixels[y * width + x] < mean - contrast
        }
    }
    return mask
}

private fun blobs(mask: Mask): List<Blob> {
    val seen = BooleanArray(mask.set.size)
    val result = mutableListOf<Blob>()
    val queue = ArrayDeque<Int>()
    for (start in mask.set.indices) {
        if (!mask.set[start] || seen[start]) continue
        seen[start] = true
        queue.add(start)
        val points = mutableListOf<Int>()
        var left = mask.width
        var right = 0
        var top = mask.height
        var bottom = 0
        while (queue.isNotEmpty()) {
            val point = queue.removeLast()
            val x = point % mask.width
            val y = point / mask.width
            points.add(point)
            left = minOf(left, x)
            right = maxOf(right, x)
            top = minOf(top, y)
            bottom = maxOf(bottom, y)
            for (dy in -1..1) {
                for (dx in -1..1) {
                    if (mask[x + dx, y + dy] && !seen[(y + dy) * mask.width + x + dx]) {
                        seen[(y + dy) * mask.width + x + dx] = true
                        queue.add((y + dy) * mask.width + x + dx)
                    }
                }
            }
        }
        result.add(Blob(left, top, right, bottom, points))
    }
    return result
}

private fun horizontalRuns(source: Mask, minimum: Int): Mask {
    val runs = Mask(source.width, source.height)
    for (y in 0 until source.height) {
        var start = 0
        for (x in 0..source.width) {
            val dark = x < source.width && (source[x, y - 1] || source[x, y] || source[x, y + 1])
            if (!dark) {
                if (x - start >= minimum) {
                    for (i in start until x) runs.set[y * source.width + i] = true
                }
                start = x + 1
            }
        }
    }
    return runs
}

private fun straightLines(mask: Mask, minimum: Int): List<Rule> =
    blobs(horizontalRuns(mask, minimum))
        .filter { it.width >= minimum * 2 && it.height <= maxOf(8, it.width / 6) }
        .map { blob ->
            fun middle(from: Int, to: Int) =
                blob.points.filter { it % mask.width in from..to }.map { it / mask.width }.average().toFloat()
            val end = minOf(blob.width / 10, 20)
            val startY = middle(blob.left, blob.left + end)
            val endY = middle(blob.right - end, blob.right)
            val level = (startY + endY) / 2
            if (abs(endY - startY) <= NEARLY_FLAT) {
                Rule(blob.left.toFloat(), level, blob.right.toFloat(), level)
            } else {
                Rule(blob.left.toFloat(), startY, blob.right.toFloat(), endY)
            }
        }

private fun Rule.flipped() = Rule(startY, startX, endY, endX)

private fun crosses(across: Rule, down: Rule, slack: Float): Boolean {
    val x = (down.startX + down.endX) / 2
    val y = (across.startY + across.endY) / 2
    return x >= across.startX - slack && x <= across.endX + slack &&
        y >= down.startY - slack && y <= down.endY + slack
}

private val Rule.length get() = abs(endX - startX) + abs(endY - startY)

fun findTableRules(image: GrayImage): List<Rule> =
    listOf(CONTRAST to 2, CONTRAST to 3, FAINT_CONTRAST to 3)
        .map { (contrast, shortest) -> rulesIn(image, ink(image, contrast), shortest) }
        .maxBy { rules -> rules.sumOf { it.length.toDouble() } }

private fun rulesIn(image: GrayImage, dark: Mask, shortest: Int): List<Rule> {
    val turned = Mask(image.height, image.width)
    for (y in 0 until image.height) {
        for (x in 0 until image.width) turned.set[x * image.height + y] = dark[x, y]
    }
    val minimum = maxOf(image.width / 30, 12)
    val slack = image.width / 80f
    var across = straightLines(dark, minimum)
    var down = straightLines(turned, minimum / shortest).map { it.flipped() }
    while (true) {
        val keptAcross = across.filter { line -> down.count { crosses(line, it, slack) } >= 2 }
        val keptDown = down.filter { line -> keptAcross.count { crosses(it, line, slack) } >= 2 }
        if (keptAcross.size == across.size && keptDown.size == down.size) return across + down
        across = keptAcross
        down = keptDown
    }
}

fun findBullets(image: GrayImage, lines: List<TextLine>): Map<TextLine, Bullet> {
    val dark = ink(image)
    val found = mutableMapOf<TextLine, Bullet>()
    lines.forEach { line ->
        val box = line.box
        val width = (box.right - box.left) * image.width
        val height = ((box.bottom - box.top) - abs(line.slope) * (box.right - box.left)) * image.height
        if (height < 6f) return@forEach
        val start = box.left * image.width
        val middle = (box.top + box.bottom) / 2 * image.height - line.slope * width / 2 * image.height / image.width
        val left = maxOf((start - height * 2.2f).toInt(), 0)
        val right = minOf((start - height * 0.1f).toInt(), image.width - 1)
        val top = maxOf((middle - height * 0.8f).toInt(), 0)
        val bottom = minOf((middle + height * 0.8f).toInt(), image.height - 1)
        if (right <= left || bottom <= top) return@forEach
        val region = Mask(right - left + 1, bottom - top + 1)
        for (y in top..bottom) {
            for (x in left..right) region.set[(y - top) * region.width + x - left] = dark[x, y]
        }
        val dot = blobs(region).lastOrNull { blob ->
            val shape = blob.width.toFloat() / blob.height
            blob.width >= height * 0.12f && blob.width <= height * 0.6f &&
                blob.height >= height * 0.12f && blob.height <= height * 0.6f &&
                shape in 0.5f..2f &&
                blob.points.size >= blob.width * blob.height * 0.5f &&
                abs(top + (blob.top + blob.bottom) / 2f - middle) <= height * 0.35f
        } ?: return@forEach
        val dotX = (left + (dot.left + dot.right) / 2f) / image.width
        val dotY = (top + (dot.top + dot.bottom) / 2f) / image.height
        val partOfText = lines.any { other ->
            other !== line && dotX > other.box.left && dotX < other.box.right &&
                dotY > other.box.top && dotY < other.box.bottom
        }
        if (partOfText) return@forEach
        found[line] = Bullet(
            (left + (dot.left + dot.right) / 2f) / image.width,
            (top + (dot.top + dot.bottom) / 2f) / image.height,
            (dot.width + dot.height) / 4f / image.width
        )
    }
    return found
}

private const val DARK_PAGE = 110
private const val EDGE_DISTANCE = 6
private const val SMALLEST_WEIGHED = 10f
private const val SMALL_PRINT = 12f
private const val BOLD_WEIGHT = 1.3f
private const val SMALL_BOLD_WEIGHT = 1.7f
private const val CRISP_INK = 60

private fun GrayImage.at(x: Int, y: Int) = pixels[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)]

private fun median(values: List<Int>) = values.sorted()[(values.size - 1) / 2]

private fun samples(image: GrayImage, box: TextBox): List<Int> {
    val left = (box.left * image.width).toInt()
    val right = (box.right * image.width).toInt()
    val top = (box.top * image.height).toInt()
    val bottom = (box.bottom * image.height).toInt()
    return (top..bottom).flatMap { y -> (left..right).map { x -> image.at(x, y) } }
}

fun isOnDarkBackground(image: GrayImage, box: TextBox) = median(samples(image, box)) < image.darkLevel

fun darkArea(image: GrayImage, box: TextBox): TextBox {
    var left = (box.left * image.width).toInt()
    var right = (box.right * image.width).toInt()
    var top = (box.top * image.height).toInt()
    var bottom = (box.bottom * image.height).toInt()
    fun columnDark(x: Int) = (top..bottom).count { image.at(x, it) < image.darkLevel } * 2 > bottom - top + 1
    fun rowDark(y: Int) = (left..right).count { image.at(it, y) < image.darkLevel } * 2 > right - left + 1
    while (left > 0 && columnDark(left - 1)) left--
    while (right < image.width - 1 && columnDark(right + 1)) right++
    while (top > 0 && rowDark(top - 1)) top--
    while (bottom < image.height - 1 && rowDark(bottom + 1)) bottom++
    return TextBox(
        left.toFloat() / image.width,
        top.toFloat() / image.height,
        (right + 1f) / image.width,
        (bottom + 1f) / image.height
    )
}

fun isInside(image: GrayImage, rule: Rule, area: TextBox): Boolean {
    val x = (rule.startX + rule.endX) / 2 / image.width
    val y = (rule.startY + rule.endY) / 2 / image.height
    return x in area.left..area.right && y in area.top..area.bottom
}

fun isEdgeOfDarkArea(image: GrayImage, rule: Rule): Boolean {
    val flat = abs(rule.endX - rule.startX) >= abs(rule.endY - rule.startY)
    fun darkAt(offset: Int): Boolean {
        val dark = (0..20).count { step ->
            val x = rule.startX + (rule.endX - rule.startX) * step / 20
            val y = rule.startY + (rule.endY - rule.startY) * step / 20
            image.at((if (flat) x else x + offset).toInt(), (if (flat) y + offset else y).toInt()) < image.darkLevel
        }
        return dark > 12
    }
    return darkAt(EDGE_DISTANCE) || darkAt(-EDGE_DISTANCE)
}

private fun textHeight(image: GrayImage, line: TextLine) =
    ((line.box.bottom - line.box.top) - abs(line.slope) * (line.box.right - line.box.left)) * image.height

fun isHeavy(image: GrayImage, line: TextLine, weight: Float, usual: Float): Boolean {
    val needed = if (textHeight(image, line) < SMALL_PRINT) SMALL_BOLD_WEIGHT else BOLD_WEIGHT
    return usual > 0f && weight > usual * needed
}

fun strokeWeight(image: GrayImage, line: TextLine): Float {
    val box = line.box
    val values = samples(image, box)
    val height = textHeight(image, line)
    if (values.isEmpty() || height < SMALLEST_WEIGHED) return 0f
    if (values.sorted()[values.size / 50] > CRISP_INK) return 0f
    val threshold = (values.min() + median(values)) / 2
    val width = (box.right * image.width).toInt() - (box.left * image.width).toInt() + 1
    var runs = 0
    var dark = 0
    values.forEachIndexed { index, value ->
        if (value < threshold) {
            dark++
            if (index % width == 0 || values[index - 1] >= threshold) runs++
        }
    }
    return if (runs == 0) 0f else dark.toFloat() / runs / height
}

fun alignedBullets(found: Map<TextLine, Bullet>): Map<TextLine, Bullet> =
    found.filter { (line, bullet) ->
        found.any { (other, another) -> other !== line && abs(another.x - bullet.x) < ALIGNED }
    }

fun wordLines(line: TextLine, columnEdges: List<Float> = emptyList()): List<TextLine> {
    if (line.words.isEmpty() || line.words.any { it.box == null }) return listOf(line)
    fun centre(word: TextWord) = (word.box!!.left + word.box.right) / 2
    val box = line.box
    val height = maxOf((box.bottom - box.top) - abs(line.slope) * (box.right - box.left), (box.bottom - box.top) * 0.4f)
    val segments = mutableListOf<MutableList<TextWord>>()
    line.words.forEach { word ->
        val previous = segments.lastOrNull()?.last()
        val sameColumn = previous != null && columnEdges.none { it > centre(previous) && it < centre(word) }
        if (previous != null && sameColumn && word.box!!.left - previous.box!!.right < height * COLUMN_GAP) {
            segments.last().add(word)
        } else {
            segments.add(mutableListOf(word))
        }
    }
    return segments.map { words ->
        val left = words.first().box!!.left
        val right = words.last().box!!.right
        val middle = (box.top + box.bottom) / 2 + line.slope * ((left + right) / 2 - (box.left + box.right) / 2)
        val tall = height + abs(line.slope) * (right - left)
        line.copy(text = words.joinToString(" ") { it.text }, box = TextBox(left, middle - tall / 2, right, middle + tall / 2))
    }
}
