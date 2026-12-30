package com.trendoc.pdflite.ui.capture

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.trendoc.pdflite.R
import com.trendoc.pdflite.documents.CaptureDocument
import com.trendoc.pdflite.documents.CapturePage
import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.export.PdfStyle
import com.trendoc.pdflite.export.readsClearly
import com.trendoc.pdflite.ui.common.ErrorCard
import com.trendoc.pdflite.ui.common.GradientButton
import com.trendoc.pdflite.ui.common.InfoBanner
import com.trendoc.pdflite.ui.common.ResultScreen
import com.trendoc.pdflite.ui.common.ZoomPanBox
import com.trendoc.pdflite.ui.common.rememberDragReorderState
import com.trendoc.pdflite.ui.common.rememberZoomPanState
import com.trendoc.pdflite.ui.scan.CropEditor
import com.trendoc.pdflite.util.CameraCaptureUtils
import com.trendoc.pdflite.util.SafFileUtils

private val rowHeight = 112.dp
private val rowSpacing = 8.dp

private enum class PageAction { ADJUST, RETAKE, DELETE }

@Composable
private fun PdfStyleDialog(onDismiss: () -> Unit, onChoose: (PdfStyle) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.common_save_pdf)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple(PdfStyle.EXACT, R.string.capture_pdf_exact, R.string.capture_pdf_exact_detail),
                    Triple(PdfStyle.CLEAN, R.string.capture_pdf_clean, R.string.capture_pdf_clean_detail),
                    Triple(PdfStyle.TYPED, R.string.capture_pdf_typed, R.string.capture_pdf_typed_detail)
                ).forEach { (style, title, detail) ->
                    Card(onClick = { onChoose(style) }, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(detail), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.scan_crop_cancel)) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureScreen(
    onDone: () -> Unit,
    viewModel: CaptureViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    var pendingPhoto by rememberSaveable { mutableStateOf<Uri?>(null) }
    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingPhoto
        pendingPhoto = null
        if (uri != null) {
            if (success) viewModel.onPhotoTaken(uri) else CameraCaptureUtils.deleteIfCapture(context, uri)
        }
    }

    fun openCamera() {
        val uri = CameraCaptureUtils.newCaptureUri(context)
        pendingPhoto = uri
        photoLauncher.launch(uri)
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openCamera() else viewModel.onCameraDenied()
    }

    fun takePhoto(replacePageId: String?) {
        viewModel.onCaptureRequested(replacePageId)
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) openCamera() else permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        viewModel.onImagesPicked(uris)
    }

    val pdfImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        viewModel.onPdfPicked(it)
    }

    val pdfLauncher = rememberLauncherForActivityResult(SafFileUtils.createDocument) { viewModel.exportPdf(it) }
    var choosingPdf by rememberSaveable { mutableStateOf(false) }

    val savedPdf = uiState.savedPdfUri
    if (savedPdf != null) {
        ResultScreen(fileName = uiState.savedPdfName, resultUri = savedPdf, onDone = viewModel::onPdfShown)
        return
    }

    val cropImage = uiState.cropImage
    if (cropImage != null) {
        CropEditor(
            image = cropImage,
            isBusy = uiState.isBusy,
            onRotate = viewModel::onCropRotate,
            onCancel = viewModel::onCropCancelled,
            onConfirm = viewModel::onCropConfirmed,
            initialCorners = uiState.cropCorners,
            initialBrightness = uiState.cropBrightness,
            detectedCorners = uiState.cropDetected,
            enhancement = uiState.cropEnhancement,
            onEnhancement = viewModel::onEnhancement
        )
        return
    }

    val document = uiState.current
    var showText by rememberSaveable(document?.id) { mutableStateOf(false) }
    if (showText && document != null) {
        TextReader(
            document = document,
            texts = uiState.texts,
            pageFile = { viewModel.pageFile(document.id, it) },
            onSaveEdit = viewModel::saveEdit,
            onClose = { showText = false }
        )
        return
    }

    BackHandler(enabled = document != null, onBack = viewModel::closeDocument)

    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { if (document != null) viewModel.closeDocument() else onDone() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                title = {
                    Text(
                        document?.name ?: stringResource(R.string.tool_capture_label),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    if (document != null) {
                        IconButton(onClick = { renaming = true }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.capture_rename))
                        }
                        IconButton(onClick = { deleting = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.capture_delete))
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        val modifier = Modifier.fillMaxSize().padding(innerPadding)
        val addControls: @Composable () -> Unit = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                uiState.errorMessage?.let { ErrorCard(message = it, onRetry = { takePhoto(null) }) }
                val importing = uiState.importing
                if (importing != null) {
                    Text(
                        stringResource(R.string.capture_importing, importing.first, importing.second),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    LinearProgressIndicator(
                        progress = { (importing.first - 1f) / importing.second.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = viewModel::cancelImport) { Text(stringResource(R.string.scan_crop_cancel)) }
                } else if (uiState.isBusy) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.common_processing), style = MaterialTheme.typography.bodySmall)
                } else {
                    GradientButton(
                        text = stringResource(if (document == null) R.string.capture_new_photo else R.string.capture_add_photo),
                        onClick = { takePhoto(null) }
                    )
                    OutlinedButton(onClick = { importLauncher.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.capture_import))
                    }
                    OutlinedButton(
                        onClick = { pdfImportLauncher.launch(arrayOf("application/pdf")) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.capture_import_pdf))
                    }
                }
            }
        }
        if (document == null) {
            Library(uiState, viewModel, addControls, modifier)
        } else {
            Pages(document, uiState.texts, viewModel, ::takePhoto, addControls, modifier) {
                ReadControls(
                    document,
                    uiState,
                    viewModel::readText,
                    viewModel::cancelReading,
                    { showText = true },
                    { choosingPdf = true }
                )
            }
        }
    }

    if (choosingPdf && document != null) {
        PdfStyleDialog(onDismiss = { choosingPdf = false }) { style ->
            choosingPdf = false
            viewModel.onPdfStyleChosen(style)
            val suffix = when (style) {
                PdfStyle.EXACT -> ""
                PdfStyle.CLEAN -> " clean"
                PdfStyle.TYPED -> " typed"
            }
            pdfLauncher.launch(document.name.replace(Regex("[\\\\/:*?\"<>|]"), "-") + suffix + ".pdf")
        }
    }

    if (renaming && document != null) {
        RenameDialog(
            current = document.name,
            onDismiss = { renaming = false },
            onConfirm = {
                viewModel.rename(it)
                renaming = false
            }
        )
    }

    if (deleting && document != null) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.capture_delete)) },
            text = { Text(stringResource(R.string.capture_delete_message, document.name)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    viewModel.deleteDocument()
                }) { Text(stringResource(R.string.capture_delete_confirm), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.scan_crop_cancel)) }
            }
        )
    }
}

