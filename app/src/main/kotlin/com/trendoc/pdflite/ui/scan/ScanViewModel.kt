package com.trendoc.pdflite.ui.scan

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.trendoc.pdflite.R
import com.trendoc.pdflite.di.appContainer
import com.trendoc.pdflite.recents.RecentsRepository
import com.trendoc.pdflite.util.CameraCaptureUtils
import com.trendoc.pdflite.util.PdfErrorMessages
import com.trendoc.pdflite.util.SafFileUtils
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ScanUiState(
    val isPreparing: Boolean = false,
    val isAddingPages: Boolean = false,
    val cropImage: Bitmap? = null,
    val scannedPageCount: Int = 0,
    val readyToSave: Boolean = false,
    val errorMessage: String? = null,
    val defaultSaveName: String = "scan.pdf",
    val savedResultUri: Uri? = null,
    val savedFileName: String? = null
)

class ScanViewModel @JvmOverloads constructor(
    application: Application,
    private val recentsRepository: RecentsRepository = application.appContainer.recents
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(ScanUiState())
    val uiState: StateFlow<ScanUiState> = _uiState.asStateFlow()

    private val pages = mutableListOf<File>()

    fun onScannerRequested() {
        _uiState.update { it.copy(isPreparing = true, errorMessage = null) }
    }

    fun onScannerOpened() {
        _uiState.update { it.copy(isPreparing = false) }
    }

    fun onScannerUnavailable() {
        _uiState.update {
            it.copy(isPreparing = false, errorMessage = getApplication<Application>().getString(R.string.scan_unavailable))
        }
    }

    fun onScanned(images: List<Uri>) {
        if (images.isEmpty()) return
        val isFirstScan = pages.isEmpty()
        _uiState.update { it.copy(isAddingPages = true, errorMessage = null) }
        viewModelScope.launch {
            val context = getApplication<Application>()
            val copies = withContext(Dispatchers.IO) { copyPages(images) }
            if (copies == null) {
                _uiState.update {
                    it.copy(isAddingPages = false, errorMessage = context.getString(R.string.scan_add_failed))
                }
                return@launch
            }
            pages.addAll(copies)
            _uiState.update {
                it.copy(
                    isAddingPages = false,
                    scannedPageCount = pages.size,
                    defaultSaveName = if (isFirstScan) defaultScanName(System.currentTimeMillis()) else it.defaultSaveName
                )
            }
        }
    }

    private fun copyPages(images: List<Uri>): List<File>? {
        val context = getApplication<Application>()
        val copies = mutableListOf<File>()
        return try {
            images.forEach { image ->
                val target = File(context.cacheDir, "scan_${UUID.randomUUID()}.jpg")
                copies.add(target)
                context.contentResolver.openInputStream(image)!!.use { input ->
                    target.outputStream().use { input.copyTo(it) }
                }
            }
            copies
        } catch (e: Exception) {
            copies.forEach { it.delete() }
            null
        }
    }

    fun onPhotoTaken(photo: Uri) {
        _uiState.update { it.copy(isAddingPages = true, errorMessage = null) }
        viewModelScope.launch {
            val context = getApplication<Application>()
            val image = withContext(Dispatchers.IO) {
                try {
                    decodePhoto(context, photo)
                } catch (e: Exception) {
                    null
                } catch (e: OutOfMemoryError) {
                    null
                } finally {
                    CameraCaptureUtils.deleteIfCapture(context, photo)
                }
            }
            _uiState.update {
                it.copy(
                    isAddingPages = false,
                    cropImage = image,
                    errorMessage = if (image == null) context.getString(R.string.scan_photo_failed) else null
                )
            }
        }
    }

    fun onCameraDenied() {
        _uiState.update {
            it.copy(errorMessage = getApplication<Application>().getString(R.string.scan_camera_denied))
        }
    }

    fun onCropRotate() {
        val image = _uiState.value.cropImage ?: return
        _uiState.update { it.copy(cropImage = rotateBitmap(image, 90)) }
    }

    fun onCropCancelled() {
        _uiState.update { it.copy(cropImage = null) }
    }

    fun onCropConfirmed(corners: List<CropPoint>, brightness: Float) {
        val image = _uiState.value.cropImage ?: return
        if (_uiState.value.isAddingPages) return
        val isFirstScan = pages.isEmpty()
        _uiState.update { it.copy(isAddingPages = true) }
        viewModelScope.launch {
            val context = getApplication<Application>()
            val page = File(context.cacheDir, "scan_${UUID.randomUUID()}.jpg")
            val success = withContext(Dispatchers.Default) {
                try {
                    writeCroppedPage(image, corners, brightness, page)
                    true
                } catch (e: Exception) {
                    false
                } catch (e: OutOfMemoryError) {
                    false
                }
            }
            if (success) pages.add(page) else page.delete()
            _uiState.update {
                it.copy(
                    isAddingPages = false,
                    cropImage = null,
                    scannedPageCount = pages.size,
                    errorMessage = if (success) null else context.getString(R.string.scan_photo_failed),
                    defaultSaveName = if (success && isFirstScan) defaultScanName(System.currentTimeMillis()) else it.defaultSaveName
                )
            }
        }
    }

    private fun deletePages() {
        pages.forEach { it.delete() }
        pages.clear()
    }

    fun onStartOver() {
        deletePages()
        _uiState.value = ScanUiState()
    }

    fun onSaveRequested() {
        if (pages.isNotEmpty()) _uiState.update { it.copy(readyToSave = true, errorMessage = null) }
    }

    fun onSaveDialogOpened() {
        _uiState.update { it.copy(readyToSave = false) }
    }

    fun onSaveLocationChosen(destination: Uri?) {
        val scanned = pages.toList()
        if (destination == null || scanned.isEmpty()) return

        viewModelScope.launch {
            val context = getApplication<Application>()
            val success = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(destination)!!.use { out ->
                        writeScanPdf(scanned, out)
                    }
                    true
                } catch (e: Exception) {
                    false
                }
            }
            if (!success) {
                _uiState.update { it.copy(errorMessage = context.getString(PdfErrorMessages.SAVE_FAILED_SINGLE)) }
                return@launch
            }
            val fileName = SafFileUtils.displayName(context, destination)
            deletePages()
            _uiState.update { it.copy(savedResultUri = destination, savedFileName = fileName) }
            recentsRepository.record(
                uri = destination,
                displayName = fileName,
                sizeBytes = SafFileUtils.fileSize(context, destination),
                pageCount = _uiState.value.scannedPageCount,
                sourceLabel = "Scan"
            )
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        deletePages()
    }
}
