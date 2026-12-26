package com.trendoc.pdflite.ui.scan

import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.File
import java.io.OutputStream

fun writeScanPdf(pages: List<File>, out: OutputStream) {
    PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { document ->
        pages.forEach { file ->
            val image = file.inputStream().use { JPEGFactory.createFromStream(document, it) }
            val (width, height) = scanPageSize(image.width, image.height)
            val page = PDPage(PDRectangle(width, height))
            document.addPage(page)
            PDPageContentStream(document, page).use { it.drawImage(image, 0f, 0f, width, height) }
        }
        document.save(out)
    }
}
