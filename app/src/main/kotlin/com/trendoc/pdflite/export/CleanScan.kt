package com.trendoc.pdflite.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.ui.scan.writeCroppedPage
import java.io.File
import java.io.IOException

private const val FINDING_SIDE = 450
private const val SURE_WORD = 0.7f
private const val SHORTEST_WORD = 3
private const val FAINT_WORD = 0.15f
private const val CLEAN_QUALITY = 90

fun cleanPages(source: File, text: PageText?, folder: File, name: String): List<File> {
    val page = BitmapFactory.decodeFile(source.path) ?: throw IOException("Unreadable page")
    try {
        val outlines = findBookPages(reduced(page), words(text, SURE_WORD), words(text, FAINT_WORD), sureLines(text)).ifEmpty { listOf(null) }
        return outlines.mapIndexed { index, corners ->
            val target = File(folder, "$name-$index.jpg")
            if (corners == null) source.copyTo(target, overwrite = true) else writeCroppedPage(page, corners, 0f, target)
            whitenFile(target)
            target
        }
    } finally {
        page.recycle()
    }
}

private fun sureLines(text: PageText?): List<TextBox> = text?.blocks.orEmpty()
    .flatMap { it.lines }
    .filter { it.confidence >= SURE_WORD }
    .map { it.box }

private fun words(text: PageText?, confidence: Float): List<TextBox> = text?.blocks.orEmpty()
    .flatMap { it.lines }
    .flatMap { it.words }
    .filter { it.confidence >= confidence && it.text.length >= SHORTEST_WORD }
    .mapNotNull { it.box }

private fun reduced(page: Bitmap): ColourImage = shrunk(page.width, page.height, FINDING_SIDE) { top, rows, into ->
    page.getPixels(into, 0, page.width, 0, top, page.width, rows)
}

private fun pixelsOf(bitmap: Bitmap): ColourImage {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    return ColourImage(pixels, bitmap.width, bitmap.height)
}

private fun whitenFile(file: File) {
    val loaded = BitmapFactory.decodeFile(file.path) ?: throw IOException("Unreadable page")
    val image = pixelsOf(loaded)
    loaded.recycle()
    whiten(image)
    val result = Bitmap.createBitmap(image.pixels, image.width, image.height, Bitmap.Config.ARGB_8888)
    try {
        file.outputStream().use { check(result.compress(Bitmap.CompressFormat.JPEG, CLEAN_QUALITY, it)) }
    } finally {
        result.recycle()
    }
}
