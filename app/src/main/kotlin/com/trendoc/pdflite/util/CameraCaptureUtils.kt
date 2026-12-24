package com.trendoc.pdflite.util

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

object CameraCaptureUtils {

    private const val AUTHORITY = "com.trendoc.pdflite.fileprovider"
    private const val DIR = "camera_captures"
    private const val PREFIX = "capture_"

    private const val STALE_AFTER_MILLIS = 24L * 60 * 60 * 1000

    fun newCaptureUri(context: Context): Uri {
        val file = File(captureDir(context).apply { mkdirs() }, "$PREFIX${UUID.randomUUID()}.jpg")
        return FileProvider.getUriForFile(context, AUTHORITY, file)
    }

    fun deleteIfCapture(context: Context, uri: Uri) {
        captureFile(context, uri)?.delete()
    }

    fun sweepStale(context: Context, now: Long = System.currentTimeMillis()) {
        captureDir(context).listFiles()?.forEach { file ->
            if (now - file.lastModified() > STALE_AFTER_MILLIS) file.delete()
        }
    }

    private fun captureDir(context: Context) = File(context.cacheDir, DIR)

    private fun captureFile(context: Context, uri: Uri): File? {
        if (uri.scheme != "content" || uri.authority != AUTHORITY) return null
        val segments = uri.pathSegments
        if (segments.size != 2 || segments[0] != DIR) return null
        val name = segments[1]
        if (!name.startsWith(PREFIX) || name.contains('/') || name.contains("..")) return null
        return File(captureDir(context), name)
    }
}
