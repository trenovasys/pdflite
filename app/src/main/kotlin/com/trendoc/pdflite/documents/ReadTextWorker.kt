package com.trendoc.pdflite.documents

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.trendoc.pdflite.di.appContainer
import com.trendoc.pdflite.ocr.MlKitOcrEngine
import com.trendoc.pdflite.ocr.OcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ReadTextWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val documentId = inputData.getString(DOCUMENT) ?: return Result.failure()
        val store = applicationContext.appContainer.documents
        val engine: OcrEngine = MlKitOcrEngine()
        val attempted = mutableSetOf<String>()
        var failed = false
        try {
            withContext(Dispatchers.Default) {
                while (true) {
                    val pages = store.load(documentId)?.pages.orEmpty()
                    val index = pages.indexOfFirst { it.id !in attempted && store.loadText(documentId, it.id) == null }
                    if (index < 0) break
                    val page = pages[index]
                    attempted.add(page.id)
                    setProgress(workDataOf(PAGE to index + 1))
                    val (pageId, text) = readUpright(engine, store, documentId, page)
                    attempted.add(pageId)
                    val stillThere = store.load(documentId)?.pages.orEmpty().any { it.id == pageId }
                    if (stillThere && (text == null || !store.saveText(documentId, pageId, text))) failed = true
                }
            }
        } finally {
            engine.close()
        }
        return Result.success(workDataOf(FAILED to failed))
    }

    companion object {
        const val DOCUMENT = "document"
        const val PAGE = "page"
        const val FAILED = "failed"

        fun workName(documentId: String) = "read-$documentId"
    }
}
