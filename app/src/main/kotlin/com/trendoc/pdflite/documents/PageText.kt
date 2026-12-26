package com.trendoc.pdflite.documents

data class TextBox(val left: Float, val top: Float, val right: Float, val bottom: Float)

data class TextWord(val text: String, val confidence: Float)

data class TextLine(
    val text: String,
    val confidence: Float,
    val box: TextBox,
    val words: List<TextWord> = emptyList()
)

data class TextBlock(val lines: List<TextLine>)

data class PageText(val blocks: List<TextBlock>, val edited: String? = null) {
    val recognized: String = blocks.joinToString("\n\n") { block -> block.lines.joinToString("\n") { it.text } }

    val text: String = edited ?: recognized

    fun uncertainRanges(threshold: Float): List<IntRange> {
        if (edited != null) return emptyList()
        val ranges = mutableListOf<IntRange>()
        var lineStart = 0
        blocks.forEach { block ->
            block.lines.forEach { line ->
                if (line.words.isEmpty()) {
                    if (line.confidence < threshold && line.text.isNotEmpty()) {
                        ranges.add(lineStart until lineStart + line.text.length)
                    }
                } else {
                    var from = 0
                    line.words.forEach { word ->
                        val at = line.text.indexOf(word.text, from)
                        if (at >= 0 && word.text.isNotEmpty()) {
                            if (word.confidence < threshold) ranges.add(lineStart + at until lineStart + at + word.text.length)
                            from = at + word.text.length
                        }
                    }
                }
                lineStart += line.text.length + 1
            }
            lineStart += 1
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
