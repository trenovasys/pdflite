package com.trendoc.pdflite.ui.scan

import kotlin.math.hypot
import kotlin.math.roundToInt

data class CropPoint(val x: Float, val y: Float)

val defaultCropCorners = listOf(
    CropPoint(0.05f, 0.05f),
    CropPoint(0.95f, 0.05f),
    CropPoint(0.95f, 0.95f),
    CropPoint(0.05f, 0.95f)
)

fun isConvexQuad(corners: List<CropPoint>): Boolean {
    if (corners.size != 4) return false
    return corners.indices.all { i ->
        val a = corners[i]
        val b = corners[(i + 1) % 4]
        val c = corners[(i + 2) % 4]
        (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x) > 0f
    }
}

fun cropOutputSize(corners: List<CropPoint>, imageWidth: Int, imageHeight: Int, maxSide: Int = 3000): Pair<Int, Int> {
    fun distance(a: CropPoint, b: CropPoint) = hypot((a.x - b.x) * imageWidth, (a.y - b.y) * imageHeight)
    val (topLeft, topRight, bottomRight, bottomLeft) = corners
    val width = maxOf(distance(topLeft, topRight), distance(bottomLeft, bottomRight))
    val height = maxOf(distance(topLeft, bottomLeft), distance(topRight, bottomRight))
    val scale = minOf(1f, maxSide / maxOf(width, height, 1f))
    return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
}