@Composable
private fun Library(
    uiState: CaptureUiState,
    viewModel: CaptureViewModel,
    addControls: @Composable () -> Unit,
    modifier: Modifier
) {
    val documents = uiState.searchResults ?: uiState.documents
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(rowSpacing)
    ) {
        item { InfoBanner(stringResource(R.string.capture_intro)) }
        item { addControls() }
        if (uiState.documents.isNotEmpty()) {
            item {
                Text(stringResource(R.string.capture_saved), style = MaterialTheme.typography.titleMedium)
            }
            item {
                OutlinedTextField(
                    value = uiState.libraryQuery,
                    onValueChange = viewModel::search,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.capture_search_library)) }
                )
            }
            if (documents.isEmpty()) {
                item { Text(stringResource(R.string.capture_no_results), style = MaterialTheme.typography.bodyMedium) }
            }
        }
        items(documents, key = { it.id }) { document ->
            Card(
                onClick = { viewModel.openDocument(document.id) },
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    document.pages.firstOrNull()?.let { page ->
                        PageImage(
                            file = viewModel.pageFile(document.id, page.id),
                            maxSide = 240,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Column {
                        Text(document.name, style = MaterialTheme.typography.titleSmall)
                        val date = DateUtils.formatDateTime(
                            LocalContext.current,
                            document.createdAt,
                            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH
                        )
                        val count = pluralStringResource(R.plurals.page_count, document.pages.size, document.pages.size)
                        Text(
                            "$date • $count",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Pages(
    document: CaptureDocument,
    texts: Map<String, PageText>,
    viewModel: CaptureViewModel,
    takePhoto: (String?) -> Unit,
    addControls: @Composable () -> Unit,
    modifier: Modifier,
    readControls: @Composable () -> Unit
) {
    var previewId by rememberSaveable(document.id) { mutableStateOf<String?>(null) }
    var pending by remember(document.id) { mutableStateOf<Pair<PageAction, CapturePage>?>(null) }

    fun perform(action: PageAction, page: CapturePage) {
        when (action) {
            PageAction.ADJUST -> viewModel.onAdjust(page)
            PageAction.RETAKE -> takePhoto(page.id)
            PageAction.DELETE -> viewModel.removePage(page.id)
        }
    }

    fun request(action: PageAction, page: CapturePage) {
        if (action == PageAction.DELETE || texts[page.id]?.edited != null) pending = action to page else perform(action, page)
    }
    val stepPx = with(LocalDensity.current) { (rowHeight + rowSpacing).toPx() }
    val count by rememberUpdatedState(document.pages.size)
    val dragState = rememberDragReorderState(
        rowHeightPx = { stepPx },
        itemCount = { count },
        onMove = viewModel::movePage
    )

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(rowSpacing)
    ) {
        item { readControls() }
        itemsIndexed(document.pages, key = { _, page -> page.id }) { index, page ->
            val currentIndex by rememberUpdatedState(index)
            val dragging = dragState.draggingIndex == index
            PageRow(
                number = index + 1,
                page = page,
                documentId = document.id,
                viewModel = viewModel,
                modifier = Modifier
                    .graphicsLayer { translationY = if (dragging) dragState.dragOffsetPx else 0f }
                    .zIndex(if (dragging) 1f else 0f),
                handle = Modifier.pointerInput(page.id) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { dragState.onDragStart(currentIndex) },
                        onDrag = { change, amount ->
                            change.consume()
                            dragState.onDrag(amount.y)
                        },
                        onDragEnd = { dragState.onDragEnd() },
                        onDragCancel = { dragState.onDragEnd() }
                    )
                },
                onOpen = { previewId = page.id },
                onAction = { request(it, page) }
            )
        }
        item { addControls() }
        item {
            Text(
                stringResource(R.string.capture_storage_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    pending?.let { (action, page) ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = {
                Text(
                    stringResource(
                        if (action == PageAction.DELETE) R.string.capture_delete_page else R.string.capture_replace_page
                    )
                )
            },
            text = {
                Text(
                    stringResource(
                        if (action == PageAction.DELETE) R.string.capture_delete_page_message else R.string.capture_replace_page_message
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    perform(action, page)
                }) {
                    Text(
                        stringResource(
                            if (action == PageAction.DELETE) R.string.capture_delete_confirm else R.string.capture_continue
                        )
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(stringResource(R.string.scan_crop_cancel)) }
            }
        )
    }

    previewId?.let { id ->
        PagePreview(
            pageId = id,
            documentId = document.id,
            viewModel = viewModel,
            onDismiss = { previewId = null }
        )
    }
}

@Composable
private fun PageRow(
    number: Int,
    page: CapturePage,
    documentId: String,
    viewModel: CaptureViewModel,
    modifier: Modifier,
    handle: Modifier,
    onOpen: () -> Unit,
    onAction: (PageAction) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Card(
        modifier = modifier.fillMaxWidth().height(rowHeight),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(handle.size(40.dp), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.DragHandle,
                    contentDescription = stringResource(R.string.common_drag_to_reorder),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            PageImage(
                file = viewModel.pageFile(documentId, page.id),
                maxSide = 320,
                contentDescription = stringResource(R.string.common_page_number, number),
                modifier = Modifier.size(96.dp).clickable(onClick = onOpen)
            )
            Text(
                stringResource(R.string.common_page_number, number),
                modifier = Modifier.weight(1f).clickable(onClick = onOpen),
                style = MaterialTheme.typography.titleSmall
            )
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.capture_page_options))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.capture_adjust)) }, onClick = {
                        menuOpen = false
                        onAction(PageAction.ADJUST)
                    })
                    DropdownMenuItem(text = { Text(stringResource(R.string.capture_retake)) }, onClick = {
                        menuOpen = false
                        onAction(PageAction.RETAKE)
                    })
                    DropdownMenuItem(text = { Text(stringResource(R.string.capture_delete_page)) }, onClick = {
                        menuOpen = false
                        onAction(PageAction.DELETE)
                    })
                }
            }
        }
    }
}

