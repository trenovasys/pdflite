package com.trendoc.pdflite.export

import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.ui.scan.CropPoint
import kotlin.math.abs

private const val MAX_PAPER_CHROMA = 70
private const val PAPER_LEVEL = 0.85f
private const val OPENING = 4
private const val BAND = 0.15f
private const val WIDER = 1.1f
private const val SLACK = 0.01f
private const val PIECE = 0.15f
private const val SHARED = 0.8f
private const val FACING = 0.5f
private const val SPINE = 0.05f
private const val MARGIN_ROWS = 0.08f
private const val SPINE_REACH = 30
private const val SIDE_FROM = 60
private const val SIDE_TO = 100
private const val SIDE_STEP = 10
private const val PAPER_BESIDE = 0.6f
private const val SPINE_SHADOW = 0.06f
private const val SMALLEST_BOOK = 0.15f
private const val MARGIN = 0.018f
private const val GUTTER_MARGIN = 0.002f
private const val SPREAD_SHAPE = 1.15f
private const val GUTTER_FROM = 0.32f
private const val GUTTER_TO = 0.62f
private const val CUT_LIMIT = 0.05f
private const val ACROSS = 0.04f
private const val LINES_ACROSS = 3

class ColourImage(val pixels: IntArray, val width: Int, val height: Int)

private fun luma(colour: Int) = ((colour shr 16 and 0xFF) * 3 + (colour shr 8 and 0xFF) * 6 + (colour and 0xFF)) / 10

private fun chroma(colour: Int): Int {
    val red = colour shr 16 and 0xFF
    val green = colour shr 8 and 0xFF
    val blue = colour and 0xFF
    return maxOf(red, green, blue) - minOf(red, green, blue)
}

fun findBookPages(
    image: ColourImage,
    words: List<TextBox> = emptyList(),
    print: List<TextBox> = words,
    lines: List<TextBox> = emptyList()
): List<List<CropPoint>> = keepingWords(splitPages(image, words, lines), print)

private fun keepingWords(pages: List<List<CropPoint>>, print: List<TextBox>) = pages.mapIndexed { index, page ->
    fun over(top: CropPoint, bottom: CropPoint, outward: Float) = print.maxOfOrNull { box ->
        val middle = (box.top + box.bottom) / 2
        if (middle < top.y || middle > bottom.y) return@maxOfOrNull 0f
        val edge = top.x + (bottom.x - top.x) * (middle - top.y) / (bottom.y - top.y)
        val beyond = if (outward < 0) edge - box.left else box.right - edge
        if (box.left < edge && box.right > edge && beyond <= CUT_LIMIT) beyond + MARGIN else 0f
    } ?: 0f
    val left = if (index == 0) over(page[0], page[3], -1f) else 0f
    val right = if (index == pages.lastIndex) over(page[1], page[2], 1f) else 0f
    listOf(
        CropPoint(maxOf(page[0].x - left, 0f), page[0].y),
        CropPoint(minOf(page[1].x + right, 1f), page[1].y),
        CropPoint(minOf(page[2].x + right, 1f), page[2].y),
        CropPoint(maxOf(page[3].x - left, 0f), page[3].y)
    )
}

private fun splitPages(image: ColourImage, words: List<TextBox>, lines: List<TextBox>): List<List<CropPoint>> {
    val width = image.width
    val height = image.height
    val book = bookMask(image, words) ?: return emptyList()
    var left = width
    var right = 0
    var top = height
    var bottom = 0
    for (i in book.indices) {
        if (!book[i]) continue
        left = minOf(left, i % width)
        right = maxOf(right, i % width)
        top = minOf(top, i / width)
        bottom = maxOf(bottom, i / width)
    }
    if (right <= left || bottom <= top) return emptyList()
    val spread = (right - left).toFloat() / (bottom - top) >= SPREAD_SHAPE
    val found = if (spread) gutter(image, book, words, left..right, top..bottom) else null
    val gutter = found?.takeUnless { x ->
        val at = x.toFloat() / width
        lines.count { it.left < at - ACROSS && it.right > at + ACROSS } >= LINES_ACROSS
    }
    if (gutter == null) return listOfNotNull(outline(book, width, height, 0, width))
    val furthest = minOf(width, gutter + ((gutter - left) * WIDER).toInt())
    val first = outline(book, width, height, 0, gutter, rightMargin = GUTTER_MARGIN)
    var second = outline(book, width, height, gutter, furthest, leftMargin = GUTTER_MARGIN)
    if (first != null && second != null) second = mirrored(first, second)
    return listOfNotNull(first, second)
}

private fun mirrored(left: List<CropPoint>, right: List<CropPoint>): List<CropPoint> {
    val slant = maxOf(left[0].x - left[3].x, 0f)
    val widest = right[1].x + slant + SLACK
    val narrowest = minOf(right[0].x + left[1].x - left[0].x - SLACK, 1f)
    return listOf(
        right[0],
        CropPoint(maxOf(right[1].x, narrowest), right[1].y),
        CropPoint(maxOf(minOf(right[2].x, widest), narrowest), right[2].y),
        right[3]
    )
}

