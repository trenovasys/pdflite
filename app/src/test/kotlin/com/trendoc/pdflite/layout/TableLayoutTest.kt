package com.trendoc.pdflite.layout

import com.trendoc.pdflite.documents.TextBlock
import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import com.trendoc.pdflite.documents.TextWord
import com.trendoc.pdflite.export.Rule
import org.junit.Assert.assertEquals
import org.junit.Test

class TableLayoutTest {
    private fun line(text: String, left: Float, top: Float, right: Float) =
        TextLine(text, 0.9f, TextBox(left, top, right, top + 0.02f))

    private fun layout(lines: List<TextLine>, rules: List<Rule> = emptyList()) =
        layoutPage(listOf(TextBlock(lines)), rules)

    private val grid = listOf(0.1f, 0.2f, 0.3f).map { Rule(0.05f, it, 0.95f, it) } +
        listOf(0.05f, 0.3f, 0.95f).map { Rule(it, 0.1f, it, 0.3f) }

    @Test
    fun aRuledTableKeepsEachCellTogether() {
        val page = layout(
            listOf(
                line("The posts on offer", 0.1f, 0.05f, 0.5f),
                line("Network", 0.08f, 0.12f, 0.25f),
                line("Degree in computer science with", 0.35f, 0.12f, 0.9f),
                line("Administrator", 0.08f, 0.15f, 0.25f),
                line("five years of experience", 0.35f, 0.15f, 0.8f),
                line("Cashier", 0.08f, 0.22f, 0.25f),
                line("B.Com with two years", 0.35f, 0.22f, 0.8f)
            ),
            grid
        )
        assertEquals(
            "The posts on offer\n\nNetwork Administrator\tDegree in computer science with five years of experience" +
                "\nCashier\tB.Com with two years",
            page.text.replace("\n\n\n", "\n\n")
        )
    }

    @Test
    fun aRowLineMissingFromOneColumnStillSeparatesRows() {
        val broken = listOf(Rule(0.05f, 0.1f, 0.95f, 0.1f), Rule(0.3f, 0.2f, 0.95f, 0.2f), Rule(0.05f, 0.3f, 0.95f, 0.3f)) +
            listOf(0.05f, 0.3f, 0.95f).map { Rule(it, 0.1f, it, 0.3f) }
        val page = layout(
            listOf(
                line("English", 0.08f, 0.12f, 0.25f),
                line("38", 0.35f, 0.12f, 0.4f),
                line("Urdu", 0.08f, 0.22f, 0.25f),
                line("57", 0.35f, 0.22f, 0.4f)
            ),
            broken
        )
        assertEquals("English\t38\nUrdu\t57", page.text)
    }

    @Test
    fun aLineRunningAcrossAColumnLineIsSplit() {
        val words = listOf(
            TextWord("BPS-15", 0.9f, TextBox(0.2f, 0.12f, 0.28f, 0.14f)),
            TextWord("University", 0.9f, TextBox(0.32f, 0.12f, 0.5f, 0.14f))
        )
        val page = layout(listOf(line("BPS-15 University", 0.2f, 0.12f, 0.5f).copy(words = words)), grid)
        assertEquals("BPS-15\tUniversity", page.text)
    }

    @Test
    fun alignedShortCellsBecomeATableWithoutLines() {
        val page = layout(
            listOf("English" to "38", "Urdu" to "57", "Physics" to "35").flatMapIndexed { row, (name, marks) ->
                val top = 0.1f + row * 0.03f
                listOf(line(name, 0.1f, top, 0.25f), line(marks, 0.6f, top, 0.65f))
            }
        )
        assertEquals("English\t38\nUrdu\t57\nPhysics\t35", page.text)
    }

    @Test
    fun threeColumnsOfProseAreReadOneAfterTheOther() {
        val page = layout(
            (0..1).flatMap { row ->
                listOf("first", "second", "third").mapIndexed { column, name ->
                    val left = 0.05f + column * 0.32f
                    line("the $name column has a longer line $row", left, 0.1f + row * 0.03f, left + 0.28f)
                }
            }
        )
        assertEquals(
            listOf("first 0", "first 1", "second 0", "second 1", "third 0", "third 1"),
            page.spans.map { "${it.line.text.split(" ")[1]} ${it.line.text.takeLast(1)}" }
        )
    }
}
