package com.trendoc.pdflite.documents

import com.trendoc.pdflite.export.Rule
import com.trendoc.pdflite.layout.layoutPage

data class TextBox(val left: Float, val top: Float, val right: Float, val bottom: Float)

data class TextWord(val text: String, val confidence: Float, val box: TextBox? = null)

data class TextLine(
    val text: String,
    val confidence: Float,
    val box: TextBox,
    val words: List<TextWord> = emptyList(),
    val slope: Float = 0f,
    val angle: Float = 0f
)

data class TextBlock(val lines: List<TextLine>)

data class PageText(val blocks: List<TextBlock>, val edited: String? = null, val rules: List<Rule> = emptyList()) {
    private val layout = layoutPage(blocks, rules)

    val recognized: String = layout.text

    val text: String = edited ?: recognized

    val headings: List<IntRange> = if (edited == null) layout.headings else emptyList()

    fun placedLines(): List<PlacedLine> {
        val lines = layout.spans.map { span ->
            PlacedLine(span.line, span.line.text, layout.headings.any { span.range.first in it })
        }
        val corrected = edited ?: return lines
        val words = layout.spans.map { recognized.substring(it.range).splitWords() }
        return correctedLines(words, corrected.splitWords()).mapIndexed { index, text -> lines[index].copy(text = text) }
    }

    fun uncertainRanges(threshold: Float, current: String = text): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        layout.spans.forEach { (line, range) ->
            if (line.words.isEmpty()) {
                if (line.confidence < threshold && !range.isEmpty()) ranges.add(range)
            } else {
                var from = range.first
                line.words.forEach { word ->
                    val at = recognized.indexOf(word.text, from)
                    if (at >= 0 && word.text.isNotEmpty() && at + word.text.length <= range.last + 1) {
                        if (word.confidence < threshold) ranges.add(at until at + word.text.length)
                        from = at + word.text.length
                    }
                }
            }
        }
        return if (current == recognized) ranges else carriedOver(ranges, recognized, current)
    }
}

private fun carriedOver(ranges: List<IntRange>, before: String, after: String): List<IntRange> {
    val old = Regex("\\S+").findAll(before).toList()
    val new = Regex("\\S+").findAll(after).toList()
    val common = Array(old.size + 1) { IntArray(new.size + 1) }
    for (i in old.indices.reversed()) {
        for (j in new.indices.reversed()) {
            common[i][j] = if (old[i].value == new[j].value) {
                common[i + 1][j + 1] + 1
            } else {
                maxOf(common[i + 1][j], common[i][j + 1])
            }
        }
    }
    val carried = mutableListOf<IntRange>()
    var i = 0
    var j = 0
    while (i < old.size && j < new.size) {
        if (old[i].value == new[j].value) {
            val word = old[i].range
            val shift = new[j].range.first - word.first
            ranges.forEach { range ->
                val first = maxOf(range.first, word.first)
                val last = minOf(range.last, word.last)
                if (first <= last) carried.add(first + shift..last + shift)
            }
            i++
            j++
        } else if (common[i + 1][j] >= common[i][j + 1]) {
            i++
        } else {
            j++
        }
    }
    return carried
}

data class PlacedLine(val line: TextLine, val text: String, val heading: Boolean)

private fun String.splitWords() = split(Regex("\\s+")).filter { it.isNotEmpty() }

fun correctedLines(lines: List<List<String>>, edited: List<String>): List<String> {
    if (lines.isEmpty()) return emptyList()
    val words = lines.flatMapIndexed { line, found -> found.map { it to line } }
    val common = Array(words.size + 1) { IntArray(edited.size + 1) }
    for (i in words.indices.reversed()) {
        for (j in edited.indices.reversed()) {
            common[i][j] = if (words[i].first == edited[j]) {
                common[i + 1][j + 1] + 1
            } else {
                maxOf(common[i + 1][j], common[i][j + 1])
            }
        }
    }

    val result = List(lines.size) { mutableListOf<String>() }
    val replaced = mutableListOf<Int>()
    val added = mutableListOf<String>()
    var last = 0

    fun placeChanges() {
        added.forEachIndexed { index, word ->
            val line = if (replaced.isEmpty()) last else replaced[index * replaced.size / added.size]
            result[line].add(word)
        }
        replaced.clear()
        added.clear()
    }

    var i = 0
    var j = 0
    while (i < words.size || j < edited.size) {
        when {
            i < words.size && j < edited.size && words[i].first == edited[j] -> {
                placeChanges()
                last = words[i].second
                result[last].add(edited[j])
                i++
                j++
            }
            j >= edited.size || (i < words.size && common[i + 1][j] >= common[i][j + 1]) -> {
                replaced.add(words[i].second)
                i++
            }
            else -> {
                added.add(edited[j])
                j++
            }
        }
    }
    placeChanges()
    return result.map { it.joinToString(" ") }
}

data class TextMatch(val page: Int, val start: Int)

fun findMatches(pages: List<String>, query: String): List<TextMatch> {
    if (query.isBlank()) return emptyList()
    return pages.flatMapIndexed { page, text ->
        generateSequence(text.indexOf(query, ignoreCase = true)) { previous ->
            text.indexOf(query, previous + query.length, ignoreCase = true)
        }.takeWhile { it >= 0 }.map { TextMatch(page, it) }.toList()
    }
}
