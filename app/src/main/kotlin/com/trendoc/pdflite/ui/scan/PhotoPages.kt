package com.trendoc.pdflite.ui.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File

private const val MAX_PHOTO_SIDE = 3200
private const val JPEG_QUALITY = 95
private const val PREVIEW_SIDE = 900
private const val DETECT_SIDE = 400

fun decodePhoto(context: Context, uri: Uri): Bitmap? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val longSide = maxOf(bounds.outWidth, bounds.outHeight)
    if (longSide <= 0) return null
    val options = BitmapFactory.Options()
    if (longSide > MAX_PHOTO_SIDE) {
        options.inScaled = true
        options.inDensity = longSide
        options.inTargetDensity = MAX_PHOTO_SIDE
    }
    val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    bitmap.density = Bitmap.DENSITY_NONE
    val degrees = resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
    return rotateBitmap(bitmap, degrees)
}

fun rotateBitmap(bitmap: Bitmap, degrees: Int): Bitmap {
    if (degrees == 0) return bitmap
    val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}

fun detectPageCorners(source: Bitmap): List<CropPoint>? {
    val scale = minOf(1f, DETECT_SIDE.toFloat() / maxOf(source.width, source.height))
    val width = (source.width * scale).toInt().coerceAtLeast(1)
    val height = (source.height * scale).toInt().coerceAtLeast(1)
    val small = Bitmap.createScaledBitmap(source, width, height, true)
    val pixels = IntArray(width * height)
    small.getPixels(pixels, 0, width, 0, 0, width, height)
    if (small !== source) small.recycle()
    val chroma = IntArray(pixels.size)
    for (i in pixels.indices) {
        val color = pixels[i]
        val red = color shr 16 and 0xFF
        val green = color shr 8 and 0xFF
        val blue = color and 0xFF
        chroma[i] = maxOf(red, green, blue) - minOf(red, green, blue)
        pixels[i] = (red * 299 + green * 587 + blue * 114) / 1000
    }
    return findPageCorners(pixels, width, height, chroma)
}

fun writeCroppedPage(
    source: Bitmap,
    corners: List<CropPoint>,
    brightness: Float,
    target: File,
    enhancement: Enhancement = Enhancement()
) {
    val (width, height) = cropOutputSize(corners, source.width, source.height)
    val from = corners.flatMap { listOf(it.x * source.width, it.y * source.height) }.toFloatArray()
    val to = floatArrayOf(0f, 0f, width.toFloat(), 0f, width.toFloat(), height.toFloat(), 0f, height.toFloat())
    val matrix = Matrix()
    check(matrix.setPolyToPoly(from, 0, to, 0, 4))
    val page = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
        Canvas(page).drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        if (brightness > 0f) brighten(page, brightness)
        enhanceRows(
            page.width,
            page.height,
            enhancement,
            { y, row -> page.getPixels(row, 0, page.width, 0, y, page.width, 1) },
            { y, row -> page.setPixels(row, 0, page.width, 0, y, page.width, 1) }
        )
        target.outputStream().use { check(page.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)) }
    } finally {
        page.recycle()
    }
}

private fun brighten(bitmap: Bitmap, level: Float) {
    val table = brightnessTable(level)
    val row = IntArray(bitmap.width)
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
        applyBrightness(row, table)
        bitmap.setPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
    }
}

class CropPreview(source: Bitmap) {
    private val width: Int
    private val height: Int
    private val pixels: IntArray

    init {
        val scale = minOf(1f, PREVIEW_SIDE.toFloat() / maxOf(source.width, source.height))
        width = (source.width * scale).toInt().coerceAtLeast(1)
        height = (source.height * scale).toInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(source, width, height, true)
        pixels = IntArray(width * height)
        small.getPixels(pixels, 0, width, 0, 0, width, height)
    }

    val suggestedLevel: Float = suggestedBrightness(pixels)

    fun render(level: Float, enhancement: Enhancement = Enhancement()): Bitmap {
        val adjusted = pixels.copyOf()
        applyBrightness(adjusted, brightnessTable(level))
        enhancePixels(adjusted, width, height, enhancement)
        return Bitmap.createBitmap(adjusted, width, height, Bitmap.Config.ARGB_8888)
    }
}
