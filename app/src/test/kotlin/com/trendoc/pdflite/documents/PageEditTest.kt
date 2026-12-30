package com.trendoc.pdflite.documents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PageEditTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val box = TextBox(0f, 0f, 1f, 1f)

    private val text = PageText(
        listOf(
            TextBlock(listOf(TextLine("the the thot", 0.9f, box, listOf(TextWord("the", 0.9f), TextWord("the", 0.2f), TextWord("thot", 0.3f))))),
            TextBlock(listOf(TextLine("faint line", 0.1f, box)))
        )
    )

    private fun DocumentStore.withText(name: String = "Notes"): String {
        val id = create(name, 1L).id
        addPage(id, CapturePage("a", fullFrameCorners, 0f))
        saveText(id, "a", text)
        return id
    }

    @Test
    fun marksDoubtfulWordsAndUnscoredWordLines() {
        val marked = text.uncertainRanges(0.5f).map { text.text.substring(it) }
        assertEquals(listOf("the", "thot", "faint line"), marked)
        assertEquals(4, text.uncertainRanges(0.5f).first().first)
    }

    @Test
    fun uncorrectedWordsStayMarkedAfterAnEdit() {
        val edited = text.copy(edited = "Now " + text.recognized.replace("thot", "that"))
        val marked = edited.uncertainRanges(0.5f).map { edited.text.substring(it) }
        assertEquals(listOf("the", "faint line").joinToString(" "), marked.joinToString(" "))
    }

    @Test
    fun correctionIsSavedAndCanBeUndone() {
        val store = DocumentStore(folder.root)
        val id = store.withText()
        store.saveEdit(id, "a", "the that")
        assertEquals("the that", store.loadText(id, "a")!!.text)
        assertEquals(text.recognized, store.loadText(id, "a")!!.recognized)
        store.saveEdit(id, "a", text.recognized)
        assertNull(store.loadText(id, "a")!!.edited)
    }

    @Test
    fun searchesNamesAndCorrectedText() {
        val store = DocumentStore(folder.root)
        val id = store.withText("Science")
        assertEquals(listOf(id), store.search("scien").map { it.id })
        assertEquals(listOf(id), store.search("FAINT").map { it.id })
        store.saveEdit(id, "a", "photosynthesis")
        assertEquals(listOf(id), store.search("photo").map { it.id })
        assertTrue(store.search("faint").isEmpty())
    }
}
