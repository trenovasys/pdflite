package com.trendoc.pdflite.ui.fillforms

import com.trendoc.pdflite.util.PageBitmapCache
import com.trendoc.pdflite.R
import com.trendoc.pdflite.di.appContainer
import android.app.Application
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.trendoc.pdflite.recents.RecentsRepository
import com.trendoc.pdflite.util.PdfErrorMessages
import com.trendoc.pdflite.util.SafFileUtils
import com.trendoc.pdflite.util.renderPageBitmap
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDSignatureField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class FieldKind { TEXT, CHECKBOX, RADIO, CHOICE, SIGNATURE }

const val MULTI_VALUE_SEPARATOR = "\n"

data class PdfRect(val left: Float, val bottom: Float, val right: Float, val top: Float) {
    val width: Float get() = right - left
    val height: Float get() = top - bottom
}

data class FormWidget(
    val widgetKey: String,
    val groupId: String,
    val pageIndex: Int,
    val rect: PdfRect,
    val kind: FieldKind,
    val onValue: String? = null,
    val choiceOptions: List<String> = emptyList(),
    val isReadOnly: Boolean = false,
    val isPassword: Boolean = false,
    val isMultiline: Boolean = false,
    val maxLength: Int? = null,
    val isMultiSelect: Boolean = false,
    val label: String = ""
)

data class FormPage(val pageIndex: Int, val widthPt: Float, val heightPt: Float)

data class FillFormsUiState(
    val fileName: String? = null,
    val isLoadingFile: Boolean = false,
    val errorMessage: String? = null,
    val hasNoFields: Boolean = false,
    val pages: List<FormPage> = emptyList(),
    val widgets: List<FormWidget> = emptyList(),
    val fieldValues: Map<String, String> = emptyMap(),
    val isProcessing: Boolean = false,
    val readyToSave: Boolean = false,
    val defaultSaveName: String = "filled.pdf",
    val savedResultUri: Uri? = null,
    val savedFileName: String? = null,
    val sourceUri: Uri? = null,
    val isLazy: Boolean = false
) {
    val canSave: Boolean get() = widgets.isNotEmpty() && !isProcessing
}

