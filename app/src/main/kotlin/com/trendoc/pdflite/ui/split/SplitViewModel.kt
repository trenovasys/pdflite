package com.trendoc.pdflite.ui.split

import com.trendoc.pdflite.util.TempFiles
import com.trendoc.pdflite.R
import com.trendoc.pdflite.di.appContainer
import android.app.Application
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.trendoc.pdflite.recents.RecentsRepository
import com.trendoc.pdflite.util.PdfErrorMessages
import com.trendoc.pdflite.util.SafFileUtils
import com.trendoc.pdflite.util.renderPageBitmap
import com.tom_roush.pdfbox.multipdf.Splitter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import com.trendoc.pdflite.util.fitPageSize

enum class SplitMode { EXTRACT_SELECTED, SPLIT_BY_RANGES }

data class SplitPageItem(
    val index: Int,
    val thumbnail: Bitmap?,
    val isSelected: Boolean = false
)

data class SplitUiState(
    val fileName: String? = null,
    val isLoadingFile: Boolean = false,
    val pages: List<SplitPageItem> = emptyList(),
    val mode: SplitMode = SplitMode.EXTRACT_SELECTED,
    val rangeInput: String = "",
    val rangeError: String? = null,
    val isProcessing: Boolean = false,
    val errorMessage: String? = null,
    val readyToSave: Boolean = false,
    val defaultSaveName: String = "extracted.pdf",
    val savedResultUri: Uri? = null,
    val savedFileName: String? = null,
    val savedResultUris: List<Uri> = emptyList(),
    val sourceUri: Uri? = null
) {
    val canExtract: Boolean
        get() = mode == SplitMode.EXTRACT_SELECTED &&
            pages.any { it.isSelected } &&
            !isProcessing

    val canSplit: Boolean
        get() = mode == SplitMode.SPLIT_BY_RANGES &&
            rangeInput.isNotBlank() &&
            rangeError == null &&
            !isProcessing
}

