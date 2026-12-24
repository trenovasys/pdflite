package com.trendoc.pdflite.ui.view

import com.trendoc.pdflite.R
import com.trendoc.pdflite.di.appContainer
import android.app.Application
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.trendoc.pdflite.recents.RecentsRepository
import com.trendoc.pdflite.util.PdfErrorMessages
import com.trendoc.pdflite.util.SafFileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.trendoc.pdflite.util.fitPageSize

private class PermissionDeniedException(cause: Throwable) : Exception(cause)

data class PdfPageSize(val width: Int, val height: Int) {
    val aspectRatio: Float get() = width.toFloat() / height.coerceAtLeast(1)
}

data class ViewPdfUiState(
    val fileName: String? = null,
    val isLoading: Boolean = false,
    val pageSizes: List<PdfPageSize> = emptyList(),
    val errorMessage: String? = null,
    val sourceUri: Uri? = null,
    val hasFormFields: Boolean = false
) {
    val pageCount: Int get() = pageSizes.size
}

class ViewPdfViewModel @JvmOverloads constructor(
    application: Application,
    private val recentsRepository: RecentsRepository = application.appContainer.recents
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(ViewPdfUiState())
    val uiState: StateFlow<ViewPdfUiState> = _uiState.asStateFlow()

    private val _pageCache = mutableStateMapOf<Int, Bitmap>()
    val pageCache: Map<Int, Bitmap> get() = _pageCache

    private val accessOrder = ArrayDeque<Int>()
    private val inFlight = mutableSetOf<Int>()

    private val maxCachedPages: Int = run {
        val budgetBytes = Runtime.getRuntime().maxMemory() / 8
        val worstCasePageBytes = MAX_RENDER_WIDTH.toLong() * MAX_RENDER_HEIGHT * 4
        (budgetBytes / worstCasePageBytes).toInt().coerceIn(4, 16)
    }

    fun onDocumentPicked(uri: Uri?) {
        if (uri == null) return
        val context = getApplication<Application>()
        clearPageCache()
        _uiState.update {
            it.copy(isLoading = true, errorMessage = null, pageSizes = emptyList(), sourceUri = uri, hasFormFields = false)
        }

        viewModelScope.launch {
            val fileName = SafFileUtils.displayName(context, uri)
            val result = withContext(Dispatchers.IO) { readPageSizes(uri) }
            result.fold(
                onSuccess = { sizes ->
                    _uiState.update { it.copy(isLoading = false, fileName = fileName, pageSizes = sizes) }
                    recentsRepository.record(
                        uri = uri,
                        displayName = fileName,
                        sizeBytes = SafFileUtils.fileSize(context, uri),
                        pageCount = sizes.size,
                        sourceLabel = "View PDF"
                    )
                    checkHasFormFields(uri)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = if (error is PermissionDeniedException) {
                                getApplication<Application>().getString(R.string.view_permission_denied)
                            } else {
                                getApplication<Application>().getString(PdfErrorMessages.forOpenFailure(error))
                            }
                        )
                    }
                }
            )
        }
    }

    private fun readPageSizes(uri: Uri): Result<List<PdfPageSize>> {
        val pfd = try {
            SafFileUtils.openFileDescriptor(getApplication(), uri)
                ?: return Result.failure(IllegalStateException("Unable to open file descriptor"))
        } catch (e: SecurityException) {
            return Result.failure(PermissionDeniedException(e))
        } catch (e: Exception) {
            return Result.failure(e)
        }

        var renderer: PdfRenderer? = null
        return try {
            renderer = PdfRenderer(pfd)
            val sizes = (0 until renderer.pageCount).map { i ->
                renderer.openPage(i).use { page -> PdfPageSize(page.width, page.height) }
            }
            Result.success(sizes)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            renderer?.close()
            pfd.close()
        }
    }

    fun requestPage(index: Int) {
        if (index in _pageCache || index in inFlight) {
            touch(index)
            return
        }
        val uri = _uiState.value.sourceUri ?: return
        if (index !in 0 until _uiState.value.pageCount) return

        inFlight += index
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) { renderSinglePage(uri, index) }
            inFlight -= index
            if (bitmap != null && _uiState.value.sourceUri == uri) {
                _pageCache[index] = bitmap
                touch(index)
                trimToBudget()
            }
        }
    }

    private fun renderSinglePage(uri: Uri, index: Int): Bitmap? {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = SafFileUtils.openFileDescriptor(getApplication(), uri) ?: return null
            renderer = PdfRenderer(pfd)
            if (index !in 0 until renderer.pageCount) return null
            renderer.openPage(index).use { page ->
                val (renderWidth, renderHeight) =
                    fitPageSize(page.width, page.height, MAX_RENDER_WIDTH, MAX_RENDER_HEIGHT)
                val bitmap = Bitmap.createBitmap(renderWidth, renderHeight, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            clearPageCache()
            null
        } finally {
            renderer?.close()
            pfd?.close()
        }
    }

    private fun touch(index: Int) {
        accessOrder.remove(index)
        accessOrder.addLast(index)
    }

    private fun trimToBudget() {
        while (accessOrder.size > maxCachedPages) {
            val evicted = accessOrder.removeFirst()
            _pageCache.remove(evicted)
        }
    }

    private fun clearPageCache() {
        _pageCache.clear()
        accessOrder.clear()
    }

    override fun onCleared() {
        super.onCleared()
        val bitmaps = _pageCache.values.toList()
        clearPageCache()
        bitmaps.forEach { if (!it.isRecycled) it.recycle() }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun checkHasFormFields(uri: Uri) {
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                try {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                        com.tom_roush.pdfbox.pdmodel.PDDocument.load(input).use { document ->
                            document.documentCatalog.acroForm?.fields?.isNotEmpty() == true
                        }
                    } ?: false
                } catch (e: Exception) {
                    false
                }
            }
            if (found) _uiState.update { if (it.sourceUri == uri) it.copy(hasFormFields = true) else it }
        }
    }

    suspend fun renderPageAtResolution(pageIndex: Int, targetLongestSidePx: Int): Bitmap? {
        val uri = _uiState.value.sourceUri ?: return null
        val cappedTarget = targetLongestSidePx.coerceIn(1100, 4500)
        return withContext(Dispatchers.IO) {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            try {
                pfd = SafFileUtils.openFileDescriptor(getApplication(), uri) ?: return@withContext null
                renderer = PdfRenderer(pfd)
                if (pageIndex !in 0 until renderer.pageCount) return@withContext null
                renderer.openPage(pageIndex).use { page ->
                    val longestSide = maxOf(page.width, page.height).coerceAtLeast(1)
                    val factor = cappedTarget.toFloat() / longestSide
                    val width = (page.width * factor).toInt().coerceAtLeast(1)
                    val height = (page.height * factor).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            } catch (e: Exception) {
                null
            } catch (e: OutOfMemoryError) {
                null
            } finally {
                renderer?.close()
                pfd?.close()
            }
        }
    }
}

private const val MAX_RENDER_WIDTH = 1100
private const val MAX_RENDER_HEIGHT = 1550
