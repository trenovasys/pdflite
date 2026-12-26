package com.trendoc.pdflite.ocr

import android.graphics.Bitmap
import com.trendoc.pdflite.documents.PageText

interface OcrEngine {
    suspend fun read(page: Bitmap): PageText
    fun close()
}
