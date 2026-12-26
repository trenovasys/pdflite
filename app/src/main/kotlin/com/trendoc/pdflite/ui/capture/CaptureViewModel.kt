package com.trendoc.pdflite.ui.capture

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.trendoc.pdflite.R
import com.trendoc.pdflite.di.appContainer
import com.trendoc.pdflite.documents.CaptureDocument
import com.trendoc.pdflite.documents.CapturePage
import com.trendoc.pdflite.documents.DocumentStore
import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.documents.defaultCaptureName
import com.trendoc.pdflite.documents.fullFrameCorners
import com.trendoc.pdflite.export.ExportPage
import com.trendoc.pdflite.export.PdfStyle
import com.trendoc.pdflite.export.writeCapturePdf
import com.trendoc.pdflite.ocr.MlKitOcrEngine
import com.trendoc.pdflite.ocr.OcrEngine
import com.trendoc.pdflite.ui.scan.CropPoint
import com.trendoc.pdflite.ui.scan.decodePhoto
import com.trendoc.pdflite.ui.scan.defaultCropCorners
import com.trendoc.pdflite.ui.scan.rotateBitmap
import com.trendoc.pdflite.ui.scan.writeCroppedPage
import com.trendoc.pdflite.util.CameraCaptureUtils
import com.trendoc.pdflite.util.SafFileUtils
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
        _uiState.update { it.copy(errorMessage = null, readFailed = false) }
        readingJob = viewModelScope.launch {
            val failed = !readPages(document)
            _uiState.update { it.copy(readFailed = failed) }
        }
    }

    private suspend fun readPages(document: CaptureDocument): Boolean {
        var complete = true
        try {
            document.pages.forEachIndexed { index, page ->
                if (page.id in _uiState.value.texts) return@forEachIndexed
                _uiState.update { it.copy(readingPage = index + 1) }
                val text = recognize(store.pageFile(document.id, page.id))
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
                val complete = readPages(document) && (style != PdfStyle.TYPED || addWordPositions(document))
                if (!complete && style == PdfStyle.TYPED) {
                    _uiState.update { it.copy(readFailed = true) }
                    return@launch
                }
                _uiState.update { it.copy(isBusy = true) }
                val texts = _uiState.value.texts
                val pages = document.pages.map { ExportPage(store.pageFile(document.id, it.id), texts[it.id]) }
                saved = withContext(Dispatchers.IO) { writePdf(pages, style, destination) }
                if (saved) onPdfSaved(destination, pages.size) else showError(R.string.capture_pdf_failed)
            } finally {
                _uiState.update { it.copy(isBusy = false) }
                if (!saved) discard(destination)
            }
        }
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
    }

    private suspend fun recognize(file: File): PageText? = try {
        withContext(Dispatchers.Default) {
            BitmapFactory.decodeFile(file.path)?.let { bitmap -> ocrLazy.value.read(bitmap) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    override fun onCleared() {
        super.onCleared()
        if (ocrLazy.isInitialized()) ocrLazy.value.close()
    }

    fun originalFile(pageId: String) = store.originalFile(documentId.orEmpty(), pageId)

    fun pageFile(documentId: String, pageId: String) = store.pageFile(documentId, pageId)

    fun openDocument(id: String) {
        cancelReading()
        savedState[DOCUMENT_KEY] = id
        _uiState.update { it.copy(errorMessage = null) }
        refresh()
    }

    fun closeDocument() {
        cancelReading()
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
            _uiState.update {
                it.copy(isBusy = false, cropImage = image, cropCorners = defaultCropCorners, cropBrightness = null)
            }
            if (image == null) showError(R.string.scan_photo_failed)
        }
    }

    fun onImagesPicked(images: List<Uri>) {
        if (images.isEmpty() || _uiState.value.isBusy) return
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
            _uiState.update {
                it.copy(isBusy = false, cropImage = image, cropCorners = page.corners, cropBrightness = page.brightness)
            }
            if (image == null) showError(R.string.scan_photo_failed)
        }
    }

    fun onCropRotate() {
        val image = _uiState.value.cropImage ?: return
        _uiState.update { it.copy(cropImage = rotateBitmap(image, 90), cropCorners = defaultCropCorners) }
    }

    fun onCropCancelled() {
        savedState[TARGET_KEY] = null
        _uiState.update { it.copy(cropImage = null) }
    }

    fun onCropConfirmed(corners: List<CropPoint>, brightness: Float) {
        val image = _uiState.value.cropImage ?: return
        if (_uiState.value.isBusy) return
        val target: String? = savedState[TARGET_KEY]
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val openId = documentId
            val saved = withContext(Dispatchers.IO) { savePage(openId, image, corners, brightness, target) }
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
        cancelReading()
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
        replacing: String?
    ): String? {
        val existing = openId?.let(store::load)
        val now = System.currentTimeMillis()
        val document = existing ?: store.create(defaultCaptureName(now), now)
        val pageId = DocumentStore.newId()
        val original = store.originalFile(document.id, pageId)
        val saved = try {
            original.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, ORIGINAL_QUALITY, it)) }
            writeCroppedPage(image, corners, brightness, store.pageFile(document.id, pageId))
            val page = CapturePage(pageId, corners, brightness)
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
