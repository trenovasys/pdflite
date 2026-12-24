package com.trendoc.pdflite.ui.merge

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
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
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
import com.trendoc.pdflite.util.renderPageBitmap

data class MergeFileItem(
    val uri: Uri,
    val displayName: String,
    val pageCount: Int = 0,
    val thumbnail: Bitmap? = null,
    val error: String? = null
)

data class MergeUiState(
    val files: List<MergeFileItem> = emptyList(),
    val isMerging: Boolean = false,
    val errorMessage: String? = null,
    val readyToSave: Boolean = false,
    val defaultSaveName: String = "merged.pdf",
    val savedResultUri: Uri? = null,
    val savedFileName: String? = null
) {
    val canMerge: Boolean
        get() = files.count { it.error == null } >= 2 && !isMerging
}

class MergeViewModel @JvmOverloads constructor(
    application: Application,
    private val recentsRepository: RecentsRepository = application.appContainer.recents
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(MergeUiState())
    val uiState: StateFlow<MergeUiState> = _uiState.asStateFlow()

    private var pendingMergedFile: File? = null

    fun onFilesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val context = getApplication<Application>()
        val existingUris = _uiState.value.files.map { it.uri }.toSet()
        val newUris = uris.filterNot { it in existingUris }
        if (newUris.isEmpty()) return

        _uiState.update { state ->
            state.copy(
                files = state.files + newUris.map { uri ->
                    MergeFileItem(uri = uri, displayName = SafFileUtils.displayName(context, uri))
                }
            )
        }

        newUris.forEach { uri ->
            viewModelScope.launch {
                val metadata = withContext(Dispatchers.IO) { loadMetadata(uri) }
                _uiState.update { state ->
                    state.copy(
                        files = state.files.map { item ->
                            if (item.uri == uri) {
                                metadata.fold(
                                    onSuccess = { (pageCount, thumbnail) ->
                                        item.copy(pageCount = pageCount, thumbnail = thumbnail, error = null)
                                    },
                                    onFailure = { error ->
                                        item.copy(
                                            error = if (error is SecurityException) {
                                                getApplication<Application>().getString(R.string.merge_item_password_protected)
                                            } else {
                                                getApplication<Application>().getString(PdfErrorMessages.CORRUPTED_OR_PASSWORD_PROTECTED)
                                            }
                                        )
                                    }
                                )
                            } else item
                        }
                    )
                }
            }
        }
    }

    private fun loadMetadata(uri: Uri): Result<Pair<Int, Bitmap?>> {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = SafFileUtils.openFileDescriptor(getApplication(), uri)
                ?: return Result.failure(IllegalStateException("Unable to open file descriptor"))
            renderer = PdfRenderer(pfd)
            val pageCount = renderer.pageCount
            val thumbnail = if (pageCount > 0) {
                renderer.openPage(0).use { page ->
                    val (thumbWidth, thumbHeight) = fitPageSize(page.width, page.height, 300, 400)
                    renderPageBitmap(page = page, width = thumbWidth, height = thumbHeight)
                }
            } else null
            Result.success(pageCount to thumbnail)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            renderer?.close()
            pfd?.close()
        }
    }

    fun removeFile(uri: Uri) {
        _uiState.update { state -> state.copy(files = state.files.filterNot { it.uri == uri }) }
    }

    fun clearAll() {
        _uiState.update { state -> state.copy(files = emptyList()) }
    }

    fun moveFile(index: Int, delta: Int) {
        _uiState.update { state ->
            val target = index + delta
            if (target !in state.files.indices || index !in state.files.indices) return@update state
            val mutable = state.files.toMutableList()
            val tmp = mutable[index]
            mutable[index] = mutable[target]
            mutable[target] = tmp
            state.copy(files = mutable)
        }
    }

    fun startMerge() {
        val state = _uiState.value
        val validUris = state.files.filter { it.error == null }.map { it.uri }
        if (validUris.size < 2) return

        _uiState.update { it.copy(isMerging = true, errorMessage = null) }

        viewModelScope.launch {
            val context = getApplication<Application>()
            val result = withContext(Dispatchers.IO) { mergeToTempFile(validUris) }

            result.fold(
                onSuccess = { tempFile ->
                    pendingMergedFile = tempFile
                    _uiState.update {
                        it.copy(isMerging = false, readyToSave = true)
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(isMerging = false, errorMessage = getApplication<Application>().getString(PdfErrorMessages.forOpenFailure(error)))
                    }
                }
            )
        }
    }

    private fun mergeToTempFile(uris: List<Uri>): Result<File> {
        val context = getApplication<Application>()
        val outputFile = File(context.cacheDir, "merge_${UUID.randomUUID()}.pdf")
        val openedStreams = mutableListOf<java.io.InputStream>()
        return try {
            val merger = PDFMergerUtility()
            uris.forEach { uri ->
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Unable to open $uri")
                openedStreams.add(input)
                merger.addSource(input)
            }
            FileOutputStream(outputFile).use { out ->
                merger.destinationStream = out
                merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
            }
            Result.success(outputFile)
        } catch (e: Exception) {
            outputFile.delete()
            Result.failure(e)
        } finally {
            openedStreams.forEach { runCatching { it.close() } }
        }
    }

    fun onSaveLocationChosen(destination: Uri?) {
        val tempFile = pendingMergedFile
        if (destination == null || tempFile == null) {
            return
        }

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
                val totalPages = _uiState.value.files.filter { it.error == null }.sumOf { it.pageCount }
                pendingMergedFile = null
                _uiState.update {
                    it.copy(readyToSave = false, savedResultUri = destination, savedFileName = fileName)
                }
                releaseThumbnails()
                recentsRepository.record(
                    uri = destination,
                    displayName = fileName,
                    sizeBytes = SafFileUtils.fileSize(context, destination),
                    pageCount = totalPages,
                    sourceLabel = "Merge"
                )
            } else {
                _uiState.update {
                    it.copy(
                        readyToSave = false,
                        errorMessage = getApplication<Application>().getString(PdfErrorMessages.SAVE_FAILED_SINGLE)
                    )
                }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun releaseThumbnails() {
        _uiState.update { state -> state.copy(files = state.files.map { it.copy(thumbnail = null) }) }
    }

    override fun onCleared() {
        super.onCleared()
        val bitmaps = _uiState.value.files.mapNotNull { it.thumbnail }
        releaseThumbnails()
        bitmaps.forEach { if (!it.isRecycled) it.recycle() }
        TempFiles.discard(pendingMergedFile)
        pendingMergedFile = null
    }
}
