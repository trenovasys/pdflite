package com.trendoc.pdflite.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CellFitTest {
    private val rules = listOf(
        Rule(0f, 100f, 200f, 100f),
        Rule(0f, 120f, 200f, 120f),
        Rule(100f, 90f, 100f, 130f)
    )

    private fun at(x: Float, y: Float, length: Float) = LinePlacement(x, y, length, 10f, 1f, 0f)

    @Test
    fun textSittingOnALineIsLiftedClear() {
        val fitted = fitInCell(at(10f, 100f, 40f), rules).at
        assertTrue(fitted.y - fitted.size * 0.22f > 100f)
    }

    @Test
    fun textReachingTheLineAboveIsLowered() {
        val fitted = fitInCell(at(10f, 115f, 40f), rules).at
        assertTrue(fitted.y + fitted.size * 0.72f < 120f)
    }

    @Test
    fun textStaysInsideItsColumn() {
        val fitted = fitInCell(at(60f, 106f, 45f), rules)
        assertTrue(fitted.at.x + fitted.maxLength < 100f)
    }

    @Test
    fun textAwayFromTablesIsUntouched() {
        val line = at(10f, 300f, 40f)
        assertEquals(line, fitInCell(line, rules).at)
    }
}
