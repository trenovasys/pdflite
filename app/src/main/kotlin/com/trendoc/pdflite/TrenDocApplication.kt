package com.trendoc.pdflite

import com.trendoc.pdflite.util.TempFiles
import com.trendoc.pdflite.di.AppContainer
import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.trendoc.pdflite.util.CameraCaptureUtils

class TrenDocApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        CameraCaptureUtils.sweepStale(applicationContext)
        TempFiles.sweepStale(applicationContext)

    }
}