class SplitViewModel @JvmOverloads constructor(
    application: Application,
    private val recentsRepository: RecentsRepository = application.appContainer.recents
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(SplitUiState())
    val uiState: StateFlow<SplitUiState> = _uiState.asStateFlow()

    private var sourceUri: Uri? = null
    private var pendingSingleOutput: File? = null
    private var pendingMultiOutputs: List<File>? = null

    private val thumbnailOrder = ArrayDeque<Int>()
    private val inFlightThumbnails = mutableSetOf<Int>()

    private val maxCachedThumbnails: Int = run {
        val budgetBytes = Runtime.getRuntime().maxMemory() / 8
        val thumbnailBytes = THUMBNAIL_WIDTH.toLong() * THUMBNAIL_HEIGHT * 2
        (budgetBytes / thumbnailBytes).toInt().coerceIn(24, 120)
    }

    fun onDocumentPicked(uri: Uri?) {
        if (uri == null) return
        sourceUri = uri
        val context = getApplication<Application>()
        _uiState.update {
            it.copy(isLoadingFile = true, errorMessage = null, pages = emptyList(), sourceUri = uri)
        }

        viewModelScope.launch {
            val fileName = SafFileUtils.displayName(context, uri)
            val result = withContext(Dispatchers.IO) { readPageCount(uri) }

            result.fold(
                onSuccess = { pageCount ->
                    _uiState.update {
                        it.copy(
                            isLoadingFile = false,
                            fileName = fileName,
                            pages = (0 until pageCount).map { index ->
                                SplitPageItem(index = index, thumbnail = null)
                            },
                            defaultSaveName = defaultNameFor(fileName)
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(isLoadingFile = false, errorMessage = getApplication<Application>().getString(PdfErrorMessages.forOpenFailure(error)))
                    }
                }
            )
        }
    }

    private fun defaultNameFor(sourceName: String?): String {
        val base = sourceName?.substringBeforeLast(".pdf", sourceName) ?: "document"
        return "${base}_extracted.pdf"
    }

    private fun readPageCount(uri: Uri): Result<Int> {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = SafFileUtils.openFileDescriptor(getApplication(), uri)
                ?: return Result.failure(IllegalStateException("Unable to open file descriptor"))
            renderer = PdfRenderer(pfd)
            Result.success(renderer.pageCount)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            renderer?.close()
            pfd?.close()
        }
    }

    fun requestThumbnail(index: Int) {
        if (index in inFlightThumbnails) return
        if (_uiState.value.pages.getOrNull(index)?.thumbnail != null) {
            touchThumbnail(index)
            return
        }
        val uri = sourceUri ?: return

        inFlightThumbnails += index
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) { renderThumbnail(uri, index) }
            inFlightThumbnails -= index
            if (bitmap == null || sourceUri != uri) return@launch
            _uiState.update { state ->
                state.copy(
                    pages = state.pages.map { if (it.index == index) it.copy(thumbnail = bitmap) else it }
                )
            }
            touchThumbnail(index)
            trimThumbnails()
        }
    }

    private fun renderThumbnail(uri: Uri, index: Int): Bitmap? {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = SafFileUtils.openFileDescriptor(getApplication(), uri) ?: return null
            renderer = PdfRenderer(pfd)
            if (index !in 0 until renderer.pageCount) return null
            renderer.openPage(index).use { page ->
                val (thumbWidth, thumbHeight) =
                    fitPageSize(page.width, page.height, THUMBNAIL_WIDTH, THUMBNAIL_HEIGHT)
                renderPageBitmap(page = page, width = thumbWidth, height = thumbHeight, halveMemory = true)
            }
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            clearThumbnails()
            null
        } finally {
            renderer?.close()
            pfd?.close()
        }
    }

    private fun touchThumbnail(index: Int) {
        thumbnailOrder.remove(index)
        thumbnailOrder.addLast(index)
    }

    private fun trimThumbnails() {
        if (thumbnailOrder.size <= maxCachedThumbnails) return
        val evicted = mutableSetOf<Int>()
        while (thumbnailOrder.size > maxCachedThumbnails) {
            evicted += thumbnailOrder.removeFirst()
        }
        _uiState.update { state ->
            state.copy(pages = state.pages.map { if (it.index in evicted) it.copy(thumbnail = null) else it })
        }
    }

    private fun clearThumbnails() {
        thumbnailOrder.clear()
        _uiState.update { state -> state.copy(pages = state.pages.map { it.copy(thumbnail = null) }) }
    }

    fun setMode(mode: SplitMode) {
        _uiState.update { it.copy(mode = mode) }
    }

    fun togglePage(index: Int) {
        _uiState.update { state ->
            state.copy(
                pages = state.pages.map {
                    if (it.index == index) it.copy(isSelected = !it.isSelected) else it
                }
            )
        }
    }

    fun selectOdd() {
        _uiState.update { state -> state.copy(pages = state.pages.map { it.copy(isSelected = it.index % 2 == 0) }) }
    }

    fun selectEven() {
        _uiState.update { state -> state.copy(pages = state.pages.map { it.copy(isSelected = it.index % 2 == 1) }) }
    }

    fun invertSelection() {
        _uiState.update { state -> state.copy(pages = state.pages.map { it.copy(isSelected = !it.isSelected) }) }
    }

    fun clearSelection() {
        _uiState.update { state -> state.copy(pages = state.pages.map { it.copy(isSelected = false) }) }
    }

    fun onRangeInputChanged(input: String) {
        val pageCount = _uiState.value.pages.size
        val error = PageRanges.validate(input, pageCount)?.resolve(getApplication())
        _uiState.update { it.copy(rangeInput = input, rangeError = error) }
    }

    fun startExtract() {
        val uri = sourceUri ?: return
        val selectedIndices = _uiState.value.pages.filter { it.isSelected }.map { it.index }
        if (selectedIndices.isEmpty()) return

        _uiState.update { it.copy(isProcessing = true, errorMessage = null) }

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                buildSubsetPdf(uri, selectedIndices.sorted())
            }
            result.fold(
                onSuccess = { file ->
                    pendingSingleOutput = file
                    _uiState.update { it.copy(isProcessing = false, readyToSave = true) }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(isProcessing = false, errorMessage = getApplication<Application>().getString(PdfErrorMessages.forOpenFailure(error)))
                    }
                }
            )
        }
    }

    fun startSplit() {
        val uri = sourceUri ?: return
        val input = _uiState.value.rangeInput
        if (input.isBlank() || _uiState.value.rangeError != null) return

        _uiState.update { it.copy(isProcessing = true, errorMessage = null) }

        viewModelScope.launch {
            val groups = PageRanges.toPageGroups(input)
            val result = withContext(Dispatchers.IO) {
                buildSubsetPdfs(uri, groups) { i -> "split_part_${i + 1}.pdf" }
            }
            result.fold(
                onSuccess = { files ->
                    pendingMultiOutputs = files
                    _uiState.update { it.copy(isProcessing = false, readyToSave = true) }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(isProcessing = false, errorMessage = getApplication<Application>().getString(PdfErrorMessages.forOpenFailure(error)))
                    }
                }
            )
        }
    }

    private fun buildSubsetPdf(uri: Uri, pageIndices: List<Int>): Result<File> =
        buildSubsetPdfs(uri, listOf(pageIndices)) { null }.map { it.single() }

    private fun buildSubsetPdfs(
        uri: Uri,
        pageIndexGroups: List<List<Int>>,
        nameFor: (Int) -> String?
    ): Result<List<File>> {
        val context = getApplication<Application>()
        val outputFiles = mutableListOf<File>()
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                PDDocument.load(input).use { source ->
                    pageIndexGroups.forEachIndexed { i, pageIndices ->
                        val outputFile = File(context.cacheDir, "split_${UUID.randomUUID()}.pdf")
                        PDDocument().use { output ->
                            pageIndices.forEach { index ->
                                if (index in 0 until source.numberOfPages) {
                                    output.importPage(source.getPage(index))
                                }
                            }
                            FileOutputStream(outputFile).use { out -> output.save(out) }
                        }
                        val finalFile = nameFor(i)?.let { name ->
                            val renamed = File(outputFile.parent, name)
                            if (outputFile.renameTo(renamed)) renamed else outputFile
                        } ?: outputFile
                        outputFiles.add(finalFile)
                    }
                }
            } ?: return Result.failure(IllegalStateException("Unable to open $uri"))
            Result.success(outputFiles)
        } catch (e: Exception) {
            outputFiles.forEach { it.delete() }
            Result.failure(e)
        }
    }

    fun onSaveLocationChosen(destination: Uri?) {
        val tempFile = pendingSingleOutput
        if (destination == null || tempFile == null) return

        viewModelScope.launch {
            val context = getApplication<Application>()
            val success = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(destination)?.use { out ->
                        tempFile.inputStream().use { it.copyTo(out) }
                    }
                    tempFile.delete()
                    true
                } catch (e: Exception) {
                    false
                }
            }
            if (success) {
                val fileName = SafFileUtils.displayName(context, destination)
                val selectedCount = _uiState.value.pages.count { it.isSelected }
                pendingSingleOutput = null
                _uiState.update {
                    it.copy(readyToSave = false, savedResultUri = destination, savedFileName = fileName)
                }
                releaseThumbnails()
                recentsRepository.record(
                    uri = destination,
                    displayName = fileName,
                    sizeBytes = SafFileUtils.fileSize(context, destination),
                    pageCount = selectedCount,
                    sourceLabel = "Split"
                )
            } else {
                _uiState.update {
                    it.copy(readyToSave = false, errorMessage = getApplication<Application>().getString(PdfErrorMessages.SAVE_FAILED_SINGLE))
                }
            }
        }
    }

    fun onSaveDirectoryChosen(directoryUri: Uri?) {
        val files = pendingMultiOutputs
        if (directoryUri == null || files == null) return

        viewModelScope.launch {
            val context = getApplication<Application>()
            val writtenUris = withContext(Dispatchers.IO) {
                try {
                    val dir = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, directoryUri)
                        ?: return@withContext null
                    val results = mutableListOf<Uri>()
                    files.forEach { file ->
                        val newFile = dir.createFile("application/pdf", file.name) ?: return@withContext null
                        context.contentResolver.openOutputStream(newFile.uri)?.use { out ->
                            file.inputStream().use { it.copyTo(out) }
                        }
                        results.add(newFile.uri)
                        file.delete()
                    }
                    results
                } catch (e: Exception) {
                    null
                }
            }

            if (writtenUris != null) {
                pendingMultiOutputs = null
                _uiState.update {
                    it.copy(
                        readyToSave = false,
                        savedResultUris = writtenUris,
                        pages = it.pages.map { page -> page.copy(thumbnail = null) },
                        savedFileName = getApplication<Application>().resources.getQuantityString(R.plurals.file_count, writtenUris.size, writtenUris.size)
                    )
                }
            } else {
                _uiState.update {
                    it.copy(readyToSave = false, errorMessage = getApplication<Application>().getString(PdfErrorMessages.SAVE_FAILED_PLURAL))
                }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun releaseThumbnails() {
        thumbnailOrder.clear()
        _uiState.update { state -> state.copy(pages = state.pages.map { it.copy(thumbnail = null) }) }
    }

    override fun onCleared() {
        super.onCleared()
        val bitmaps = _uiState.value.pages.mapNotNull { it.thumbnail }
        releaseThumbnails()
        bitmaps.forEach { if (!it.isRecycled) it.recycle() }
        TempFiles.discard(pendingSingleOutput)
        pendingSingleOutput = null
    }
}

private const val THUMBNAIL_WIDTH = 300
private const val THUMBNAIL_HEIGHT = 400
