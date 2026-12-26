package com.trendoc.pdflite.documents

import java.io.File
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DocumentStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun store() = DocumentStore(File(folder.root, "documents"))

    private fun page(id: String) = CapturePage(id, fullFrameCorners, 0.25f)

    private fun DocumentStore.withPages(vararg ids: String): CaptureDocument {
        var document = create("Notes", 10L)
        ids.forEach { id ->
            originalFile(document.id, id).writeText("o")
            pageFile(document.id, id).writeText("p")
            document = addPage(document.id, page(id))!!
        }
        return document
    }

    @Test
    fun savedDocumentIsReadBack() {
        val document = store().withPages("a", "b")
        assertEquals(document, store().load(document.id))
    }

    @Test
    fun listsNewestFirst() {
        val store = store()
        store.create("Old", 1L)
        store.create("New", 2L)
        assertEquals(listOf("New", "Old"), store.list().map { it.name })
    }

    @Test
    fun movesPages() {
        val store = store()
        val document = store.withPages("a", "b", "c")
        assertEquals(listOf("b", "c", "a"), store.movePage(document.id, 0, 2)!!.pages.map { it.id })
        assertEquals(listOf("b", "c", "a"), store.movePage(document.id, 0, 9)!!.pages.map { it.id })
    }

    @Test
    fun replacingAPageKeepsItsPositionAndDeletesOldFiles() {
        val store = store()
        val document = store.withPages("a", "b")
        val updated = store.replacePage(document.id, "a", page("c"))!!
        assertEquals(listOf("c", "b"), updated.pages.map { it.id })
        assertFalse(store.originalFile(document.id, "a").exists())
        assertFalse(store.pageFile(document.id, "a").exists())
    }

    @Test
    fun replacingAMissingPageChangesNothing() {
        val store = store()
        val document = store.withPages("a")
        assertNull(store.replacePage(document.id, "missing", page("c")))
        assertEquals(document, store.load(document.id))
    }

    @Test
    fun removingAPageDeletesItsFiles() {
        val store = store()
        val document = store.withPages("a", "b")
        assertEquals(listOf("b"), store.removePage(document.id, "a")!!.pages.map { it.id })
        assertFalse(store.pageFile(document.id, "a").exists())
        assertTrue(store.pageFile(document.id, "b").exists())
    }

    @Test
    fun renameIgnoresBlankNames() {
        val store = store()
        val document = store.create("Notes", 1L)
        assertEquals("Science", store.rename(document.id, "  Science ")!!.name)
        assertEquals("Science", store.rename(document.id, "   ")!!.name)
    }

    @Test
    fun deleteRemovesTheDocument() {
        val store = store()
        val document = store.withPages("a")
        store.delete(document.id)
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun skipsUnreadableDocuments() {
        val store = store()
        store.create("Good", 1L)
        File(folder.root, "documents/broken").mkdirs()
        File(folder.root, "documents/broken/document.json").writeText("{")
        assertEquals(listOf("Good"), store.list().map { it.name })
    }

    @Test
    fun ignoresIdsThatLeaveTheFolder() {
        val outside = File(folder.root, "keep.txt").apply { writeText("x") }
        val store = store()
        store.create("Good", 1L)
        store.delete("..")
        assertTrue(outside.exists())
        assertNull(store.load(".."))
    }

    @Test
    fun namesCaptureWithDateAndTime() {
        assertEquals("Capture 1970-01-01 00:00", defaultCaptureName(0L, TimeZone.getTimeZone("UTC")))
    }
}
