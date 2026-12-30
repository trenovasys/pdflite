package com.trendoc.pdflite.export

import com.trendoc.pdflite.documents.PlacedLine
import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import kotlin.math.abs

private const val LEAST_CONFIDENCE = 0.35f
private const val HEADING_SCALE = 1.35f
private const val TITLE_SCALE = 1.7f
private const val LARGEST_HEADING = 2.4f
private const val LINE_ROOM = 1.02f
private const val BESIDE = 0.2f
private const val INDENT = 1.2f
private const val SNAP = 0.8f
private const val MOST_GAP = 0.9f
private const val MOST_OVERLAP = -0.6f
private const val MARGIN_PROBE = 1.2f
private const val PANEL_GAP = 3f
private const val PANEL_SIDE = 1.5f
private const val PANEL_PAD = 0.5f
private const val PANEL_TINT = 60
private const val SAME_COLOR = 120
private const val DARK_PANEL = 140
private const val PLAIN_INK = 70
private const val TEXT_INK = 0x222222
private const val ROOM = 0.5f

private val listStart = Regex("^\\s*([•·▪○●*–-]\\s+|\\(?\\d{1,2}[.)]?\\s+|\\(?[a-zA-Z][.)]\\s+)")

data class TypedLine(
    val placed: PlacedLine,
    val left: Float,
    val right: Float,
    val middle: Float,
    val size: Float,
    val heading: Boolean,
    val ink: Int
)

data class Panel(val box: TextBox, val color: Int)

class TypedPage(val panels: List<Panel>, val lines: List<TypedLine>)

private class Level(val placed: PlacedLine, val left: Float, val right: Float, val middle: Float, val height: Float) {
    var heading = false
    var fill = WHITE
    val top get() = middle - height / 2
    val bottom get() = middle + height / 2
}

fun typePage(placed: List<PlacedLine>, colors: ColorImage, pictures: List<TextBox>): TypedPage {
    val read = placed.filter {
        it.text.isNotBlank() && it.line.confidence >= LEAST_CONFIDENCE && !isInPicture(it.line.box, pictures)
    }
    if (read.isEmpty()) return TypedPage(emptyList(), emptyList())
    val slope = middleOf(read.map { it.line.slope })
    val levelled = read.map { level(it, slope) }
    val body = middleOf(levelled.map { it.height })
    val unit = body * colors.height / colors.width
    val paper = paperLuma(colors)
    levelled.forEach {
        it.heading = it.height >= body * TITLE_SCALE || (it.placed.heading && it.height >= body * HEADING_SCALE)
        it.fill = fillBeside(colors, it, unit, paper)
    }
    val paragraphs = paragraphs(levelled.sortedBy { it.middle }, body, unit)
    val bands = findBands(colors, pictures)
    val panels = panels(paragraphs.filter { it.first().fill != WHITE }, body, unit)
        .filterNot { panel -> bands.any { overlaps(panel.box, it.box) } } + bands
    val lefts = snapped(paragraphs.map { paragraph -> middleOf(paragraph.map { it.left }) }, unit * SNAP)
    val lines = paragraphs.flatMapIndexed { index, paragraph ->
        val first = paragraph.first().middle
        val step = if (paragraph.size > 1) (paragraph.last().middle - first) / (paragraph.size - 1) else 0f
        val right = paragraph.maxOf { it.right } + unit * ROOM
        paragraph.mapIndexed { row, line ->
            val middle = first + step * row
            val behind = panels.lastOrNull {
                line.left < it.box.right && line.right > it.box.left && middle in it.box.top..it.box.bottom
            }?.color ?: WHITE
            TypedLine(
                line.placed,
                lefts[index],
                right,
                middle,
                if (line.heading) minOf(line.height, body * LARGEST_HEADING) else body,
                line.heading,
                inkOn(colors, line.placed.line, behind)
            )
        }
    }
    return TypedPage(panels, spaced(lines.map { besidePictures(it, pictures) }))
}

private fun middleOf(values: List<Float>) = values.sorted()[(values.size - 1) / 2]

private fun level(placed: PlacedLine, slope: Float): Level {
    val box = placed.line.box
    val height = maxOf(box.bottom - box.top - abs(slope) * (box.right - box.left), (box.bottom - box.top) * 0.4f)
    val middle = (box.top + box.bottom) / 2 - slope * ((box.left + box.right) / 2 - 0.5f)
    return Level(placed, box.left, box.right, middle, height * tailCorrection(placed.text))
}

