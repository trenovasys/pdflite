package com.trendoc.pdflite.layout

import com.trendoc.pdflite.documents.TextBlock
import com.trendoc.pdflite.documents.TextLine
import java.util.IdentityHashMap
import kotlin.math.abs

data class LineSpan(val line: TextLine, val range: IntRange)

data class PageLayout(val text: String, val spans: List<LineSpan>, val headings: List<IntRange>)

private const val HEADING_SCALE = 1.35f
private const val HEADING_LENGTH = 80
private const val HEADING_LETTERS = 1.2f
private const val PROSE_LENGTH = 30
private const val FULL_LINE = 0.85f
private const val PARAGRAPH_GAP = 1.2f
private const val TABLE_GAP = 2.5f
private const val ROW_OFFSET = 0.7f
private const val LABEL_LENGTH = 25

private val pageNumber = Regex("^\\W*\\d{1,4}\\W*$")
private val listStart = Regex("^\\s*([•·▪○●*–-]\\s+|\\(?\\d{1,2}[.)]\\s+|\\(?[a-zA-Z][.)]\\s+)")

private val TextLine.height get() = box.bottom - box.top
private val TextLine.middle get() = (box.top + box.bottom) / 2
private val TextLine.letterWidth get() = (box.right - box.left) / text.length

private class Entry(val pieces: List<TextLine>) {
    val left = pieces.minOf { it.box.left }
    val right = pieces.maxOf { it.box.right }
    val top = pieces.minOf { it.box.top }
    val bottom = pieces.maxOf { it.box.bottom }
    val height = pieces.map { it.height }.average().toFloat()
    val length = pieces.sumOf { it.text.length }
}

fun layoutPage(blocks: List<TextBlock>): PageLayout {
    val found = blocks.flatMap { it.lines }.filter { it.text.isNotBlank() }
    if (found.isEmpty()) return PageLayout("", emptyList(), emptyList())
    val lines = level(found)
    val originals = IdentityHashMap<TextLine, TextLine>()
    lines.forEachIndexed { index, line -> originals[line] = found[index] }
    val usualLetterWidth =
        lines.sumOf { (it.box.right - it.box.left).toDouble() }.toFloat() / lines.sumOf { it.text.length }
    val layout = write(order(rows(lines)), median(lines.map { it.height }), usualLetterWidth)
    return layout.copy(spans = layout.spans.map { it.copy(line = originals.getValue(it.line)) })
}

private fun median(values: List<Float>) = values.sorted()[(values.size - 1) / 2]

private fun level(lines: List<TextLine>): List<TextLine> {
    if (lines.isEmpty()) return lines
    val slope = median(lines.map { it.slope })
    return lines.map { line ->
        val box = line.box
        val middle = line.middle - slope * (box.left + box.right) / 2
        val height = maxOf(line.height - abs(slope) * (box.right - box.left), line.height * 0.4f)
        line.copy(box = box.copy(top = middle - height / 2, bottom = middle + height / 2))
    }
}

private fun rows(lines: List<TextLine>): List<List<TextLine>> {
    val rows = mutableListOf<MutableList<TextLine>>()
    lines.sortedBy { it.middle }.forEach { line ->
        val row = rows.lastOrNull()?.takeIf { members ->
            val middle = members.map { it.middle }.average().toFloat()
            val height = minOf(line.height, members.minOf { it.height })
            abs(line.middle - middle) < height * ROW_OFFSET &&
                members.none { line.box.left < it.box.right - height && it.box.left < line.box.right - height }
        }
        if (row != null) row.add(line) else rows.add(mutableListOf(line))
    }
    return rows.map { row -> row.sortedBy { it.box.left } }
}

private fun isTableRow(row: List<TextLine>) =
    row.size > 1 && (row.any { pageNumber.matches(it.text) } || row.dropLast(1).any { it.text.length <= LABEL_LENGTH && it.text.trimEnd().endsWith(':') })

private fun order(rows: List<List<TextLine>>): List<Entry> {
    val entries = mutableListOf<Entry>()
    val left = mutableListOf<TextLine>()
    val right = mutableListOf<TextLine>()
    var gutter = 0f

    fun flush() {
        (left + right).forEach { entries.add(Entry(listOf(it))) }
        left.clear()
        right.clear()
    }

    rows.forEach { row ->
        when {
            isTableRow(row) -> {
                flush()
                entries.add(Entry(row))
            }
            row.size > 1 -> {
                if (left.isEmpty() && right.isEmpty()) gutter = (row[0].box.right + row[1].box.left) / 2
                row.forEach { if ((it.box.left + it.box.right) / 2 < gutter) left.add(it) else right.add(it) }
            }
            else -> {
                val line = row[0]
                val inColumns = left.isNotEmpty() || right.isNotEmpty()
                if (inColumns && line.box.right <= gutter) {
                    left.add(line)
                } else if (inColumns && line.box.left >= gutter) {
                    right.add(line)
                } else {
                    flush()
                    entries.add(Entry(row))
                }
            }
        }
    }
    flush()
    return entries
}

private fun write(entries: List<Entry>, usualHeight: Float, usualLetterWidth: Float): PageLayout {
    val text = StringBuilder()
    val spans = mutableListOf<LineSpan>()
    val headings = mutableListOf<IntRange>()
    val edge = entries.maxOf { it.right }
    var previous: Entry? = null
    var previousHeading = false

    entries.forEach { entry ->
        val first = entry.pieces.first()
        val heading = entry.pieces.size == 1 && entry.length <= HEADING_LENGTH &&
            entry.height >= usualHeight * HEADING_SCALE && first.letterWidth >= usualLetterWidth * HEADING_LETTERS
        val listItem = listStart.containsMatchIn(first.text)
        previous?.let { before ->
            val gap = entry.top - before.bottom
            val continues = !heading && !previousHeading && !listItem &&
                before.pieces.size == 1 && entry.pieces.size == 1 &&
                before.length >= PROSE_LENGTH && before.right >= edge * FULL_LINE &&
                gap < entry.height * PARAGRAPH_GAP && gap > -entry.height &&
                abs(entry.left - before.left) < entry.height * 2
            if (!continues) {
                val tableRows = before.pieces.size > 1 && entry.pieces.size > 1
                val apart = heading || previousHeading || gap <= -entry.height ||
                    gap >= entry.height * (if (tableRows) TABLE_GAP else PARAGRAPH_GAP)
                text.append(if (apart) "\n\n" else "\n")
            } else if (text.length > 1 && text.last() == '-' && text[text.length - 2].isLetter() && first.text.first().isLowerCase()) {
                text.deleteCharAt(text.length - 1)
                val last = spans.removeAt(spans.lastIndex)
                spans.add(last.copy(range = last.range.first until text.length))
            } else {
                text.append(' ')
            }
        }
        val start = text.length
        entry.pieces.forEachIndexed { index, line ->
            if (index > 0) text.append(' ')
            val from = text.length
            text.append(line.text)
            spans.add(LineSpan(line, from until text.length))
        }
        if (heading) headings.add(start until text.length)
        previous = entry
        previousHeading = heading
    }
    return PageLayout(text.toString(), spans, headings)
}
