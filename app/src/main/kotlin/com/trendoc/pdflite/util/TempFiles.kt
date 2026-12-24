package com.trendoc.pdflite.util

import android.content.Context
import java.io.File

object TempFiles {

    private val PREFIXES = listOf("compress_", "merge_", "split_", "images_", "filled_", "stamped_")
    private const val STALE_AFTER_MILLIS = 24L * 60 * 60 * 1000

    fun sweepStale(context: Context, now: Long = System.currentTimeMillis()) {
        context.cacheDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".pdf") && PREFIXES.any(file.name::startsWith) &&
                now - file.lastModified() > STALE_AFTER_MILLIS
            ) {
                file.delete()
            }
        }
    }

    fun discard(file: File?) {
        file?.delete()
    }
}
