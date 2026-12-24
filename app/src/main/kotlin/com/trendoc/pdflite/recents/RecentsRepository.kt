package com.trendoc.pdflite.recents

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.recentsDataStore by preferencesDataStore(name = "recents_preferences")

data class RecentEntry(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val pageCount: Int,
    val timestampMillis: Long,
    val sourceLabel: String
)

class RecentsRepository(private val context: Context) {
    private val key = stringPreferencesKey("recents_json")

    val recents: Flow<List<RecentEntry>> = context.recentsDataStore.data.map { prefs ->
        parse(prefs[key])
    }

    suspend fun record(
        uri: Uri,
        displayName: String,
        sizeBytes: Long,
        pageCount: Int,
        sourceLabel: String
    ) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
        }
        context.recentsDataStore.edit { prefs ->
            val entry = StoredRecent(
                uri.toString(), displayName, sizeBytes, pageCount, System.currentTimeMillis(), sourceLabel
            )
            prefs[key] = RecentsCodec.encode(RecentsCodec.upsert(RecentsCodec.decode(prefs[key]), entry))
        }
    }

    suspend fun remove(uri: Uri) {
        context.recentsDataStore.edit { prefs ->
            val current = RecentsCodec.decode(prefs[key]).filterNot { it.uri == uri.toString() }
            prefs[key] = RecentsCodec.encode(current)
        }
    }

    suspend fun clear() {
        context.recentsDataStore.edit { prefs -> prefs[key] = "[]" }
    }

    private fun parse(raw: String?): List<RecentEntry> =
        RecentsCodec.decode(raw).map {
            RecentEntry(Uri.parse(it.uri), it.displayName, it.sizeBytes, it.pageCount, it.timestampMillis, it.sourceLabel)
        }
}
