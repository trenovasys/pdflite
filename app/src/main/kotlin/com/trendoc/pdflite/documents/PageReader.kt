package com.trendoc.pdflite.documents

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.trendoc.pdflite.ocr.OcrEngine
import com.trendoc.pdflite.ocr.turnCorners
import com.trendoc.pdflite.ocr.uprightTurn
import com.trendoc.pdflite.ui.scan.rotateBitmap
import java.io.File
import kotlinx.coroutines.CancellationException

private const val TURNED_QUALITY = 95

data class ReadPage(val pageId: String, val text: PageText?)

suspend fun readUpright(engine: OcrEngine, store: DocumentStore, documentId: String, page: CapturePage): ReadPage {
    val text = readText(engine, store.pageFile(documentId, page.id)) ?: return ReadPage(page.id, null)
    val degrees = uprightTurn(text.blocks.flatMap { it.lines })
    if (degrees == 0 || !store.hasRoom()) return ReadPage(page.id, text)
    val turned = turnPage(store, documentId, page, degrees) ?: return ReadPage(page.id, text)
    return ReadPage(turned.id, readText(engine, store.pageFile(documentId, turned.id)))
}

suspend fun readText(engine: OcrEngine, file: File): PageText? = try {
    BitmapFactory.decodeFile(file.path)?.let { engine.read(it) }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
} catch (e: OutOfMemoryError) {
    null
}

private fun turnPage(store: DocumentStore, documentId: String, page: CapturePage, degrees: Int): CapturePage? {
    val turned = page.copy(id = DocumentStore.newId(), corners = turnCorners(page.corners, degrees))
    val saved = try {
        turnImage(store.originalFile(documentId, page.id), store.originalFile(documentId, turned.id), degrees) &&
            turnImage(store.pageFile(documentId, page.id), store.pageFile(documentId, turned.id), degrees) &&
            store.replacePage(documentId, page.id, turned) != null
    } catch (e: Exception) {
        false
    } catch (e: OutOfMemoryError) {
        false
    }
    if (!saved) store.deletePageFiles(documentId, turned.id)
    return turned.takeIf { saved }
}

private fun turnImage(source: File, target: File, degrees: Int): Boolean {
    val image = BitmapFactory.decodeFile(source.path) ?: return false
    val turned = rotateBitmap(image, degrees)
    return target.outputStream().use { turned.compress(Bitmap.CompressFormat.JPEG, TURNED_QUALITY, it) }
}
