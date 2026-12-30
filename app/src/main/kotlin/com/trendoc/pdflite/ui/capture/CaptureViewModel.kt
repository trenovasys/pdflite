package com.trendoc.pdflite.ui.capture

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.trendoc.pdflite.R
import com.trendoc.pdflite.di.appContainer
import com.trendoc.pdflite.documents.CaptureDocument
import com.trendoc.pdflite.documents.CapturePage
import com.trendoc.pdflite.documents.DocumentStore
import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.documents.ReadTextWorker
import com.trendoc.pdflite.documents.readText
import com.trendoc.pdflite.documents.readUpright
import com.trendoc.pdflite.documents.defaultCaptureName
import com.trendoc.pdflite.documents.fullFrameCorners
import com.trendoc.pdflite.export.ExportPage
import com.trendoc.pdflite.export.PdfStyle
import com.trendoc.pdflite.export.cleanPages
import com.trendoc.pdflite.export.writeCapturePdf
import com.trendoc.pdflite.ocr.MlKitOcrEngine
import com.trendoc.pdflite.ocr.OcrEngine
import com.trendoc.pdflite.ui.scan.CropPoint
import com.trendoc.pdflite.ui.scan.Enhancement
import com.trendoc.pdflite.ui.scan.decodePhoto
import com.trendoc.pdflite.ui.scan.defaultCropCorners
import com.trendoc.pdflite.ui.scan.detectPageCorners
import com.trendoc.pdflite.ui.scan.rotateBitmap
import com.trendoc.pdflite.ui.scan.writeCroppedPage
import com.trendoc.pdflite.util.CameraCaptureUtils
import com.trendoc.pdflite.util.SafFileUtils
import com.trendoc.pdflite.util.fitPageSize
import com.trendoc.pdflite.util.renderPageBitmap
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DOCUMENT_KEY = "documentId"
private const val TARGET_KEY = "targetPageId"
private const val KEY_PDF_STYLE = "pdfStyle"
private const val ORIGINAL_QUALITY = 95
private const val IMPORT_SIDE = 2500

data class CaptureUiState(
    val documents: List<CaptureDocument> = emptyList(),
    val current: CaptureDocument? = null,
    val texts: Map<String, PageText> = emptyMap(),
    val readingPage: Int? = null,
    val readFailed: Boolean = false,
    val libraryQuery: String = "",
    val searchResults: List<CaptureDocument>? = null,
    val cropImage: Bitmap? = null,
    val cropCorners: List<CropPoint> = defaultCropCorners,
    val cropBrightness: Float? = null,
    val cropDetected: List<CropPoint>? = null,
    val cropEnhancement: Enhancement = Enhancement(),
    val importing: Pair<Int, Int>? = null,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val savedPdfUri: Uri? = null,
    val savedPdfName: String = ""
)

