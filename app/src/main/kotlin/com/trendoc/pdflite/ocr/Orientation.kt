package com.trendoc.pdflite.ocr

import com.trendoc.pdflite.documents.TextLine
import com.trendoc.pdflite.ui.scan.CropPoint
import kotlin.math.roundToInt

private const val MIN_LETTERS = 20
private const val MIN_SHARE = 0.6f
private const val MIN_LINE_LETTERS = 3

fun uprightTurn(lines: List<TextLine>): Int {
    val letters = IntArray(4)
    lines.forEach { line ->
        val count = line.text.count { it.isLetterOrDigit() }
        if (count >= MIN_LINE_LETTERS) letters[(line.angle / 90f).roundToInt().mod(4)] += count
    }
    val total = letters.sum()
    val main = letters.indices.maxBy { letters[it] }
    if (total < MIN_LETTERS || letters[main] < total * MIN_SHARE) return 0
    return (4 - main) % 4 * 90
}

fun turnCorners(corners: List<CropPoint>, degrees: Int): List<CropPoint> {
    val turns = (degrees / 90).mod(4)
    var moved = corners
    repeat(turns) { moved = moved.map { CropPoint(1f - it.y, it.x) } }
    return moved.indices.map { moved[(it - turns).mod(moved.size)] }
}
