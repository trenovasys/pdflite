package com.trendoc.pdflite.util

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateMapOf

class PageBitmapCache(private val maxPages: Int) {

    private val cache = mutableStateMapOf<Int, Bitmap>()
    private val accessOrder = ArrayDeque<Int>()
    private val inFlight = mutableSetOf<Int>()

    val pages: Map<Int, Bitmap> get() = cache

    fun beginRender(index: Int): Boolean {
        if (index in cache) {
            touch(index)
            return false
        }
        return inFlight.add(index)
    }

    fun put(index: Int, bitmap: Bitmap) {
        inFlight -= index
        cache[index] = bitmap
        touch(index)
        while (accessOrder.size > maxPages) {
            cache.remove(accessOrder.removeFirst())
        }
    }

    fun failed(index: Int) {
        inFlight -= index
    }

    fun clear() {
        cache.clear()
        accessOrder.clear()
        inFlight.clear()
    }

    fun recycleAll() {
        val bitmaps = cache.values.toList()
        clear()
        bitmaps.forEach { if (!it.isRecycled) it.recycle() }
    }

    val size: Int get() = cache.size

    private fun touch(index: Int) {
        accessOrder.remove(index)
        accessOrder.addLast(index)
    }

    companion object {
        fun budgetFor(bytesPerPage: Long, floor: Int = 4, cap: Int = 16): Int {
            val budgetBytes = Runtime.getRuntime().maxMemory() / 8
            return (budgetBytes / bytesPerPage.coerceAtLeast(1)).toInt().coerceIn(floor, cap)
        }
    }
}
