package com.trendoc.pdflite.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.documents.TextBlock
import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import com.trendoc.pdflite.documents.TextWord
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt
import kotlin.math.tan
import kotlinx.coroutines.suspendCancellableCoroutine

class MlKitOcrEngine : OcrEngine {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    override suspend fun read(page: Bitmap): PageText {
        val longSide = maxOf(page.width, page.height)
        var result = PageText(emptyList())
        for (scale in ocrScales(longSide)) {
            result = readAt(page, scale)
            if (result.blocks.isNotEmpty()) break
        }
        val detail = detailScale(longSide) ?: return result
        return mergeReadings(result, readAt(page, detail))
    }

    private suspend fun readAt(page: Bitmap, scale: Float): PageText {
        val scaled = if (scale == 1f) {
            page
        } else {
            Bitmap.createScaledBitmap(page, (page.width * scale).roundToInt(), (page.height * scale).roundToInt(), true)
        }
        try {
            return convert(recognize(scaled), scaled.width.toFloat(), scaled.height.toFloat())
        } finally {
            if (scaled !== page) scaled.recycle()
        }
    }

    private suspend fun recognize(bitmap: Bitmap): Text = suspendCancellableCoroutine { continuation ->
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { continuation.resume(it) }
            .addOnFailureListener { continuation.resumeWithException(it) }
    }

    private fun convert(text: Text, width: Float, height: Float): PageText {
        fun box(rect: Rect?) = if (rect == null) {
            TextBox(0f, 0f, 0f, 0f)
        } else {
            TextBox(rect.left / width, rect.top / height, rect.right / width, rect.bottom / height)
        }
        return PageText(
            text.textBlocks.map { block ->
                TextBlock(
                    block.lines.map { line ->
                        TextLine(
                            line.text,
                            line.confidence,
                            box(line.boundingBox),
                            line.elements.map { TextWord(it.text, it.confidence, it.boundingBox?.let(::box)) },
                            tan(Math.toRadians(line.angle.toDouble())).toFloat() * width / height
                        )
                    }
                )
            }
        )
    }

    override fun close() = recognizer.close()
}
