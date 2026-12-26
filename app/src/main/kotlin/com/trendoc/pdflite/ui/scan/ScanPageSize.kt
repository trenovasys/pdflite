package com.trendoc.pdflite.ui.scan

private const val LONG_SIDE_POINTS = 842f

fun scanPageSize(widthPx: Int, heightPx: Int): Pair<Float, Float> {
    val scale = LONG_SIDE_POINTS / maxOf(widthPx, heightPx, 1)
    return widthPx * scale to heightPx * scale
}
