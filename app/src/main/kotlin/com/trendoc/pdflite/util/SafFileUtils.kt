package com.trendoc.pdflite.util

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContracts

object SafFileUtils {

    val openSingleDocument = ActivityResultContracts.OpenDocument()

    val openMultipleDocuments = ActivityResultContracts.OpenMultipleDocuments()

    val createDocument = ActivityResultContracts.CreateDocument("application/pdf")

    val createZipDocument = ActivityResultContracts.CreateDocument("application/zip")

    val openDocumentTree = ActivityResultContracts.OpenDocumentTree()

    fun displayName(context: Context, uri: Uri): String {
        val resolver: ContentResolver = context.contentResolver
        var name: String? = null
        var cursor: Cursor? = null
        try {
            cursor = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            if (cursor != null && cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0) {
                    name = cursor.getString(nameIndex)
                }
            }
        } catch (e: SecurityException) {
        } finally {
            cursor?.close()
        }
        return name ?: uri.lastPathSegment ?: "unknown"
    }

    fun openFileDescriptor(context: Context, uri: Uri): ParcelFileDescriptor? {
        return context.contentResolver.openFileDescriptor(uri, "r")
    }

    fun fileSize(context: Context, uri: Uri): Long {
        val resolver = context.contentResolver
        var size = -1L
        var cursor: Cursor? = null
        try {
            cursor = resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            if (cursor != null && cursor.moveToFirst()) {
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    size = cursor.getLong(sizeIndex)
                }
            }
        } catch (e: SecurityException) {
        } finally {
            cursor?.close()
        }
        return size
    }
}