class FillFormsViewModel @JvmOverloads constructor(
    application: Application,
    private val recentsRepository: RecentsRepository = application.appContainer.recents
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(FillFormsUiState())
    val uiState: StateFlow<FillFormsUiState> = _uiState.asStateFlow()

    private var sourceUri: Uri? = null
    private var pendingOutput: File? = null

    private var cache = PageBitmapCache(maxPages = 1)
    val pageBitmaps: Map<Int, Bitmap> get() = cache.pages

    fun onDocumentPicked(uri: Uri?) {
        if (uri == null) return
        sourceUri = uri
        releasePages()
        val context = getApplication<Application>()
        _uiState.update {
            FillFormsUiState(isLoadingFile = true, fileName = null, sourceUri = uri)
        }

        viewModelScope.launch {
            val fileName = SafFileUtils.displayName(context, uri)
            val sizeBytes = SafFileUtils.fileSize(context, uri)
            val lazy = sizeBytes < 0 || sizeBytes > LAZY_THRESHOLD_BYTES
            val result = withContext(Dispatchers.IO) { loadForm(uri, lazy) }
            if (sourceUri != uri) return@launch
            result.fold(
                onSuccess = { (pages, widgets, values) ->
                    _uiState.update {
                        it.copy(
                            isLoadingFile = false,
                            fileName = fileName,
                            hasNoFields = widgets.isEmpty(),
                            pages = pages,
                            widgets = widgets,
                            fieldValues = values,
                            defaultSaveName = defaultNameFor(fileName),
                            isLazy = lazy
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
        return "${base}_filled.pdf"
    }

    private fun loadForm(uri: Uri, lazy: Boolean): Result<Triple<List<FormPage>, List<FormWidget>, Map<String, String>>> {
        val context = getApplication<Application>()
        return try {
            val widgets = mutableListOf<FormWidget>()
            val values = mutableMapOf<String, String>()

            context.contentResolver.openInputStream(uri)?.use { input ->
                PDDocument.load(input).use { document ->
                    val acroForm = document.documentCatalog.acroForm
                    val pageList = document.pages.toList()
                    if (acroForm != null) {
                        for (field in acroForm.fieldTree) {
                            val fieldWidgets = field.widgets
                            if (fieldWidgets.isEmpty()) continue
                            val groupId = field.fullyQualifiedName ?: continue
                            val label = field.fieldLabel(fallback = getApplication<Application>().getString(R.string.fill_forms_unnamed_field))
                            values[groupId] = if (field is PDChoice) {
                                field.value.joinToString(MULTI_VALUE_SEPARATOR)
                            } else {
                                field.valueAsString
                            }

                            when (field) {
                                is PDTextField -> {
                                    val widget = fieldWidgets.first()
                                    val pageIndex = pageList.indexOf(widget.page)
                                    if (pageIndex < 0) continue
                                    widgets += FormWidget(
                                        label = label,
                                        widgetKey = groupId,
                                        groupId = groupId,
                                        pageIndex = pageIndex,
                                        rect = widget.rectangle.toPdfRect(),
                                        kind = FieldKind.TEXT,
                                        isReadOnly = field.isReadOnly,
                                        isPassword = field.hasFlag(FLAG_PASSWORD),
                                        isMultiline = field.isMultiline,
                                        maxLength = field.maxLen.takeIf { it > 0 }
                                    )
                                }
                                is PDCheckBox -> {
                                    val widget = fieldWidgets.first()
                                    val pageIndex = pageList.indexOf(widget.page)
                                    if (pageIndex < 0) continue
                                    widgets += FormWidget(
                                        label = label,
                                        widgetKey = groupId,
                                        groupId = groupId,
                                        pageIndex = pageIndex,
                                        rect = widget.rectangle.toPdfRect(),
                                        kind = FieldKind.CHECKBOX,
                                        onValue = field.onValue
                                    )
                                }
                                is PDRadioButton -> {
                                    fieldWidgets.forEachIndexed { i, widget ->
                                        val pageIndex = pageList.indexOf(widget.page)
                                        if (pageIndex < 0) return@forEachIndexed
                                        val onValue = widget.onValueOrNull() ?: return@forEachIndexed
                                        widgets += FormWidget(
                                        label = label,
                                            widgetKey = "$groupId#$i",
                                            groupId = groupId,
                                            pageIndex = pageIndex,
                                            rect = widget.rectangle.toPdfRect(),
                                            kind = FieldKind.RADIO,
                                            onValue = onValue
                                        )
                                    }
                                }
                                is PDChoice -> {
                                    val widget = fieldWidgets.first()
                                    val pageIndex = pageList.indexOf(widget.page)
                                    if (pageIndex < 0) continue
                                    widgets += FormWidget(
                                        label = label,
                                        widgetKey = groupId,
                                        groupId = groupId,
                                        pageIndex = pageIndex,
                                        rect = widget.rectangle.toPdfRect(),
                                        kind = FieldKind.CHOICE,
                                        choiceOptions = field.optionsDisplayValues,
                                        isReadOnly = field.isReadOnly,
                                        isMultiSelect = field.isMultiSelect
                                    )
                                }
                                is PDSignatureField -> {
                                    val widget = fieldWidgets.first()
                                    val pageIndex = pageList.indexOf(widget.page)
                                    if (pageIndex < 0) continue
                                    widgets += FormWidget(
                                        label = label,
                                        widgetKey = groupId,
                                        groupId = groupId,
                                        pageIndex = pageIndex,
                                        rect = widget.rectangle.toPdfRect(),
                                        kind = FieldKind.SIGNATURE,
                                        isReadOnly = true
                                    )
                                }
                                else -> {}
                            }
                        }
                    }
                }
            } ?: return Result.failure(IllegalStateException("Unable to open $uri"))

            val pagesWithFields = widgets.map { it.pageIndex }.toSortedSet()
            val pages = if (pagesWithFields.isEmpty()) emptyList() else readGeometry(uri, pagesWithFields)
            if (lazy) {
                cache = PageBitmapCache(PageBitmapCache.budgetFor(RENDER_WIDTH_PX.toLong() * RENDER_WIDTH_PX * 3 / 2 * 2))
            } else {
                cache = PageBitmapCache(maxPages = pages.size.coerceAtLeast(1))
                renderAll(uri, pages)
            }
            Result.success(Triple(pages, widgets, values))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun readGeometry(uri: Uri, pageIndices: Set<Int>): List<FormPage> {
        val pfd = SafFileUtils.openFileDescriptor(getApplication(), uri) ?: return emptyList()
        return pfd.use {
            PdfRenderer(it).use { renderer ->
                pageIndices.filter { index -> index in 0 until renderer.pageCount }.map { index ->
                    renderer.openPage(index).use { page ->
                        FormPage(index, page.width.toFloat(), page.height.toFloat())
                    }
                }
            }
        }
    }

    private fun renderAll(uri: Uri, pages: List<FormPage>) {
        val pfd = SafFileUtils.openFileDescriptor(getApplication(), uri) ?: return
        try {
            pfd.use {
                PdfRenderer(it).use { renderer ->
                    for (page in pages) {
                        if (!cache.beginRender(page.pageIndex)) continue
                        cache.put(page.pageIndex, renderOne(renderer, page))
                    }
                }
            }
        } catch (e: OutOfMemoryError) {
            cache.clear()
        } catch (e: Exception) {
        }
    }

    fun requestPage(pageIndex: Int) {
        val uri = sourceUri ?: return
        val page = _uiState.value.pages.firstOrNull { it.pageIndex == pageIndex } ?: return
        val target = cache
        if (!target.beginRender(pageIndex)) return
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                try {
                    SafFileUtils.openFileDescriptor(getApplication(), uri)?.use { pfd ->
                        PdfRenderer(pfd).use { renderer -> renderOne(renderer, page) }
                    }
                } catch (e: Exception) {
                    null
                } catch (e: OutOfMemoryError) {
                    null
                }
            }
            if (bitmap != null && target === cache && sourceUri == uri) target.put(pageIndex, bitmap) else target.failed(pageIndex)
        }
    }

    private fun renderOne(renderer: PdfRenderer, page: FormPage): Bitmap =
        renderer.openPage(page.pageIndex).use { p ->
            val height = (page.heightPt * RENDER_WIDTH_PX / page.widthPt).toInt().coerceAtLeast(1)
            renderPageBitmap(page = p, width = RENDER_WIDTH_PX, height = height, halveMemory = true)
        }

    private fun releasePages() {
        cache.clear()
    }

    override fun onCleared() {
        super.onCleared()
        cache.recycleAll()
        pendingOutput?.delete()
        pendingOutput = null
    }

    fun setTextValue(groupId: String, value: String) {
        _uiState.update { it.copy(fieldValues = it.fieldValues + (groupId to value)) }
    }

    fun toggleCheckbox(groupId: String, onValue: String) {
        _uiState.update { state ->
            val current = state.fieldValues[groupId]
            val next = if (current == onValue) "Off" else onValue
            state.copy(fieldValues = state.fieldValues + (groupId to next))
        }
    }

    fun selectRadio(groupId: String, onValue: String) {
        _uiState.update { it.copy(fieldValues = it.fieldValues + (groupId to onValue)) }
    }

    fun selectChoice(groupId: String, value: String) {
        _uiState.update { it.copy(fieldValues = it.fieldValues + (groupId to value)) }
    }

    fun toggleChoice(groupId: String, value: String) {
        _uiState.update { state ->
            val current = state.fieldValues[groupId]
                ?.split(MULTI_VALUE_SEPARATOR)
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            val next = if (value in current) current - value else current + value
            state.copy(
                fieldValues = state.fieldValues + (groupId to next.joinToString(MULTI_VALUE_SEPARATOR))
            )
        }
    }

    fun startSave() {
        val uri = sourceUri ?: return
        _uiState.update { it.copy(isProcessing = true, errorMessage = null) }

        viewModelScope.launch {
            val values = _uiState.value.fieldValues
            val result = withContext(Dispatchers.IO) { writeValues(uri, values) }
            result.fold(
                onSuccess = { file ->
                    pendingOutput = file
                    _uiState.update { it.copy(isProcessing = false, readyToSave = true) }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(isProcessing = false, errorMessage = getApplication<Application>().getString(PdfErrorMessages.WRITE_FAILED))
                    }
                }
            )
        }
    }

    private fun writeValues(uri: Uri, values: Map<String, String>): Result<File> {
        val context = getApplication<Application>()
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                PDDocument.load(input).use { document ->
                    val acroForm = document.documentCatalog.acroForm
                    if (acroForm != null) {
                        for (field in acroForm.fieldTree) {
                            if (field.widgets.isEmpty()) continue
                            val groupId = field.fullyQualifiedName ?: continue
                            val value = values[groupId] ?: continue
                            if (field.isReadOnly) continue
                            if (field is PDSignatureField) continue

                            if (field is PDChoice) {
                                val selected = value.split(MULTI_VALUE_SEPARATOR).filter { it.isNotEmpty() }
                                if (field.isMultiSelect) {
                                    field.setValue(selected)
                                } else {
                                    field.setValue(selected.firstOrNull() ?: "")
                                }
                            } else {
                                field.setValue(value)
                            }
                        }

                        try {
                            acroForm.refreshAppearances()
                            acroForm.flatten()
                        } catch (e: Exception) {
                            android.util.Log.w("FillForms", "Flattening failed; saving unflattened", e)
                        }
                    }
                    val outputFile = File(context.cacheDir, "filled_${UUID.randomUUID()}.pdf")
                    java.io.FileOutputStream(outputFile).use { out -> document.save(out) }
                    Result.success(outputFile)
                }
            } ?: Result.failure(IllegalStateException("Unable to open $uri"))
        } catch (e: Exception) {
            android.util.Log.w("FillForms", "Writing form values failed", e)
            Result.failure(e)
        }
    }

    fun onSaveLocationChosen(destination: Uri?) {
        val tempFile = pendingOutput
        if (destination == null || tempFile == null) {
            _uiState.update { it.copy(readyToSave = false) }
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
                val pageCount = _uiState.value.pages.size
                pendingOutput = null
                _uiState.update {
                    it.copy(readyToSave = false, savedResultUri = destination, savedFileName = fileName)
                }
                releasePages()
                recentsRepository.record(
                    uri = destination,
                    displayName = fileName,
                    sizeBytes = SafFileUtils.fileSize(context, destination),
                    pageCount = pageCount,
                    sourceLabel = "Fill Forms"
                )
            } else {
                _uiState.update {
                    it.copy(readyToSave = false, errorMessage = getApplication<Application>().getString(PdfErrorMessages.SAVE_FAILED_SINGLE))
                }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}

private fun com.tom_roush.pdfbox.pdmodel.common.PDRectangle.toPdfRect() =
    PdfRect(left = lowerLeftX, bottom = lowerLeftY, right = upperRightX, top = upperRightY)

private fun com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget.onValueOrNull(): String? {
    val states = appearance?.normalAppearance?.subDictionary?.keys ?: return null
    return states.map { it.name }.firstOrNull { it != "Off" }
}

private const val FLAG_PASSWORD = 1 shl 13

private fun PDTextField.hasFlag(flag: Int): Boolean =
    (cosObject.getInt("Ff", 0) and flag) != 0

private fun com.tom_roush.pdfbox.pdmodel.interactive.form.PDField.fieldLabel(fallback: String): String {
    alternateFieldName?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    val raw = partialName ?: fullyQualifiedName ?: return fallback
    return raw
        .replace(Regex("([a-z])([A-Z])"), "$1 $2")
        .replace(Regex("[_.\\-]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .lowercase()
        .ifEmpty { fallback }
}

const val LAZY_THRESHOLD_BYTES = 10L * 1024 * 1024

private const val RENDER_WIDTH_PX = 1080