private fun bookMask(image: ColourImage, words: List<TextBox>): BooleanArray? {
    val width = image.width
    val height = image.height
    val levels = IntArray(width * height) { luma(image.pixels[it]) }
    val threshold = (otsu(levels) * PAPER_LEVEL).toInt()
    var paper = BooleanArray(width * height) { levels[it] > threshold && chroma(image.pixels[it]) < MAX_PAPER_CHROMA }
    paper = grown(grown(paper, width, height, OPENING, false), width, height, OPENING, true)
    val regions = regions(paper, width, height)
    val main = regions.maxByOrNull { it.size } ?: return null
    if (main.size < width * height * SMALLEST_BOOK) return null
    val columns = main.minOf { it % width }..main.maxOf { it % width }
    val rows = main.minOf { it / width }..main.maxOf { it / width }
    val stacked = regions.filter { region ->
        val from = region.minOf { it % width }
        val to = region.maxOf { it % width }
        val top = region.minOf { it / width }
        val bottom = region.maxOf { it / width }
        val shared = minOf(to, columns.last) - maxOf(from, columns.first)
        val beside = minOf(bottom, rows.last) - maxOf(top, rows.first)
        val gap = maxOf(from - columns.last, columns.first - to)
        val facing = region.size >= main.size * FACING && beside >= (rows.last - rows.first) * SHARED && gap <= width * SPINE
        region.size >= main.size * PIECE && shared >= (to - from) * SHARED || facing
    }
    val points = stacked.flatMap { region -> region.map { it % width to it / width } }.toMutableList()
    words.forEach { box ->
        val x = ((box.left + box.right) / 2 * width).toInt().coerceIn(0, width - 1)
        val y = ((box.top + box.bottom) / 2 * height).toInt().coerceIn(0, height - 1)
        if (x in columns) points.add(x to y)
    }
    return filledHull(points, width, height)
}

private fun grown(mask: BooleanArray, width: Int, height: Int, reach: Int, add: Boolean): BooleanArray {
    val across = BooleanArray(mask.size)
    for (y in 0 until height) {
        for (x in 0 until width) {
            var hit = !add
            for (d in -reach..reach) {
                if (mask[y * width + (x + d).coerceIn(0, width - 1)] == add) {
                    hit = add
                    break
                }
            }
            across[y * width + x] = hit
        }
    }
    val result = BooleanArray(mask.size)
    for (y in 0 until height) {
        for (x in 0 until width) {
            var hit = !add
            for (d in -reach..reach) {
                if (across[(y + d).coerceIn(0, height - 1) * width + x] == add) {
                    hit = add
                    break
                }
            }
            result[y * width + x] = hit
        }
    }
    return result
}

private fun regions(mask: BooleanArray, width: Int, height: Int): List<IntArray> {
    val seen = BooleanArray(mask.size)
    val queue = IntArray(mask.size)
    val found = mutableListOf<IntArray>()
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
        found.add(queue.copyOf(tail))
    }
    return found
}

private fun filledHull(points: List<Pair<Int, Int>>, width: Int, height: Int): BooleanArray {
    val sorted = points.sortedWith(compareBy({ it.first }, { it.second }))
    fun turn(o: Pair<Int, Int>, a: Pair<Int, Int>, b: Pair<Int, Int>) =
        (a.first - o.first).toLong() * (b.second - o.second) - (a.second - o.second).toLong() * (b.first - o.first)
    fun chain(source: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        val out = mutableListOf<Pair<Int, Int>>()
        source.forEach {
            while (out.size >= 2 && turn(out[out.size - 2], out.last(), it) <= 0) out.removeAt(out.lastIndex)
            out.add(it)
        }
        return out.dropLast(1)
    }
    val hull = chain(sorted) + chain(sorted.asReversed())
    val mask = BooleanArray(width * height)
    for (y in 0 until height) {
        var from = Float.MAX_VALUE
        var to = -Float.MAX_VALUE
        hull.indices.forEach {
            val a = hull[it]
            val b = hull[(it + 1) % hull.size]
            if (y >= minOf(a.second, b.second) && y <= maxOf(a.second, b.second)) {
                val x = if (a.second == b.second) {
                    listOf(a.first.toFloat(), b.first.toFloat())
                } else {
                    listOf(a.first + (b.first - a.first) * (y - a.second).toFloat() / (b.second - a.second))
                }
                from = minOf(from, x.min())
                to = maxOf(to, x.max())
            }
        }
        if (from <= to) for (x in from.toInt()..to.toInt()) mask[y * width + x.coerceIn(0, width - 1)] = true
    }
    return mask
}

