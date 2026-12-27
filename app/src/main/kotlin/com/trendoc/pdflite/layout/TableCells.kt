package com.trendoc.pdflite.layout

import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import com.trendoc.pdflite.documents.TextWord
import com.trendoc.pdflite.export.Rule
import kotlin.math.abs

private const val SAME_EDGE = 0.01f
private const val SAME_ROW = 0.6f
private const val MIDDLE = 0.5f

private class Placed(val index: Int, val top: Float, val left: Float)

private val Rule.isAcross get() = abs(endX - startX) >= abs(endY - startY)

private fun Rule.heightAt(x: Float) =
    if (endX == startX) startY else startY + (endY - startY) * (x - startX) / (endX - startX)

private fun Rule.sideAt(y: Float) =
    if (endY == startY) startX else startX + (endX - startX) * (y - startY) / (endY - startY)

private fun Rule.spansAcross(x: Float) = x >= minOf(startX, endX) - SAME_EDGE && x <= maxOf(startX, endX) + SAME_EDGE

private fun Rule.spansDown(y: Float) = y >= minOf(startY, endY) - SAME_EDGE && y <= maxOf(startY, endY) + SAME_EDGE

fun ruledRows(lines: List<TextLine>, rules: List<Rule>): List<List<List<Int>>> {
    if (rules.isEmpty()) return emptyList()
    val across = rules.filter { it.isAcross }
    val down = rules.filterNot { it.isAcross }
    val enclosed = lines.mapIndexedNotNull { index, line ->
        val x = (line.box.left + line.box.right) / 2
        val y = (line.box.top + line.box.bottom) / 2
        val horizontal = across.filter { it.spansAcross(x) }
        val vertical = down.filter { it.spansDown(y) }.map { it.sideAt(y) }
        val above = across.filter { it.heightAt(x) < y }.maxByOrNull { it.heightAt(x) }
        val before = vertical.filter { it < x }.maxOrNull()
        val boxed = horizontal.any { it.heightAt(x) < y } && horizontal.any { it.heightAt(x) > y }
        if (above == null || before == null || !boxed || vertical.none { it > x }) {
            null
        } else {
            Placed(index, above.heightAt(MIDDLE), before)
        }
    }
    if (enclosed.isEmpty()) return emptyList()

    val usualHeight = enclosed.map { lines[it.index].box.bottom - lines[it.index].box.top }.sorted()[enclosed.size / 2]
    val rows = mutableListOf<MutableList<Placed>>()
    enclosed.sortedBy { it.top }.forEach { placed ->
        val row = rows.lastOrNull()?.takeIf { placed.top - it.first().top < usualHeight * SAME_ROW }
        if (row != null) row.add(placed) else rows.add(mutableListOf(placed))
    }
    return rows.map { row ->
        val cells = mutableListOf<MutableList<Placed>>()
        row.sortedBy { it.left }.forEach { placed ->
            val cell = cells.lastOrNull()?.takeIf { placed.left - it.first().left < SAME_EDGE }
            if (cell != null) cell.add(placed) else cells.add(mutableListOf(placed))
        }
        cells.map { cell ->
            cell.sortedWith(compareBy<Placed> { lines[it.index].box.top }.thenBy { lines[it.index].box.left }).map { it.index }
        }
    }.filter { it.size > 1 }
}

fun splitAtColumns(line: TextLine, rules: List<Rule>): List<TextLine> {
    if (line.words.size < 2 || line.words.any { it.box == null }) return listOf(line)
    val middle = (line.box.top + line.box.bottom) / 2
    val edges = rules.filter { !it.isAcross && it.spansDown(middle) }.map { it.sideAt(middle) }
    fun centre(word: TextWord) = (word.box!!.left + word.box.right) / 2
    val parts = mutableListOf(mutableListOf(line.words.first()))
    line.words.drop(1).forEach { word ->
        val previous = parts.last().last()
        if (edges.any { it > centre(previous) && it < centre(word) }) parts.add(mutableListOf(word))
        else parts.last().add(word)
    }
    if (parts.size == 1) return listOf(line)
    return parts.map { words ->
        val box = TextBox(
            words.minOf { it.box!!.left },
            words.minOf { it.box!!.top },
            words.maxOf { it.box!!.right },
            words.maxOf { it.box!!.bottom }
        )
        line.copy(text = words.joinToString(" ") { it.text }, box = box, words = words)
    }
}
