package com.trendoc.pdflite.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.documents.PlacedLine
import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.ui.scan.scanPageSize
import java.io.File
import java.io.OutputStream

enum class PdfStyle { EXACT, CLEAN, TYPED }

data class ExportPage(val image: File, val text: PageText?)

private const val MIN_STRETCH = 0.8f
private const val MAX_STRETCH = 1.2f
private const val ANALYSIS_WIDTH = 1000
private const val RULE_WIDTH = 0.6f
private const val SURE_TEXT = 0.5f
private const val CLEAR_PAGE = 0.75f
private const val MIN_WORD_CONFIDENCE = 0.45f
private const val MAX_SINGLE_LETTER_RATIO = 0.22f
private const val MIN_ALPHA_RATIO = 0.55f
private const val PICTURE_QUALITY = 0.9f
private const val TEXT_DROP = 0.3f
private const val BULLET_GAP = 0.6f
private const val BULLET_SIZE = 0.14f

/**
 * Confidence alone is not enough for photographed textbooks: OCR can assign high
 * confidence to badly segmented words. Reject pages with obvious character-level
 * fragmentation or implausible OCR output so the exporter keeps the source scan.
 */
internal fun readsClearly(text: PageText?): Boolean {
    if (text?.edited != null) return true
    val lines = text?.blocks.orEmpty().flatMap { it.lines }.filter { it.text.isNotBlank() }
    val characters = lines.sumOf { it.text.count(Char::isLetterOrDigit) }
    if (characters < 12) return false
    val confidence = lines.sumOf { (it.confidence * it.text.length).toDouble() } /
        lines.sumOf { it.text.length }.coerceAtLeast(1)
    if (confidence < CLEAR_PAGE) return false

    val words = lines.flatMap { line ->
        line.text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    }
    if (words.isEmpty()) return false
    val singleLetterWords = words.count { it.length == 1 && it[0].isLetter() && it !in setOf("a", "A", "I") }
    if (singleLetterWords.toFloat() / words.size > MAX_SINGLE_LETTER_RATIO) return false

    val alphanumeric = lines.sumOf { line -> line.text.count { it.isLetterOrDigit() } }
    val visible = lines.sumOf { line -> line.text.count { !it.isWhitespace() } }
    if (visible == 0 || alphanumeric.toFloat() / visible < MIN_ALPHA_RATIO) return false

    val weakLines = lines.count { line ->
        line.confidence < MIN_WORD_CONFIDENCE ||
            line.text.trim().split(Regex("\\s+")).count { it.length == 1 && it[0].isLetter() && it !in setOf("a", "A", "I") } >= 3
    }
    return weakLines.toFloat() / lines.size <= 0.2f
}

fun writeCapturePdf(pages: List<ExportPage>, style: PdfStyle, out: OutputStream) {
    PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { document ->
        pages.forEach { source ->
            val image = source.image.inputStream().use { JPEGFactory.createFromStream(document, it) }
            val (width, height) = scanPageSize(image.width, image.height)
            val lines = source.text?.placedLines().orEmpty()
            val typedData = if (style != PdfStyle.EXACT && (style != PdfStyle.TYPED || readsClearly(source.text))) {
                val colors = colorImage(source.image)
                val pictures = findPictures(colors, source.text?.readBoxes().orEmpty())
                Triple(colors, pictures, typePage(lines, colors, pictures))
            } else null
            val drawn = if (style == PdfStyle.TYPED && typedData?.third?.let(::hasSafeTypedLayout) != true) {
                PdfStyle.EXACT
            } else style
            val page = PDPage(PDRectangle(width, height))
            document.addPage(page)
            PDPageContentStream(document, page).use { content ->
                if (drawn == PdfStyle.EXACT) content.drawImage(image, 0f, 0f, width, height)
                if (drawn == PdfStyle.EXACT) {
                    lines.forEach { content.write(it.text, placeLine(it.line, width, height), PDType1Font.HELVETICA, drawn) }
                } else {
                    val data = checkNotNull(typedData)
                    content.writeTyped(lines, data.first, grayOf(data.first), width, height, data.second, data.third)
                    content.drawPictures(document, source.image, data.second, width, height)
                }
            }
        }
        document.save(out)
    }
}

private fun PageText.readBoxes(): List<TextBox> = blocks.flatMap { block ->
    block.lines.filter { it.confidence >= SURE_TEXT }.map { it.box }
}

private fun PDPageContentStream.drawPictures(
    document: PDDocument,
    file: File,
    pictures: List<TextBox>,
    width: Float,
    height: Float
) {
    if (pictures.isEmpty()) return
    val page = checkNotNull(BitmapFactory.decodeFile(file.path))
    pictures.forEach {
        val left = (it.left * page.width).toInt()
        val top = (it.top * page.height).toInt()
        val crop = Bitmap.createBitmap(
            page,
            left,
            top,
            ((it.right * page.width).toInt() - left).coerceIn(1, page.width - left),
            ((it.bottom * page.height).toInt() - top).coerceIn(1, page.height - top)
        )
        val image = JPEGFactory.createFromImage(document, crop, PICTURE_QUALITY)
        drawImage(
            image,
            it.left * width,
            height - it.bottom * height,
            (it.right - it.left) * width,
            (it.bottom - it.top) * height
        )
        if (crop !== page) crop.recycle()
    }
    page.recycle()
}