private fun spineDepth(image: ColourImage, book: BooleanArray, gutter: Int, rows: IntRange, paper: Float): Float? {
    val width = image.width
    fun shade(x: Int): Float? {
        if (x !in 0 until width) return null
        var total = 0
        var count = 0
        for (y in rows) {
            val i = y * width + x
            if (book[i]) {
                total += luma(image.pixels[i])
                count++
            }
        }
        return if (count < rows.count() / 2) null else total.toFloat() / count
    }
    fun side(direction: Int): Float? {
        val found = (SIDE_FROM..SIDE_TO step SIDE_STEP).mapNotNull { shade(gutter + direction * (width * it / 1000)) }
        return if (found.isEmpty()) null else found.average().toFloat()
    }
    val before = side(-1) ?: return null
    val after = side(1) ?: return null
    val sides = minOf(before, after)
    if (sides < paper) return null
    val reach = width * SPINE_REACH / 1000
    val darkest = (gutter - reach..gutter + reach).mapNotNull { shade(it) }.minOrNull() ?: return null
    return 1f - darkest / sides
}

private fun gutter(
    image: ColourImage,
    book: BooleanArray,
    words: List<TextBox>,
    across: IntRange,
    down: IntRange
): Int? {
    val width = image.width
    val span = across.last - across.first
    val from = across.first + (span * GUTTER_FROM).toInt()
    val to = across.first + (span * GUTTER_TO).toInt()
    var bright = 0L
    var inside = 0
    for (i in book.indices) {
        if (book[i]) {
            bright += luma(image.pixels[i])
            inside++
        }
    }
    if (inside == 0) return null
    val paper = bright.toFloat() / inside * PAPER_BESIDE
    val rows = maxOf(1, ((down.last - down.first) * MARGIN_ROWS).toInt())
    val crossing = (from..to).map { x -> words.count { it.left * width < x && it.right * width > x } }
    val allowed = crossing.min() + words.size / 100
    fun spinesAt(vararg starts: Int) = (from..to).filterIndexed { index, x ->
        if (crossing[index] > allowed) return@filterIndexed false
        val above = starts.asList().firstNotNullOfOrNull { spineDepth(image, book, x, it..it + rows, paper) }
            ?: return@filterIndexed false
        val below = spineDepth(image, book, x, down.last - rows..down.last, paper) ?: 0f
        maxOf(above, below) >= SPINE_SHADOW
    }
    val spines = spinesAt(down.first).ifEmpty { spinesAt(down.first, down.first + rows) }
    val middle = (from + to) / 2
    return spines.minByOrNull { x ->
        var total = 0
        var count = 0
        for (y in down) {
            val i = y * width + x
            if (book[i]) {
                total += luma(image.pixels[i])
                count++
            }
        }
        val shade = if (count == 0) 255f else total.toFloat() / count
        shade + abs(x - middle) * 40f / (to - from + 1)
    }
}

private fun outline(
    book: BooleanArray,
    width: Int,
    height: Int,
    from: Int,
    to: Int,
    leftMargin: Float = MARGIN,
    rightMargin: Float = MARGIN
): List<CropPoint>? {
    val first = IntArray(height) { width }
    val last = IntArray(height) { -1 }
    for (y in 0 until height) {
        for (x in from until to) {
            if (!book[y * width + x]) continue
            first[y] = minOf(first[y], x)
            last[y] = x
        }
    }
    val rows = (0 until height).filter { last[it] >= 0 }
    if (rows.size < 2) return null
    val band = maxOf(1, (rows.size * BAND).toInt())
    val upper = rows.take(band)
    val lower = rows.takeLast(band)
    fun across(x: Int, shift: Float) = (x.toFloat() / (width - 1) + shift).coerceIn(0f, 1f)
    fun down(y: Int, shift: Float) = (y.toFloat() / (height - 1) + shift).coerceIn(0f, 1f)
    val top = down(rows.first(), -MARGIN)
    val bottom = down(rows.last(), MARGIN)
    val topLeft = across(upper.minOf { first[it] }, -leftMargin)
    val topRight = across(upper.maxOf { last[it] }, rightMargin)
    val bottomLeft = minOf(across(lower.minOf { first[it] }, -leftMargin), topLeft + SLACK)
    val bottomRight = maxOf(across(lower.maxOf { last[it] }, rightMargin), topRight - SLACK)
    return listOf(
        CropPoint(topLeft, top),
        CropPoint(topRight, top),
        CropPoint(bottomRight, bottom),
        CropPoint(bottomLeft, bottom)
    )
}

private fun otsu(values: IntArray): Int {
    val histogram = IntArray(256)
    values.forEach { histogram[it]++ }
    val total = values.size.toDouble()
    val sum = histogram.indices.sumOf { it.toDouble() * histogram[it] }
    var below = 0.0
    var belowSum = 0.0
    var best = 0.0
    var threshold = 255
    var last = 255
    for (level in 0..254) {
        below += histogram[level]
        belowSum += level.toDouble() * histogram[level]
        if (below == 0.0 || below == total) continue
        val gap = belowSum / below - (sum - belowSum) / (total - below)
        val spread = below * (total - below) * gap * gap
        if (spread > best) {
            best = spread
            threshold = level
            last = level
        } else if (spread == best) {
            last = level
        }
    }
    return (threshold + last) / 2
}
