package com.trendoc.pdflite.layout

import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.documents.TextBlock
import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import com.trendoc.pdflite.documents.TextWord
import org.junit.Assert.assertEquals
import org.junit.Test

class PageLayoutTest {
    private fun line(text: String, left: Float, top: Float, right: Float, height: Float = 0.02f) =
        TextLine(text, 0.9f, TextBox(left, top, right, top + height))

    private fun layout(vararg lines: TextLine) = layoutPage(listOf(TextBlock(lines.toList())))

    @Test
    fun contentsRowsAreReadAcross() {
        val page = layout(
            line("Chapter One:", 0.1f, 0.10f, 0.3f),
            line("Chapter Two:", 0.1f, 0.13f, 0.3f),
            line("Qaida", 0.4f, 0.10f, 0.6f),
            line("Surahs", 0.4f, 0.13f, 0.6f),
            line("7", 0.8f, 0.10f, 0.82f),
            line("8", 0.8f, 0.13f, 0.82f)
        )
        assertEquals("Chapter One: Qaida 7\nChapter Two: Surahs 8", page.text)
    }

    @Test
    fun columnsAreReadOneAfterTheOther() {
        val page = layout(
            line("research", 0.1f, 0.10f, 0.3f),
            line("sorting", 0.5f, 0.10f, 0.7f),
            line("fair testing", 0.1f, 0.13f, 0.3f),
            line("patterns", 0.5f, 0.13f, 0.7f),
            line("A sentence across the whole page.", 0.1f, 0.20f, 0.9f)
        )
        assertEquals("research\nfair testing\n\nsorting\npatterns\n\nA sentence across the whole page.", page.text)
    }

    @Test
    fun wrappedLinesBecomeOneParagraphAndHeadingsStandApart() {
        val page = layout(
            line("Introduction", 0.1f, 0.05f, 0.4f, 0.05f),
            line("Welcome to this book, we hope you will enjoy sci-", 0.1f, 0.12f, 0.9f),
            line("ence and the activities inside it.", 0.1f, 0.145f, 0.6f),
            line("1. Plants", 0.1f, 0.17f, 0.3f),
            line("2. Light", 0.1f, 0.195f, 0.3f)
        )
        assertEquals(
            "Introduction\n\nWelcome to this book, we hope you will enjoy science and the activities inside it.\n1. Plants\n2. Light",
            page.text
        )
        assertEquals(listOf("Introduction"), page.headings.map { page.text.substring(it) })
    }

    @Test
    fun doubtfulWordsAreFoundAfterRearranging() {
        val words = listOf(TextWord("ence", 0.2f), TextWord("thot", 0.2f))
        val text = PageText(
            listOf(
                TextBlock(
                    listOf(
                        line("Welcome to this book, we hope you will enjoy sci-", 0.1f, 0.12f, 0.9f),
                        line("ence thot", 0.1f, 0.145f, 0.3f).copy(words = words)
                    )
                )
            )
        )
        assertEquals(listOf("ence", "thot"), text.uncertainRanges(0.5f).map { text.text.substring(it) })
    }

    @Test
    fun aTallBoxWithNormalLettersIsNotAHeading() {
        val page = layout(
            line("A long line from a tilted photograph of a page", 0.1f, 0.10f, 0.9f, 0.04f),
            line("and the line that follows it on the page", 0.1f, 0.15f, 0.8f),
            line("then one more ordinary line of the text", 0.1f, 0.18f, 0.78f)
        )
        assertEquals(emptyList<IntRange>(), page.headings)
    }

    @Test
    fun tiltedRowsAreLevelledBeforeReading() {
        fun tilted(text: String, left: Float, top: Float, right: Float) =
            line(text, left, top, right, 0.02f + 0.1f * (right - left)).copy(slope = -0.1f)

        val page = layout(
            tilted("Introduction", 0.1f, 0.10f, 0.3f),
            tilted("6", 0.8f, 0.037f, 0.82f),
            tilted("How to use this", 0.1f, 0.14f, 0.3f),
            tilted("8", 0.8f, 0.077f, 0.82f)
        )
        assertEquals("Introduction 6\n\nHow to use this 8", page.text.replace(Regex("\n+"), "\n\n"))
    }
}
