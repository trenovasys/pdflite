package com.trendoc.pdflite.export

import kotlin.math.abs

private const val DESCENT = 0.22f
private const val ASCENT = 0.72f
private const val PAD = 1.2f
private const val SMALLEST_SHRINK = 0.6f
private const val OVERRUN = 1.05f

data class FittedText(val at: LinePlacement, val maxLength: Float)

private fun Rule.heightAt(x: Float) =
    if (endX == startX) startY else startY + (endY - startY) * (x - startX) / (endX - startX)

private fun Rule.sideAt(y: Float) =
    if (endY == startY) startX else startX + (endX - startX) * (y - startY) / (endY - startY)

private val Rule.isAcross get() = abs(endX - startX) >= abs(endY - startY)

fun fitInCell(at: LinePlacement, rules: List<Rule>): FittedText {
    val drop = at.sin * at.length / 2
    val centreX = at.x + at.cos * at.length / 2
    val baseline = at.y - drop
    val middle = baseline + at.size * (ASCENT - DESCENT) / 2

    val across = rules.filter { it.isAcross && centreX >= minOf(it.startX, it.endX) && centreX <= maxOf(it.startX, it.endX) }
        .map { it.heightAt(centreX) }
    val floor = across.filter { it < middle }.maxOrNull()
    val ceiling = across.filter { it >= middle }.minOrNull()

    var size = at.size
    if (floor != null && ceiling != null) {
        val room = (ceiling - floor - 2 * PAD) / (ASCENT + DESCENT)
        if (room < size && room >= size * SMALLEST_SHRINK) size = room
    }
    var fitted = baseline
    if (floor != null) fitted = maxOf(fitted, floor + PAD + size * DESCENT)
    if (ceiling != null) {
        val highest = ceiling - PAD - size * ASCENT
        if (floor == null || highest >= floor + PAD + size * DESCENT) fitted = minOf(fitted, highest)
    }

    val down = rules.filter { !it.isAcross && middle >= minOf(it.startY, it.endY) && middle <= maxOf(it.startY, it.endY) }
        .map { it.sideAt(middle) }
    val left = down.filter { it < centreX }.maxOrNull()
    val right = down.filter { it >= centreX }.minOrNull()
    val x = if (left == null) at.x else maxOf(at.x, left + PAD)
    val room = if (right == null) Float.MAX_VALUE else right - PAD - x
    val maxLength = minOf(room, at.length * OVERRUN)

    return FittedText(at.copy(x = x, y = fitted + drop, size = size), maxLength)
}

fun columnEdges(rules: List<Rule>, middle: Float): List<Float> =
    rules.filter { !it.isAcross && middle >= minOf(it.startY, it.endY) && middle <= maxOf(it.startY, it.endY) }
        .map { it.sideAt(middle) }
