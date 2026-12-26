package com.trendoc.pdflite.documents

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PageTextTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val text = PageText(
        listOf(
            TextBlock(listOf(TextLine("Contents", 0.9f, TextBox(0f, 0f, 0.5f, 0.1f)))),
            TextBlock(
                listOf(
                    TextLine("Term 1", 0.5f, TextBox(0f, 0.25f, 0.5f, 0.35f)),
                    TextLine("Term 2", 0.25f, TextBox(0f, 0.35f, 0.5f, 0.45f))
                )
            )
        )
    )

    private fun DocumentStore.withPage(): String {
        val id = create("Notes", 1L).id
        addPage(id, CapturePage("a", fullFrameCorners, 0f))
        return id
    }

    @Test
    fun joinsLinesAndBlocks() {
        assertEquals("Contents\n\nTerm 1\nTerm 2", text.text)
    }

    @Test
    fun savedTextIsReadBack() {
        val store = DocumentStore(folder.root)
        val id = store.withPage()
        assertTrue(store.saveText(id, "a", text))
        assertEquals(text, store.loadText(id, "a"))
    }

    @Test
    fun textIsNotSavedForARemovedPage() {
        val store = DocumentStore(folder.root)
        val id = store.withPage()
        store.removePage(id, "a")
        assertFalse(store.saveText(id, "a", text))
        assertNull(store.loadText(id, "a"))
    }

    @Test
    fun removingAPageRemovesItsText() {
        val store = DocumentStore(folder.root)
        val id = store.withPage()
        store.saveText(id, "a", text)
        store.removePage(id, "a")
        assertFalse(File(folder.root, "$id/text_a.json").exists())
    }

    @Test
    fun findsEveryMatchAcrossPagesIgnoringCase() {
        assertEquals(
            listOf(TextMatch(0, 0), TextMatch(1, 4), TextMatch(1, 9)),
            findMatches(listOf("Term", "the term TERM"), "term")
        )
    }

    @Test
    fun blankSearchFindsNothing() {
        assertTrue(findMatches(listOf("a b"), " ").isEmpty())
    }
}
