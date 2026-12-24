package com.trendoc.pdflite.nav

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow

object PendingPdfIntent {
    val uri = MutableStateFlow<Uri?>(null)

    fun consume(): Uri? {
        val value = uri.value
        uri.value = null
        return value
    }
}
