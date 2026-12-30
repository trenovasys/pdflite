package com.trendoc.pdflite.export

fun shrunk(width: Int, height: Int, side: Int, read: (top: Int, rows: Int, into: IntArray) -> Unit): ColourImage {
    val scale = minOf(1f, side.toFloat() / maxOf(width, height))
    val outWidth = (width * scale).toInt().coerceAtLeast(1)
    val outHeight = (height * scale).toInt().coerceAtLeast(1)
    val pixels = IntArray(outWidth * outHeight)
    val band = IntArray(width * (height / outHeight + 1))
    for (y in 0 until outHeight) {
        val top = (y.toLong() * height / outHeight).toInt()
        val rows = ((y + 1L) * height / outHeight).toInt() - top
        read(top, rows, band)
        for (x in 0 until outWidth) {
            val left = (x.toLong() * width / outWidth).toInt()
            val right = ((x + 1L) * width / outWidth).toInt()
            var red = 0
            var green = 0
            var blue = 0
            for (row in 0 until rows) {
                for (column in left until right) {
                    val pixel = band[row * width + column]
                    red += pixel shr 16 and 0xFF
                    green += pixel shr 8 and 0xFF
                    blue += pixel and 0xFF
                }
            }
            val count = rows * (right - left)
            pixels[y * outWidth + x] =
                (0xFF shl 24) or (red / count shl 16) or (green / count shl 8) or (blue / count)
        }
    }
    return ColourImage(pixels, outWidth, outHeight)
}
