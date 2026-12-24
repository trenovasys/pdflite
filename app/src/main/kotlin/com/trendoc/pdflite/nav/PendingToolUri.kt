package com.trendoc.pdflite.nav

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow

object PendingSplitUri {
    val uri = MutableStateFlow<Uri?>(null)

    fun consume(): Uri? {
        val value = uri.value
        uri.value = null
        return value
    }
}

object PendingCompressUri {
    val uri = MutableStateFlow<Uri?>(null)

    fun consume(): Uri? {
        val value = uri.value
        uri.value = null
        return value
    }
}

object PendingFillFormsUri {
    val uri = MutableStateFlow<Uri?>(null)

    fun consume(): Uri? {
        val value = uri.value
        uri.value = null
        return value
    }
}

object PendingAddTextUri {
    val uri = MutableStateFlow<Uri?>(null)

    fun consume(): Uri? {
        val value = uri.value
        uri.value = null
        return value
    }
}