private fun fillBeside(colors: ColorImage, line: Level, unit: Float, paper: Int): Int {
    val x = ((line.placed.line.box.left - unit * MARGIN_PROBE) * colors.width).toInt().coerceIn(0, colors.width - 1)
    val box = line.placed.line.box
    val y = ((box.top + box.bottom) / 2 * colors.height).toInt().coerceIn(0, colors.height - 1)
    return colorAt(colors, x, y, paper)
}

private fun distance(first: Int, second: Int) =
    abs(first.red - second.red) + abs(first.green - second.green) + abs(first.blue - second.blue)

private fun paragraphs(lines: List<Level>, body: Float, unit: Float): List<List<Level>> {
    val result = mutableListOf<MutableList<Level>>()
    lines.forEach { line ->
        val home = result.lastOrNull { paragraph ->
            val last = paragraph.last()
            val gap = line.top - last.bottom
            gap > body * MOST_OVERLAP && gap < body * MOST_GAP &&
                abs(line.left - last.left) < unit * INDENT &&
                line.heading == last.heading &&
                distance(line.fill, last.fill) <= SAME_COLOR &&
                !listStart.containsMatchIn(line.placed.text)
        }
        if (home != null) home.add(line) else result.add(mutableListOf(line))
    }
    return result
}

private fun snapped(lefts: List<Float>, reach: Float): List<Float> {
    val columns = mutableListOf<Float>()
    lefts.sorted().forEach { if (columns.isEmpty() || it - columns.last() > reach) columns.add(it) }
    return lefts.map { left -> columns.last { it <= left } }
}

private fun panels(paragraphs: List<List<Level>>, body: Float, unit: Float): List<Panel> {
    val found = mutableListOf<Panel>()
    paragraphs.sortedBy { it.first().top }.forEach { paragraph ->
        val color = paragraph.first().fill
        val box = TextBox(
            (paragraph.minOf { it.left } - unit * PANEL_SIDE).coerceAtLeast(0f),
            (paragraph.minOf { it.top } - body * PANEL_PAD).coerceAtLeast(0f),
            (paragraph.maxOf { it.right } + unit).coerceAtMost(1f),
            (paragraph.maxOf { it.bottom } + body * PANEL_PAD).coerceAtMost(1f)
        )
        val index = found.indexOfLast {
            distance(it.color, color) <= SAME_COLOR &&
                box.left < it.box.right && it.box.left < box.right &&
                box.top - it.box.bottom < body * PANEL_GAP
        }
        if (index < 0) {
            found.add(Panel(box, color))
        } else {
            val before = found[index].box
            found[index] = Panel(
                TextBox(
                    minOf(before.left, box.left),
                    minOf(before.top, box.top),
                    maxOf(before.right, box.right),
                    maxOf(before.bottom, box.bottom)
                ),
                found[index].color
            )
        }
    }
    return found.map { if (it.color.luma < DARK_PANEL) it else it.copy(color = tinted(it.color)) }
}

private fun tinted(color: Int): Int {
    fun lift(channel: Int) = channel + (255 - channel) * PANEL_TINT / 100
    return (lift(color.red) shl 16) or (lift(color.green) shl 8) or lift(color.blue)
}

private fun inkOn(colors: ColorImage, line: TextLine, behind: Int): Int {
    if (behind.luma < DARK_PANEL) return WHITE
    val ink = inkColor(colors, line.box, behind)
    val spread = maxOf(ink.red, ink.green, ink.blue) - minOf(ink.red, ink.green, ink.blue)
    return if (spread < PLAIN_INK || ink.luma > DARK_PANEL) TEXT_INK else ink
}

private fun besidePictures(line: TypedLine, pictures: List<TextBox>): TypedLine {
    val edge = pictures
        .filter { it.left > line.left + BESIDE && line.middle in it.top..it.bottom }
        .minOfOrNull { it.left } ?: return line
    return line.copy(right = minOf(line.right, edge))
}

private fun overlaps(first: TextBox, second: TextBox) =
    first.left < second.right && second.left < first.right && first.top < second.bottom && second.top < first.bottom

private fun spaced(lines: List<TypedLine>): List<TypedLine> {
    val placed = mutableListOf<TypedLine>()
    lines.sortedBy { it.middle }.forEach { line ->
        val least = placed
            .filter { it.placed.line.box.left < line.placed.line.box.right && line.placed.line.box.left < it.placed.line.box.right }
            .maxOfOrNull { it.middle + (it.size + line.size) / 2 * LINE_ROOM } ?: line.middle
        placed.add(line.copy(middle = maxOf(line.middle, least)))
    }
    return placed
}
