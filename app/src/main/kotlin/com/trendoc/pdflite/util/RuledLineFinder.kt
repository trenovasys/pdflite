package com.trendoc.pdflite.util

import android.graphics.Bitmap

object RuledLineFinder {

    private const val DARK_LUMINANCE = 150

    private const val MIN_DARK_RATIO = 0.7f

    fun findLineTop(
        bitmap: Bitmap,
        xPx: Float,
        yPx: Float,
        searchAbovePx: Int,
        searchBelowPx: Int,
        sampleHalfWidthPx: Int
    ): Float? {
        if (bitmap.width <= 0 || bitmap.height <= 0) return null

        val left = (xPx - sampleHalfWidthPx).toInt().coerceIn(0, bitmap.width - 1)
        val right = (xPx + sampleHalfWidthPx).toInt().coerceIn(0, bitmap.width - 1)
        val width = right - left + 1
        if (width < 8) return null

        val top = (yPx - searchAbovePx).toInt().coerceIn(0, bitmap.height - 1)
        val bottom = (yPx + searchBelowPx).toInt().coerceIn(0, bitmap.height - 1)
        val height = bottom - top + 1
        if (height < 3) return null

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, left, top, width, height)

        val threshold = (width * MIN_DARK_RATIO).toInt()
        val isRule = BooleanArray(height)
        for (row in 0 until height) {
            var dark = 0
            val base = row * width
            for (col in 0 until width) {
                val p = pixels[base + col]
                if ((p shr 8 and 0xFF) < DARK_LUMINANCE) dark++
            }
            isRule[row] = dark >= threshold
        }

        val tapRow = (yPx.toInt() - top).coerceIn(0, height - 1)
        var bestRow = -1
        var bestDistance = Int.MAX_VALUE
        for (row in tapRow until height) {
            if (!isRule[row]) continue
            bestRow = row
            bestDistance = row - tapRow
            break
        }
        if (bestRow < 0) {
            for (row in tapRow downTo 0) {
                if (!isRule[row]) continue
                bestRow = row
                bestDistance = tapRow - row
                break
            }
        }
        if (bestRow < 0) return null

        var topRow = bestRow
        while (topRow > 0 && isRule[topRow - 1]) topRow--

        return (top + topRow).toFloat()
    }
}
