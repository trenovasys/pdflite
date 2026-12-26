package com.trendoc.pdflite.ocr

import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.documents.TextBlock
import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine

private const val SAME_PLACE = 0.4f
private const val CLEARLY_BETTER = 0.03f

private val TextBox.area get() = maxOf(right - left, 0f) * maxOf(bottom - top, 0f)

private fun samePlace(first: TextBox, second: TextBox): Boolean {
    val width = minOf(first.right, second.right) - maxOf(first.left, second.left)
    val height = minOf(first.bottom, second.bottom) - maxOf(first.top, second.top)
    if (width <= 0f || height <= 0f) return false
    return width * height >= minOf(first.area, second.area) * SAME_PLACE
}

fun mergeReadings(base: PageText, detail: PageText): PageText {
    val blocks = base.blocks.map { it.lines.toMutableList() }.toMutableList()
    val added = mutableListOf<TextLine>()
    detail.blocks.flatMap { it.lines }.forEach { candidate ->
        val matches = blocks.flatMap { lines -> lines.filter { samePlace(it.box, candidate.box) }.map { lines to it } }
        if (matches.isEmpty()) {
            added.add(candidate)
        } else if (matches.size == 1) {
            val (lines, current) = matches.single()
            val complete = candidate.text.length >= current.text.length * 0.9f
            if (complete && candidate.confidence > current.confidence + CLEARLY_BETTER) {
                lines[lines.indexOf(current)] = candidate
            }
        }
    }
    return PageText(blocks.map { TextBlock(it) } + added.map { TextBlock(listOf(it)) })
}
