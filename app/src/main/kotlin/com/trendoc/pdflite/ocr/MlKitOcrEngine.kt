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
import com.trendoc.pdflite.export.GrayImage
import com.trendoc.pdflite.export.Rule
import com.trendoc.pdflite.ui.scan.Enhancement
import com.trendoc.pdflite.ui.scan.enhancePixels
import com.trendoc.pdflite.export.findTableRules
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt
import kotlin.math.tan
import kotlinx.coroutines.suspendCancellableCoroutine

private const val RULE_WIDTH = 1200
private const val ENHANCED_MAX_SIDE = 2400f

class MlKitOcrEngine : OcrEngine {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    override suspend fun read(page: Bitmap): PageText {
        val longSide = maxOf(page.width, page.height)
        var result = PageText(emptyList())
        // Run every configured scale. A non-empty first pass is not proof that
        // ML Kit found all text: small print and narrow columns can appear only
        // after enlargement. Merge later passes by page geometry so new lines
        // are retained without duplicating text already found.
        for (scale in ocrScales(longSide)) {
            result = mergeReadings(result, readAt(page, scale))
        }
        val detail = detailScale(longSide)
        if (detail != null) result = mergeReadings(result, readAt(page, detail))

        // A contrast-normalized grayscale pass helps with low-contrast paper,
        // uneven lighting and faint print. Keep the original reading as the
        // baseline and only spend the extra OCR pass when it looks incomplete.
        if (needsEnhancedRetry(result)) {
            try {
                val enhanced = enhancedForOcr(page)
                try {
                    result = mergeReadings(result, readAt(enhanced, 1f))
                } finally {
                    enhanced.recycle()
                }
            } catch (_: OutOfMemoryError) {
                // Keep the original OCR result when a large scan cannot be
                // safely copied for the optional enhancement pass.
            }
        }
        return if (result.blocks.isEmpty()) result else result.copy(rules = tableRules(page))
    }

    private fun enhancedForOcr(page: Bitmap): Bitmap {
        val scale = minOf(1f, ENHANCED_MAX_SIDE / maxOf(page.width, page.height))
        val width = (page.width * scale).roundToInt().coerceAtLeast(1)
        val height = (page.height * scale).roundToInt().coerceAtLeast(1)
        val source = if (scale < 1f) Bitmap.createScaledBitmap(page, width, height, true) else page
        val enhanced = try {
            source.copy(Bitmap.Config.ARGB_8888, true)
        } finally {
            if (source !== page) source.recycle()
        }
        val pixels = IntArray(enhanced.width * enhanced.height)
        enhanced.getPixels(pixels, 0, enhanced.width, 0, 0, enhanced.width, enhanced.height)
        enhancePixels(pixels, enhanced.width, enhanced.height, Enhancement(grayscale = true, contrast = true))
        enhanced.setPixels(pixels, 0, enhanced.width, 0, 0, enhanced.width, enhanced.height)
        return enhanced
    }

    private fun tableRules(page: Bitmap): List<Rule> = try {
        val scale = minOf(1f, RULE_WIDTH.toFloat() / page.width)
        val width = (page.width * scale).roundToInt().coerceAtLeast(1)
        val height = (page.height * scale).roundToInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(page, width, height, true)
        val pixels = IntArray(width * height)
        small.getPixels(pixels, 0, width, 0, 0, width, height)
        if (small !== page) small.recycle()
        for (i in pixels.indices) {
            val pixel = pixels[i]
            pixels[i] = ((pixel shr 16 and 0xFF) * 3 + (pixel shr 8 and 0xFF) * 6 + (pixel and 0xFF)) / 10
        }
        findTableRules(GrayImage(pixels, width, height)).map {
            Rule(it.startX / width, it.startY / height, it.endX / width, it.endY / height)
        }
    } catch (e: OutOfMemoryError) {
        emptyList()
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
                            tan(Math.toRadians(line.angle.toDouble())).toFloat() * width / height,
                            line.angle
                        )
                    }
                )
            }
        )
    }

    override fun close() = recognizer.close()
}
