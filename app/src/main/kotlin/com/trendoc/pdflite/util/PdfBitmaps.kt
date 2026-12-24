package com.trendoc.pdflite.util

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer

fun renderPageBitmap(
    page: PdfRenderer.Page,
    width: Int,
    height: Int,
    halveMemory: Boolean = false
): Bitmap {
    val rendered = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    rendered.eraseColor(Color.WHITE)
    page.render(rendered, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    if (!halveMemory) return rendered

    val compact = rendered.copy(Bitmap.Config.RGB_565, false) ?: return rendered
    rendered.recycle()
    return compact
}

fun fitPageSize(pageWidthPt: Int, pageHeightPt: Int, maxWidthPx: Int, maxHeightPx: Int): Pair<Int, Int> {
    val w = pageWidthPt.coerceAtLeast(1).toFloat()
    val h = pageHeightPt.coerceAtLeast(1).toFloat()
    val factor = minOf(maxWidthPx / w, maxHeightPx / h)
    return (w * factor).toInt().coerceAtLeast(1) to (h * factor).toInt().coerceAtLeast(1)
}

fun renderPdfRegion(
    context: android.content.Context,
    uri: android.net.Uri,
    pageIndex: Int,
    widthPx: Int,
    heightPx: Int,
    transform: android.graphics.Matrix
): Bitmap? {
    var pfd: android.os.ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    return try {
        pfd = SafFileUtils.openFileDescriptor(context, uri) ?: return null
        renderer = PdfRenderer(pfd)
        if (pageIndex !in 0 until renderer.pageCount) return null
        renderer.openPage(pageIndex).use { page ->
            val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, transform, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    } finally {
        renderer?.close()
        pfd?.close()
    }
}