@Composable
private fun PagePreview(pageId: String, documentId: String, viewModel: CaptureViewModel, onDismiss: () -> Unit) {
    var showOriginal by rememberSaveable { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
                val file = if (showOriginal) viewModel.originalFile(pageId) else viewModel.pageFile(documentId, pageId)
                ZoomPanBox(state = rememberZoomPanState(), modifier = Modifier.fillMaxWidth().weight(1f)) {
                    PageImage(file = file, maxSide = 2000, contentDescription = null, modifier = Modifier.fillMaxSize())
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = { showOriginal = !showOriginal }) {
                        Text(stringResource(if (showOriginal) R.string.capture_show_page else R.string.capture_show_original))
                    }
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.capture_close)) }
                }
            }
        }
    }
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.capture_rename)) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.capture_rename_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.scan_crop_cancel)) }
        }
    )
}

@Composable
private fun ReadControls(
    document: CaptureDocument,
    uiState: CaptureUiState,
    onRead: () -> Unit,
    onCancel: () -> Unit,
    onView: () -> Unit,
    onSavePdf: () -> Unit
) {
    val reviewPages = document.pages.mapIndexedNotNull { index, page ->
        val text = uiState.texts[page.id]
        if (text != null && !readsClearly(text)) index + 1 else null
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (reviewPages.isNotEmpty()) {
            InfoBanner(stringResource(R.string.capture_review_pages, reviewPages.joinToString(", ")))
        }
        if (uiState.readFailed) {
            ErrorCard(message = stringResource(R.string.capture_read_failed), onRetry = onRead)
        }
        val reading = uiState.readingPage
        if (reading != null) {
            Text(
                stringResource(R.string.capture_reading, reading, document.pages.size),
                style = MaterialTheme.typography.bodyMedium
            )
            LinearProgressIndicator(
                progress = { (reading - 1f) / document.pages.size.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth()
            )
            Text(stringResource(R.string.capture_reading_background), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onCancel) { Text(stringResource(R.string.scan_crop_cancel)) }
        } else {
            if (document.pages.any { it.id !in uiState.texts }) {
                GradientButton(text = stringResource(R.string.capture_read), onClick = onRead)
            }
            if (document.pages.any { it.id in uiState.texts }) {
                OutlinedButton(onClick = onView, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.capture_view_text))
                }
            }
            if (!uiState.isBusy && document.pages.isNotEmpty()) {
                OutlinedButton(onClick = onSavePdf, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.common_save_pdf))
                }
            }
        }
    }
}
