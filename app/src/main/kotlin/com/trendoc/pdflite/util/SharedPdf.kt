package com.trendoc.pdflite.util

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException

private const val AUTHORITY = "com.trendoc.pdflite.fileprovider"
private const val SHARED_DIR = "shared_pdfs"
private const val KEPT_FOR_MILLIS = 24L * 60 * 60 * 1000
private const val LONGEST_NAME = 80
private const val EXTENSION = ".pdf"

fun sharedPdfName(name: String?): String {
    val stem = name.orEmpty()
        .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
        .trim()
        .let { if (it.endsWith(EXTENSION, ignoreCase = true)) it.dropLast(EXTENSION.length) else it }
        .take(LONGEST_NAME)
        .trim('.', ' ')
    return stem.ifEmpty { "document" } + EXTENSION
}

fun copyForSharing(context: Context, source: Uri, name: String?): Uri? = try {
    val folder = File(context.cacheDir, SHARED_DIR).apply { mkdirs() }
    folder.listFiles()?.forEach {
        if (System.currentTimeMillis() - it.lastModified() > KEPT_FOR_MILLIS) it.delete()
    }
    val target = File(folder, sharedPdfName(name))
    context.contentResolver.openInputStream(source)?.use { input ->
        target.outputStream().use { input.copyTo(it) }
        FileProvider.getUriForFile(context, AUTHORITY, target)
    }
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
}
