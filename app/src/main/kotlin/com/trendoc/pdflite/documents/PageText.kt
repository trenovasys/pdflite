package com.trendoc.pdflite.documents

import com.trendoc.pdflite.layout.layoutPage

data class TextBox(val left: Float, val top: Float, val right: Float, val bottom: Float)

data class TextWord(val text: String, val confidence: Float)

data class TextLine(
    val text: String,
    val confidence: Float,
    val box: TextBox,
    val words: List<TextWord> = emptyList(),
    val slope: Float = 0f
)

data class TextBlock(val lines: List<TextLine>)

data class PageText(val blocks: List<TextBlock>, val edited: String? = null) {
    private val layout = layoutPage(blocks)

    val recognized: String = layout.text

    val text: String = edited ?: recognized

    val headings: List<IntRange> = if (edited == null) layout.headings else emptyList()

    fun uncertainRanges(threshold: Float): List<IntRange> {
        if (edited != null) return emptyList()
        val ranges = mutableListOf<IntRange>()
        layout.spans.forEach { (line, range) ->
            if (line.words.isEmpty()) {
                if (line.confidence < threshold && !range.isEmpty()) ranges.add(range)
            } else {
                var from = range.first
                line.words.forEach { word ->
                    val at = text.indexOf(word.text, from)
                    if (at >= 0 && word.text.isNotEmpty() && at + word.text.length <= range.last + 1) {
                        if (word.confidence < threshold) ranges.add(at until at + word.text.length)
                        from = at + word.text.length
                    }
                }
            }
        }
        return ranges
    }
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