class CaptureViewModel(
    application: Application,
    private val savedState: SavedStateHandle
) : AndroidViewModel(application) {

    private val store: DocumentStore = application.appContainer.documents
    private val ocrLazy: Lazy<OcrEngine> = lazy { MlKitOcrEngine() }
    private var readingJob: Job? = null
    private var searchJob: Job? = null
    private var importJob: Job? = null
    private var watchJob: Job? = null
    private var watchedId: String? = null
    private val work = WorkManager.getInstance(application)

    private val _uiState = MutableStateFlow(CaptureUiState())
    val uiState: StateFlow<CaptureUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    private val documentId: String? get() = savedState[DOCUMENT_KEY]

    private fun refresh() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val current = documentId?.let(store::load)
                val texts = current?.pages.orEmpty().mapNotNull { page ->
                    store.loadText(current!!.id, page.id)?.let { page.id to it }
                }.toMap()
                Triple(store.list().filter { it.pages.isNotEmpty() || it.id == documentId }, current, texts)
            }
            val (documents, current, texts) = loaded
            _uiState.update { it.copy(documents = documents, current = current, texts = texts) }
            watchReading(current?.id)
            search(_uiState.value.libraryQuery)
        }
    }

    fun search(query: String) {
        searchJob?.cancel()
        _uiState.update { it.copy(libraryQuery = query) }
        if (query.isBlank()) {
            _uiState.update { it.copy(searchResults = null) }
            return
        }
        searchJob = viewModelScope.launch {
            val results = withContext(Dispatchers.IO) { store.search(query) }
            _uiState.update { it.copy(searchResults = results) }
        }
    }

    fun saveEdit(pageId: String, edited: String) {
        val id = documentId ?: return
        val previous = _uiState.value.texts[pageId] ?: return
        _uiState.update {
            it.copy(texts = it.texts + (pageId to previous.copy(edited = edited.takeIf { new -> new != previous.recognized })))
        }
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { store.saveEdit(id, pageId, edited) }
            if (!saved) showError(R.string.capture_save_failed)
        }
    }

    fun readText() {
        val document = _uiState.value.current ?: return
        if (readingJob?.isActive == true) return
        if (!store.hasRoom()) {
            showError(R.string.capture_no_space)
            return
        }
        _uiState.update { it.copy(errorMessage = null, readFailed = false) }
        val request = OneTimeWorkRequestBuilder<ReadTextWorker>()
            .setInputData(workDataOf(ReadTextWorker.DOCUMENT to document.id))
            .build()
        work.enqueueUniqueWork(ReadTextWorker.workName(document.id), ExistingWorkPolicy.KEEP, request)
    }

    private fun watchReading(id: String?) {
        if (id == watchedId) return
        watchJob?.cancel()
        watchedId = id
        if (id == null) return
        watchJob = viewModelScope.launch {
            var running = false
            work.getWorkInfosForUniqueWorkFlow(ReadTextWorker.workName(id)).collect { infos ->
                val info = infos.lastOrNull() ?: return@collect
                if (!info.state.isFinished) {
                    running = true
                    val page = info.progress.getInt(ReadTextWorker.PAGE, 1)
                    _uiState.update { it.copy(readingPage = page) }
                    loadTexts(id)
                } else if (running) {
                    running = false
                    loadTexts(id)
                    val failed = info.state == WorkInfo.State.FAILED ||
                        info.outputData.getBoolean(ReadTextWorker.FAILED, false)
                    _uiState.update { it.copy(readingPage = null, readFailed = failed) }
                }
            }
        }
    }

    private suspend fun loadTexts(id: String) {
        val (document, texts) = withContext(Dispatchers.IO) {
            val document = store.load(id)
            document to document?.pages.orEmpty().mapNotNull { page -> store.loadText(id, page.id)?.let { page.id to it } }.toMap()
        }
        _uiState.update { if (it.current?.id == id && document != null) it.copy(current = document, texts = texts) else it }
    }

    private suspend fun readPages(document: CaptureDocument): Boolean {
        var complete = true
        try {
            document.pages.forEachIndexed { index, page ->
                if (page.id in _uiState.value.texts) return@forEachIndexed
                _uiState.update { it.copy(readingPage = index + 1) }
                val (pageId, text) = withContext(Dispatchers.Default) {
                    readUpright(ocrLazy.value, store, document.id, page)
                }
                if (pageId != page.id) {
                    val turned = withContext(Dispatchers.IO) { store.load(document.id) }
                    _uiState.update { if (it.current?.id == document.id) it.copy(current = turned) else it }
                }
                if (text == null) {
                    complete = false
                } else if (withContext(Dispatchers.IO) { store.saveText(document.id, pageId, text) }) {
                    _uiState.update { it.copy(texts = it.texts + (pageId to text)) }
                }
            }
        } finally {
            _uiState.update { it.copy(readingPage = null) }
        }
        return complete
    }

    fun onPdfStyleChosen(style: PdfStyle) {
        savedState[KEY_PDF_STYLE] = style.name
    }

    fun exportPdf(destination: Uri?) {
        if (destination == null) return
        val document = _uiState.value.current
        if (document == null || readingJob?.isActive == true) {
            discard(destination)
            return
        }
        val style = savedState.get<String>(KEY_PDF_STYLE)?.let { PdfStyle.valueOf(it) } ?: PdfStyle.EXACT
        _uiState.update { it.copy(errorMessage = null, readFailed = false) }
        readingJob = viewModelScope.launch {
            var saved = false
            try {
                var complete = readPages(document)
                val latest = withContext(Dispatchers.IO) { store.load(document.id) } ?: document
                if (style == PdfStyle.TYPED) complete = complete && addWordPositions(latest)
                if (!complete && style == PdfStyle.TYPED) {
                    _uiState.update { it.copy(readFailed = true) }
                    return@launch
                }
                _uiState.update { it.copy(isBusy = true) }
                val texts = _uiState.value.texts
                var pages = latest.pages.map { ExportPage(store.pageFile(latest.id, it.id), texts[it.id]) }
                if (style != PdfStyle.EXACT) {
                    val cleaned = cleanScan(pages, cleanFolder, style == PdfStyle.TYPED)
                    if (cleaned == null) {
                        showError(R.string.capture_pdf_failed)
                        return@launch
                    }
                    pages = cleaned
                }
                val layout = if (style == PdfStyle.TYPED) PdfStyle.TYPED else PdfStyle.EXACT
                saved = withContext(Dispatchers.IO) { writePdf(pages, layout, destination) }
                if (saved) onPdfSaved(destination, pages.size) else showError(R.string.capture_pdf_failed)
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { cleanFolder.deleteRecursively() }
                _uiState.update { it.copy(readingPage = null) }
                _uiState.update { it.copy(isBusy = false) }
                if (!saved) discard(destination)
            }
        }
    }

    private val cleanFolder get() = File(getApplication<Application>().cacheDir, "clean_scan")

    private suspend fun cleanScan(pages: List<ExportPage>, folder: File, typed: Boolean): List<ExportPage>? {
        withContext(Dispatchers.IO) {
            folder.deleteRecursively()
            folder.mkdirs()
        }
        val cleaned = mutableListOf<ExportPage>()
        pages.forEachIndexed { index, page ->
            _uiState.update { it.copy(readingPage = index + 1) }
            if (typed && page.text?.edited != null) {
                cleaned.add(page)
                return@forEachIndexed
            }
            val files = try {
                withContext(Dispatchers.Default) { cleanPages(page.image, page.text, folder, "page$index") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return null
            } catch (e: OutOfMemoryError) {
                return null
            }
            files.forEach {
                val text = recognize(it)
                if (typed && text == null) return null
                cleaned.add(ExportPage(it, text))
            }
        }
        _uiState.update { it.copy(readingPage = null) }
        return cleaned
    }

    private suspend fun addWordPositions(document: CaptureDocument): Boolean {
        var complete = true
        try {
            document.pages.forEachIndexed { index, page ->
                val current = _uiState.value.texts[page.id] ?: return@forEachIndexed
                val words = current.blocks.flatMap { it.lines }.flatMap { it.words }
                if (current.blocks.isEmpty() || (words.isNotEmpty() && words.all { it.box != null })) return@forEachIndexed
                _uiState.update { it.copy(readingPage = index + 1) }
                val text = recognize(store.pageFile(document.id, page.id))?.copy(edited = current.edited)
                if (text == null) {
                    complete = false
                } else if (withContext(Dispatchers.IO) { store.saveText(document.id, page.id, text) }) {
                    _uiState.update { it.copy(texts = it.texts + (page.id to text)) }
                }
            }
        } finally {
            _uiState.update { it.copy(readingPage = null) }
        }
        return complete
    }

    fun onPdfShown() {
        _uiState.update { it.copy(savedPdfUri = null) }
    }

    private fun writePdf(pages: List<ExportPage>, style: PdfStyle, destination: Uri): Boolean = try {
        getApplication<Application>().contentResolver.openOutputStream(destination)!!.use {
            writeCapturePdf(pages, style, it)
        }
        true
    } catch (e: Exception) {
        false
    } catch (e: OutOfMemoryError) {
        false
    }

    private suspend fun onPdfSaved(destination: Uri, pageCount: Int) {
        val context = getApplication<Application>()
        val name = SafFileUtils.displayName(context, destination)
        _uiState.update { it.copy(savedPdfUri = destination, savedPdfName = name) }
        context.appContainer.recents.record(
            uri = destination,
            displayName = name,
            sizeBytes = SafFileUtils.fileSize(context, destination),
            pageCount = pageCount,
            sourceLabel = "Capture"
        )
    }

    private fun discard(destination: Uri) {
        try {
            DocumentsContract.deleteDocument(getApplication<Application>().contentResolver, destination)
        } catch (e: Exception) {
        }
    }

    fun cancelReading() {
        readingJob?.cancel()
        documentId?.let { work.cancelUniqueWork(ReadTextWorker.workName(it)) }
        _uiState.update { it.copy(readingPage = null) }
    }

    private fun leaveDocument() {
        readingJob?.cancel()
        watchReading(null)
        _uiState.update { it.copy(readingPage = null, readFailed = false) }
    }

    private suspend fun recognize(file: File): PageText? =
        withContext(Dispatchers.Default) { readText(ocrLazy.value, file) }

    override fun onCleared() {
        super.onCleared()
        if (ocrLazy.isInitialized()) ocrLazy.value.close()
    }

    fun originalFile(pageId: String) = store.originalFile(documentId.orEmpty(), pageId)

    fun pageFile(documentId: String, pageId: String) = store.pageFile(documentId, pageId)

    fun cancelImport() {
        importJob?.cancel()
    }

    fun onPdfPicked(source: Uri?) {
        if (source == null || _uiState.value.isBusy || importJob?.isActive == true) return
        if (!store.hasRoom()) {
            showError(R.string.capture_no_space)
            return
        }
        _uiState.update { it.copy(isBusy = true, errorMessage = null) }
        importJob = viewModelScope.launch {
            var imported = false
            try {
                imported = importPdf(source)
                if (!imported) showError(R.string.capture_import_pdf_failed)
            } finally {
                _uiState.update { it.copy(isBusy = false, importing = null) }
                refresh()
            }
        }
    }

    private suspend fun importPdf(source: Uri): Boolean {
        var openId = documentId
        return try {
            val descriptor = withContext(Dispatchers.IO) {
                SafFileUtils.openFileDescriptor(getApplication(), source)
            } ?: return false
            descriptor.use {
                PdfRenderer(descriptor).use { renderer ->
                    for (index in 0 until renderer.pageCount) {
                        if (!store.hasRoom()) {
                            showError(R.string.capture_no_space)
                            break
                        }
                        _uiState.update { it.copy(importing = index + 1 to renderer.pageCount) }
                        val saved = withContext(Dispatchers.IO) {
                            val image = renderer.openPage(index).use { page ->
                                val (width, height) = fitPageSize(page.width, page.height, IMPORT_SIDE, IMPORT_SIDE)
                                renderPageBitmap(page, width, height)
                            }
                            savePage(openId, image, fullFrameCorners, 0f, null)
                                .also { id -> if (id != null) openId = id }
                                .also { image.recycle() }
                        }
                        if (saved == null) return false
                        savedState[DOCUMENT_KEY] = saved
                        refresh()
                    }
                    renderer.pageCount > 0
                }
            }
        } catch (e: CancellationException) {
            savedState[DOCUMENT_KEY] = openId
            throw e
        } catch (e: Exception) {
            false
        } catch (e: OutOfMemoryError) {
            false
        }
    }

    fun openDocument(id: String) {
        cancelImport()
        leaveDocument()
        savedState[DOCUMENT_KEY] = id
        _uiState.update { it.copy(errorMessage = null) }
        refresh()
    }

    fun closeDocument() {
        cancelImport()
        leaveDocument()
        savedState[DOCUMENT_KEY] = null
        _uiState.update { it.copy(current = null, texts = emptyMap(), errorMessage = null) }
        refresh()
    }

    fun onCaptureRequested(replacePageId: String?) {
        savedState[TARGET_KEY] = replacePageId
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun onCameraDenied() {
        showError(R.string.scan_camera_denied)
    }

    fun onPhotoTaken(photo: Uri) {
        _uiState.update { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            val context = getApplication<Application>()
            val image = withContext(Dispatchers.IO) {
                try {
                    decode(photo)
                } finally {
                    CameraCaptureUtils.deleteIfCapture(context, photo)
                }
            }
            val detected = image?.let { detect(it) }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    cropImage = image,
                    cropCorners = detected ?: defaultCropCorners,
                    cropDetected = detected,
                    cropBrightness = null,
                    cropEnhancement = Enhancement()
                )
            }
            if (image == null) showError(R.string.scan_photo_failed)
        }
    }

    fun onImagesPicked(images: List<Uri>) {
        if (images.isEmpty() || _uiState.value.isBusy) return
        if (!store.hasRoom()) {
            showError(R.string.capture_no_space)
            return
        }
        _uiState.update { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            var failed = 0
            images.forEach { uri ->
                val openId = documentId
                val saved = withContext(Dispatchers.IO) {
                    val image = decode(uri) ?: return@withContext null
                    savePage(openId, image, fullFrameCorners, 0f, null).also { image.recycle() }
                }
                if (saved == null) failed++ else savedState[DOCUMENT_KEY] = saved
                refresh()
            }
            _uiState.update { it.copy(isBusy = false) }
            if (failed > 0) showError(R.string.capture_import_failed)
        }
    }

    fun onAdjust(page: CapturePage) {
        val id = documentId ?: return
        savedState[TARGET_KEY] = page.id
        _uiState.update { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            val image = withContext(Dispatchers.IO) { decode(Uri.fromFile(store.originalFile(id, page.id))) }
            val detected = image?.let { detect(it) }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    cropImage = image,
                    cropCorners = page.corners,
                    cropDetected = detected,
                    cropBrightness = page.brightness,
                    cropEnhancement = page.enhancement
                )
            }
            if (image == null) showError(R.string.scan_photo_failed)
        }
    }

    fun onCropRotate() {
        val image = _uiState.value.cropImage ?: return
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val rotated = withContext(Dispatchers.Default) { rotateBitmap(image, 90) }
            val detected = detect(rotated)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    cropImage = rotated,
                    cropCorners = detected ?: defaultCropCorners,
                    cropDetected = detected
                )
            }
        }
    }

    fun onEnhancement(enhancement: Enhancement) {
        _uiState.update { it.copy(cropEnhancement = enhancement) }
    }

    private suspend fun detect(image: Bitmap): List<CropPoint>? = withContext(Dispatchers.Default) {
        try {
            detectPageCorners(image)
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    fun onCropCancelled() {
        savedState[TARGET_KEY] = null
        _uiState.update { it.copy(cropImage = null) }
    }

    fun onCropConfirmed(corners: List<CropPoint>, brightness: Float) {
        val image = _uiState.value.cropImage ?: return
        if (_uiState.value.isBusy) return
        if (!store.hasRoom()) {
            showError(R.string.capture_no_space)
            return
        }
        val target: String? = savedState[TARGET_KEY]
        val enhancement = _uiState.value.cropEnhancement
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val openId = documentId
            val saved = withContext(Dispatchers.IO) { savePage(openId, image, corners, brightness, target, enhancement) }
            if (saved != null) savedState[DOCUMENT_KEY] = saved
            savedState[TARGET_KEY] = null
            _uiState.update { it.copy(isBusy = false, cropImage = null) }
            refresh()
            if (saved == null) showError(R.string.scan_photo_failed)
        }
    }

    fun rename(name: String) {
        change { store.rename(it, name) }
    }

    fun removePage(pageId: String) {
        change { store.removePage(it, pageId) }
    }

    fun movePage(from: Int, to: Int) {
        val id = documentId ?: return
        val updated = store.movePage(id, from, to) ?: return
        _uiState.update { it.copy(current = updated) }
    }

    fun deleteDocument() {
        cancelImport()
        cancelReading()
        watchReading(null)
        val id = documentId ?: return
        savedState[DOCUMENT_KEY] = null
        _uiState.update { it.copy(current = null) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.delete(id) }
            refresh()
        }
    }

    private fun change(action: (String) -> CaptureDocument?) {
        val id = documentId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { action(id) }
            refresh()
        }
    }

    private fun showError(message: Int) {
        _uiState.update { it.copy(errorMessage = getApplication<Application>().getString(message)) }
    }

    private fun decode(uri: Uri): Bitmap? = try {
        decodePhoto(getApplication(), uri)
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    private fun savePage(
        openId: String?,
        image: Bitmap,
        corners: List<CropPoint>,
        brightness: Float,
        replacing: String?,
        enhancement: Enhancement = Enhancement()
    ): String? {
        val existing = openId?.let(store::load)
        val now = System.currentTimeMillis()
        val document = existing ?: store.create(defaultCaptureName(now), now)
        val pageId = DocumentStore.newId()
        val original = store.originalFile(document.id, pageId)
        val saved = try {
            original.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, ORIGINAL_QUALITY, it)) }
            writeCroppedPage(image, corners, brightness, store.pageFile(document.id, pageId), enhancement)
            val page = CapturePage(pageId, corners, brightness, enhancement)
            val updated = if (replacing == null) {
                store.addPage(document.id, page)
            } else {
                store.replacePage(document.id, replacing, page)
            }
            updated != null
        } catch (e: Exception) {
            false
        } catch (e: OutOfMemoryError) {
            false
        }
        if (!saved) {
            store.deletePageFiles(document.id, pageId)
            if (existing == null) store.delete(document.id)
        }
        return document.id.takeIf { saved }
    }
}