private fun colorImage(file: File): ColorImage {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val options = BitmapFactory.Options()
    options.inSampleSize = 1
    while (bounds.outWidth / (options.inSampleSize * 2) >= ANALYSIS_WIDTH) options.inSampleSize *= 2
    val bitmap = checkNotNull(BitmapFactory.decodeFile(file.path, options))
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    return ColorImage(pixels, bitmap.width, bitmap.height).also { bitmap.recycle() }
}

private fun grayOf(image: ColorImage) =
    GrayImage(IntArray(image.pixels.size) { image.pixels[it].luma }, image.width, image.height)

private fun PDPageContentStream.fillColor(color: Int) = setNonStrokingColor(color.red, color.green, color.blue)

private fun PDPageContentStream.writeTyped(
    lines: List<PlacedLine>,
    colors: ColorImage,
    image: GrayImage,
    width: Float,
    height: Float,
    pictures: List<TextBox>,
    page: TypedPage = typePage(lines, colors, pictures)
) {
    page.panels.forEach {
        fillColor(it.color)
        addRect(
            it.box.left * width,
            height - it.box.bottom * height,
            (it.box.right - it.box.left) * width,
            (it.box.bottom - it.box.top) * height
        )
        fill()
    }
    setLineWidth(RULE_WIDTH)
    val pageRules = findTableRules(image)
        .filterNot { isEdgeOfDarkArea(image, it) || pictures.any { picture -> isInside(image, it, picture) } }
        .map {
            Rule(
                it.startX / image.width * width,
                height - it.startY / image.height * height,
                it.endX / image.width * width,
                height - it.endY / image.height * height
            )
        }
    pageRules.forEach {
        moveTo(it.startX, it.startY)
        lineTo(it.endX, it.endY)
        stroke()
    }
    lines.filter { isInPicture(it.line.box, pictures) }.forEach {
        write(it.text, placeLine(it.line, width, height), PDType1Font.HELVETICA, PdfStyle.EXACT)
    }

    val bullets = alignedBullets(findBullets(image, page.lines.map { it.placed.line }))
    val weights = page.lines.map { strokeWeight(image, it.placed.line) }
    val usualWeight = weights.filter { it > 0f }.sorted().let { if (it.isEmpty()) 0f else it[(it.size - 1) / 2] }
    page.lines.forEachIndexed { index, line ->
        val bullet = bullets[line.placed.line]
        val bold = line.heading || line.placed.heading || isHeavy(image, line.placed.line, weights[index], usualWeight)
        val font: PDFont = if (bold) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
        var text = line.placed.text
        val size = line.size * height
        val middle = height - line.middle * height
        fillColor(line.ink)
        if (bullet != null) {
            dot(line.left * width - size * BULLET_GAP, middle, size * BULLET_SIZE)
            text = text.trimStart('•', '·', '-', ' ')
        }
        val natural = font.getStringWidth(printable(text, font)) / 1000f * size
        if (natural <= 0f) return@forEachIndexed
        val at = LinePlacement(line.left * width, middle - size * TEXT_DROP, natural, size, 1f, 0f)
        val edges = columnEdges(pageRules, middle).map { it / width }
        val words = if (text == line.placed.line.text) wordLines(line.placed.line, edges) else emptyList()
        if (words.size > 1) {
            words.forEach { word ->
                val fitted = fitInCell(placeLine(word, width, height).copy(size = size), pageRules)
                write(word.text.trim('|', ' '), fitted.at, font, PdfStyle.TYPED, fitted.maxLength)
            }
        } else {
            write(text, at, font, PdfStyle.TYPED, (line.right - line.left) * width)
        }
    }
}

private fun PDPageContentStream.dot(x: Float, y: Float, radius: Float) {
    val handle = radius * 0.552f
    moveTo(x + radius, y)
    curveTo(x + radius, y + handle, x + handle, y + radius, x, y + radius)
    curveTo(x - handle, y + radius, x - radius, y + handle, x - radius, y)
    curveTo(x - radius, y - handle, x - handle, y - radius, x, y - radius)
    curveTo(x + handle, y - radius, x + radius, y - handle, x + radius, y)
    fill()
}

private fun PDPageContentStream.write(
    source: String,
    at: LinePlacement,
    font: PDFont,
    style: PdfStyle,
    maxLength: Float = Float.MAX_VALUE
) {
    val text = printable(source, font)
    if (text.isBlank()) return
    val natural = font.getStringWidth(text) / 1000f * at.size
    if (natural <= 0f || at.size <= 0f) return
    val fit = at.length / natural
    var stretch = if (style == PdfStyle.EXACT) fit else fit.coerceIn(MIN_STRETCH, MAX_STRETCH)
    var size = at.size
    if (style == PdfStyle.TYPED && natural * stretch > maxLength && maxLength > 0f) {
        stretch = maxOf(maxLength / natural, MIN_STRETCH)
        if (natural * stretch > maxLength) size *= maxLength / (natural * stretch)
    }

    beginText()
    setFont(font, size)
    setRenderingMode(if (style == PdfStyle.EXACT) RenderingMode.NEITHER else RenderingMode.FILL)
    setTextMatrix(Matrix(at.cos * stretch, -at.sin * stretch, at.sin, at.cos, at.x, at.y))
    showText(text)
    endText()
}

private fun printable(text: String, font: PDFont): String = text.map { character ->
    try {
        font.encode(character.toString())
        character
    } catch (e: IllegalArgumentException) {
        ' '
    }
}.joinToString("")
