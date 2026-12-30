package com.trendoc.pdflite.ui.view

import androidx.compose.ui.res.pluralStringResource
import com.trendoc.pdflite.R
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.PointerEventPass
import com.trendoc.pdflite.ui.common.zoomedOffset
import kotlin.math.abs
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.trendoc.pdflite.ui.common.ErrorCard
import com.trendoc.pdflite.util.startActivitySafely
import com.trendoc.pdflite.util.SafFileUtils
import com.trendoc.pdflite.util.copyForSharing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewPdfScreen(
    initialUri: android.net.Uri?,
    onDone: () -> Unit,
    onExtractPage: (android.net.Uri) -> Unit = {},
    onCompress: (android.net.Uri) -> Unit = {},
    onFillForms: (android.net.Uri) -> Unit = {},
    onAddText: (android.net.Uri) -> Unit = {},
    viewModel: ViewPdfViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val resources = LocalResources.current

    val pickFileLauncher = rememberLauncherForActivityResult(
        contract = SafFileUtils.openSingleDocument
    ) { uri -> viewModel.onDocumentPicked(uri) }

    LaunchedEffect(initialUri) {
        if (initialUri != null) {
            viewModel.onDocumentPicked(initialUri)
        }
    }

    var selectedPageIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    val lazyListState = rememberLazyListState()
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val shareScope = rememberCoroutineScope()
    val shareDocument: () -> Unit = {
        uiState.sourceUri?.let { uri ->
            shareScope.launch {
                val copy = withContext(Dispatchers.IO) { copyForSharing(context, uri, uiState.fileName) }
                val shared = copy ?: uri
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, shared)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivitySafely(
                    Intent.createChooser(intent, resources.getString(R.string.common_share)),
                    resources.getString(R.string.common_no_app_to_share)
                )
            }
        }
    }
    val openedPageIndex = selectedPageIndex
    if (openedPageIndex != null && uiState.pageCount > 0) {
        PageDetailScreen(
            pageCount = uiState.pageCount,
            pageSizes = uiState.pageSizes,
            baseBitmapFor = { index ->
                viewModel.requestPage(index)
                viewModel.pageCache[index]
            },
            initialIndex = openedPageIndex,
            onClose = { selectedPageIndex = null },
            onShare = shareDocument,
            loadAtResolution = { index, targetLongestSidePx -> viewModel.renderPageAtResolution(index, targetLongestSidePx) }
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                title = { Text(uiState.fileName ?: stringResource(R.string.tool_view_pdf_label)) },
                actions = {
                    if (uiState.pageCount > 0) ShareButton(shareDocument)
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (uiState.pageCount > 0) {
                if (!isLandscape) {
                    EngineStatusStrip(pageCount = uiState.pageCount)
                }
                uiState.sourceUri?.let { uri ->
                    QuickActionRow(
                        onExtractPage = { onExtractPage(uri) },
                        onCompress = { onCompress(uri) },
                        onFillForms = if (uiState.hasFormFields) ({ onFillForms(uri) }) else null,
                        onAddText = { onAddText(uri) }
                    )
                }
            }

            uiState.errorMessage?.let { message ->
                ErrorCard(message = message, onRetry = { viewModel.clearError() })
            }

            if (uiState.isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (uiState.pageCount == 0) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Button(onClick = { pickFileLauncher.launch(arrayOf("application/pdf")) }) {
                        Text(stringResource(R.string.common_select_pdf))
                    }
                }
            } else {
                val listScale = remember { mutableStateOf(1f) }
                val listOffset = remember { mutableStateOf(Offset.Zero) }

                val listHighResCache = remember { mutableStateMapOf<Int, Bitmap>() }
                val listCachedResolution = remember { mutableStateMapOf<Int, Int>() }
                BoxWithConstraints(modifier = Modifier.weight(1f).clipToBounds()) {
                    val density = LocalDensity.current
                    val widthPx = with(density) { maxWidth.toPx() }
                    val heightPx = with(density) { maxHeight.toPx() }
                    val viewportLongestSidePx = maxOf(widthPx, heightPx)

                    fun clampListOffset(o: Offset, scale: Float): Offset {
                        val bx = (widthPx * (scale - 1f) / 2f).coerceAtLeast(0f)
                        val by = (heightPx * (scale - 1f) / 2f).coerceAtLeast(0f)
                        return Offset(o.x.coerceIn(-bx, bx), o.y.coerceIn(-by, by))
                    }

                    val listScaleBucket = (listScale.value * 4).roundToInt()
                    LaunchedEffect(listScaleBucket) {
                        snapshotFlow { lazyListState.firstVisibleItemIndex }.collectLatest {
                            if (listScale.value <= 1f) return@collectLatest
                            delay(250)
                            val target = (viewportLongestSidePx * listScale.value).roundToInt().coerceIn(1100, 4500)
                            val visibleIndices = lazyListState.layoutInfo.visibleItemsInfo.map { it.index }
                            for (index in visibleIndices) {
                                val cached = listCachedResolution[index] ?: 0
                                if (target > (cached * 1.15f).roundToInt()) {
                                    val bitmap = viewModel.renderPageAtResolution(index, target)
                                    if (bitmap != null) {
                                        if (listHighResCache.size >= 6) {
                                            listHighResCache.keys.firstOrNull { it !in visibleIndices }?.let { evictKey ->
                                                listHighResCache.remove(evictKey)?.recycle()
                                                listCachedResolution.remove(evictKey)
                                            }
                                        }
                                        listHighResCache[index] = bitmap
                                        listCachedResolution[index] = target
                                    }
                                }
                            }
                        }
                    }

                    LazyColumn(
                        state = lazyListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(widthPx, heightPx) {
                                val slop = viewConfiguration.touchSlop
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    var travel = Offset.Zero
                                    var panning: Boolean? = null
                                    do {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val scale = listScale.value
                                        if (event.changes.count { it.pressed } > 1) {
                                            val newScale = (scale * event.calculateZoom()).coerceIn(1f, 3f)
                                            val focus = event.calculateCentroid(useCurrent = false)
                                            val moved = zoomedOffset(
                                                listOffset.value,
                                                event.calculatePan(),
                                                if (focus.isSpecified) focus - Offset(widthPx / 2f, heightPx / 2f) else Offset.Unspecified,
                                                scale,
                                                newScale
                                            )
                                            listOffset.value = clampListOffset(
                                                if (newScale <= 1f) Offset.Zero else moved,
                                                newScale
                                            )
                                            listScale.value = newScale
                                            panning = true
                                            event.changes.forEach { change ->
                                                if (change.positionChanged()) change.consume()
                                            }
                                        } else if (scale > 1f) {
                                            val pan = event.calculatePan()
                                            if (panning == null) {
                                                travel += pan
                                                if (travel.getDistance() > slop) {
                                                    val horizontal = abs(travel.x) > abs(travel.y)
                                                    val atEnd = if (travel.y > 0f) {
                                                        !lazyListState.canScrollBackward
                                                    } else {
                                                        !lazyListState.canScrollForward
                                                    }
                                                    panning = horizontal || atEnd
                                                }
                                            }
                                            if (panning == true) {
                                                listOffset.value = clampListOffset(listOffset.value + pan, scale)
                                                event.changes.forEach { change ->
                                                    if (change.positionChanged()) change.consume()
                                                }
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })
                                }
                            }
                            .graphicsLayer(
                                scaleX = listScale.value,
                                scaleY = listScale.value,
                                translationX = listOffset.value.x,
                                translationY = listOffset.value.y
                            ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(uiState.pageCount, key = { index -> index }) { index ->
                            viewModel.requestPage(index)
                            val page = viewModel.pageCache[index]
                            val pageSize = uiState.pageSizes.getOrNull(index)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    stringResource(R.string.view_page_badge, index + 1),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(role = Role.Button) { selectedPageIndex = index },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0x14191C1E)),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                                ) {
                                    val bitmap = listHighResCache[index] ?: page
                                    if (bitmap != null) {
                                        Image(
                                            bitmap = bitmap.asImageBitmap(),
                                            contentDescription = stringResource(R.string.common_page_of, index + 1, uiState.pageCount),
                                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio((pageSize?.aspectRatio ?: DEFAULT_PAGE_ASPECT).coerceAtLeast(0.1f))
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (listScale.value != 1f) {
                        FilledTonalButton(
                            onClick = { listScale.value = 1f; listOffset.value = Offset.Zero },
                            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                        ) {
                            Text(stringResource(R.string.view_reset_zoom_percent, (listScale.value * 100).roundToInt()))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionRow(
    onExtractPage: () -> Unit,
    onCompress: () -> Unit,
    onFillForms: (() -> Unit)?,
    onAddText: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        QuickActionChip(text = stringResource(R.string.view_chip_extract_page), icon = Icons.AutoMirrored.Filled.KeyboardArrowRight, onClick = onExtractPage)
        QuickActionChip(text = stringResource(R.string.tool_compress_label), icon = Icons.Filled.Compress, onClick = onCompress)
        if (onFillForms != null) {
            QuickActionChip(text = stringResource(R.string.tool_fill_forms_label), icon = Icons.Filled.EditNote, onClick = onFillForms)
        }
        QuickActionChip(text = stringResource(R.string.tool_add_text_label), icon = Icons.Filled.TextFields, onClick = onAddText)
    }
}

@Composable
private fun QuickActionChip(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun EngineStatusStrip(pageCount: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.tertiaryContainer)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            stringResource(R.string.view_offline_badge),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer
        )
        Text(
            pluralStringResource(R.plurals.page_count, pageCount, pageCount),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageDetailScreen(
    pageCount: Int,
    pageSizes: List<PdfPageSize>,
    baseBitmapFor: (Int) -> Bitmap?,
    initialIndex: Int,
    onClose: () -> Unit,
    onShare: () -> Unit,
    loadAtResolution: suspend (index: Int, targetLongestSidePx: Int) -> Bitmap?
) {
    val lastIndex = pageCount - 1
    var currentIndex by rememberSaveable { mutableStateOf(initialIndex) }
    var presentationMode by rememberSaveable { mutableStateOf(false) }
    var showPageNavigator by rememberSaveable { mutableStateOf(false) }

    val basePage = baseBitmapFor(currentIndex)
    val scaleState = remember(currentIndex) { mutableStateOf(1f) }
    val offsetState = remember(currentIndex) { mutableStateOf(Offset.Zero) }

    val highResCache = remember { mutableStateMapOf<Int, Bitmap>() }
    val cachedResolution = remember { mutableStateMapOf<Int, Int>() }
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val viewportLongestSidePx = with(density) {
        maxOf(configuration.screenWidthDp.dp.toPx(), configuration.screenHeightDp.dp.toPx())
    }
    val scaleBucket = (scaleState.value * 4).roundToInt()
    LaunchedEffect(currentIndex, scaleBucket) {
        val target = (viewportLongestSidePx * scaleState.value).roundToInt().coerceIn(1100, 4500)
        val cached = cachedResolution[currentIndex] ?: 0
        if (target > (cached * 1.15f).roundToInt()) {
            delay(250)
            val bitmap = loadAtResolution(currentIndex, target)
            if (bitmap != null) {
                if (highResCache.size >= 3) {
                    highResCache.keys.firstOrNull { it != currentIndex }?.let { evictKey ->
                        highResCache.remove(evictKey)?.recycle()
                        cachedResolution.remove(evictKey)
                    }
                }
                highResCache[currentIndex] = bitmap
                cachedResolution[currentIndex] = target
            }
        }
    }
    val displayBitmap = highResCache[currentIndex] ?: basePage

    Scaffold(
        topBar = {
            if (!presentationMode) {
                TopAppBar(
                    title = { Text(stringResource(R.string.common_position, currentIndex + 1, pageCount)) },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                        }
                    },
                    actions = {
                        IconButton(onClick = { currentIndex-- }, enabled = currentIndex > 0) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.common_previous_page))
                        }
                        IconButton(onClick = { currentIndex++ }, enabled = currentIndex < lastIndex) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.common_next_page))
                        }
                        IconButton(onClick = { presentationMode = true }) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.view_pdf_presentation_mode))
                        }
                        ShareButton(onShare)
                    }
                )
            }
        },
        bottomBar = {
            if (!presentationMode) {
                PageNavigatorBar(
                    currentIndex = currentIndex,
                    pageCount = pageCount,
                    expanded = showPageNavigator,
                    onToggleExpanded = { showPageNavigator = !showPageNavigator },
                    onJumpTo = { index -> currentIndex = index.coerceIn(0, lastIndex) },
                    thumbnailFor = { index -> baseBitmapFor(index) },
                    aspectRatioFor = { index -> pageSizes.getOrNull(index)?.aspectRatio ?: DEFAULT_PAGE_ASPECT }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            if (displayBitmap != null) {
                ZoomableFullPage(
                    bitmap = displayBitmap.asImageBitmap(),
                    scaleState = scaleState,
                    offsetState = offsetState,
                    modifier = Modifier.fillMaxSize().padding(if (presentationMode) PaddingValues(0.dp) else innerPadding),
                    onSwipeNext = { if (currentIndex < lastIndex) currentIndex++ },
                    onSwipePrevious = { if (currentIndex > 0) currentIndex-- },
                    onTap = { if (presentationMode) presentationMode = false }
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (presentationMode) PaddingValues(0.dp) else innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            if (!presentationMode) {
                ZoomControlPanel(
                    scale = scaleState.value,
                    onZoomIn = {
                        val newScale = (scaleState.value + 0.5f).coerceIn(1f, 5f)
                        offsetState.value = offsetState.value * (newScale / scaleState.value)
                        scaleState.value = newScale
                    },
                    onZoomOut = {
                        val newScale = (scaleState.value - 0.5f).coerceIn(1f, 5f)
                        offsetState.value = if (newScale <= 1f) Offset.Zero else offsetState.value * (newScale / scaleState.value)
                        scaleState.value = newScale
                    },
                    onReset = { scaleState.value = 1f; offsetState.value = Offset.Zero },
                    modifier = Modifier.align(Alignment.CenterEnd).padding(16.dp)
                )
            }
            if (presentationMode) {
                IconButton(
                    onClick = { presentationMode = false },
                    modifier = Modifier.padding(8.dp)
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.view_pdf_exit_presentation_mode),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoomControlPanel(
    scale: Float,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onZoomIn, enabled = scale < 5f) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.common_zoom_in))
            }
            Text(
                stringResource(R.string.common_percent, (scale * 100).roundToInt()),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            IconButton(onClick = onZoomOut, enabled = scale > 1f) {
                Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.common_zoom_out))
            }
            IconButton(onClick = onReset) {
                Icon(Icons.Filled.FitScreen, contentDescription = stringResource(R.string.view_pdf_reset_zoom))
            }
        }
    }
}

@Composable
private fun PageNavigatorBar(
    currentIndex: Int,
    pageCount: Int,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onJumpTo: (Int) -> Unit,
    thumbnailFor: (Int) -> Bitmap?,
    aspectRatioFor: (Int) -> Float
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onToggleExpanded)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.view_pdf_page_navigator), style = MaterialTheme.typography.labelMedium)
                Text(
                    stringResource(R.string.common_position, currentIndex + 1, pageCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (expanded) {
                Slider(
                    value = currentIndex.toFloat(),
                    onValueChange = { onJumpTo(it.roundToInt()) },
                    valueRange = 0f..(pageCount - 1).coerceAtLeast(0).toFloat(),
                    steps = (pageCount - 2).coerceAtLeast(0),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(pageCount) { index ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    width = if (index == currentIndex) 2.dp else 1.dp,
                                    color = if (index == currentIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable(role = Role.Button) { onJumpTo(index) }
                        ) {
                            val thumb = thumbnailFor(index)
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = stringResource(R.string.common_page_number, index + 1),
                                    modifier = Modifier.size(56.dp)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .height(56.dp)
                                        .aspectRatio(aspectRatioFor(index).coerceAtLeast(0.1f))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomableFullPage(
    bitmap: ImageBitmap,
    scaleState: androidx.compose.runtime.MutableState<Float>,
    offsetState: androidx.compose.runtime.MutableState<Offset>,
    modifier: Modifier = Modifier,
    onSwipeNext: () -> Unit = {},
    onSwipePrevious: () -> Unit = {},
    onTap: () -> Unit = {}
) {
    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }

        val fit = minOf(widthPx / bitmap.width, heightPx / bitmap.height)
        val pageWidthPx = bitmap.width * fit
        val pageHeightPx = bitmap.height * fit

        fun clamp(o: Offset, scale: Float): Offset {
            val bx = ((pageWidthPx * scale - widthPx) / 2f).coerceAtLeast(0f)
            val by = ((pageHeightPx * scale - heightPx) / 2f).coerceAtLeast(0f)
            return Offset(o.x.coerceIn(-bx, bx), o.y.coerceIn(-by, by))
        }

        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(scaleState, offsetState, widthPx, heightPx, pageWidthPx, pageHeightPx) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var swipeAccumX = 0f
                        var zoomedSwipeAccumX = 0f
                        do {
                            val event = awaitPointerEvent()
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val isMultitouch = event.changes.size > 1
                            val scale = scaleState.value
                            if (isMultitouch || scale > 1f) {
                                val newScale = (scale * zoomChange).coerceIn(1f, 5f)
                                val focus = event.calculateCentroid(useCurrent = false)
                                val moved = zoomedOffset(
                                    offsetState.value,
                                    panChange,
                                    if (focus.isSpecified) focus - Offset(widthPx / 2f, heightPx / 2f) else Offset.Unspecified,
                                    scale,
                                    newScale
                                )
                                val rawTarget = if (newScale <= 1f) Offset.Zero else moved
                                val clamped = clamp(rawTarget, newScale)
                                if (!isMultitouch && newScale > 1f) {
                                    zoomedSwipeAccumX += rawTarget.x - clamped.x
                                }
                                offsetState.value = clamped
                                scaleState.value = newScale
                            } else {
                                swipeAccumX += panChange.x
                            }
                            event.changes.forEach { change ->
                                if (change.positionChanged()) change.consume()
                            }
                        } while (event.changes.any { it.pressed })

                        val threshold = widthPx * 0.15f
                        if (scaleState.value <= 1f) {
                            when {
                                swipeAccumX <= -threshold -> onSwipeNext()
                                swipeAccumX >= threshold -> onSwipePrevious()
                            }
                        } else {
                            when {
                                zoomedSwipeAccumX <= -threshold -> onSwipeNext()
                                zoomedSwipeAccumX >= threshold -> onSwipePrevious()
                            }
                        }
                    }
                }
                .pointerInput(scaleState, offsetState, widthPx, heightPx, pageWidthPx, pageHeightPx) {
                    detectTapGestures(
                        onTap = { onTap() },
                        onDoubleTap = { position ->
                            if (scaleState.value > 1f) {
                                scaleState.value = 1f
                                offsetState.value = Offset.Zero
                            } else {
                                val focus = position - Offset(widthPx / 2f, heightPx / 2f)
                                offsetState.value = clamp(zoomedOffset(Offset.Zero, Offset.Zero, focus, 1f, 2.5f), 2.5f)
                                scaleState.value = 2.5f
                            }
                        }
                    )
                }
                .graphicsLayer(
                    scaleX = scaleState.value,
                    scaleY = scaleState.value,
                    translationX = offsetState.value.x,
                    translationY = offsetState.value.y
                )
        )
    }
}

private const val DEFAULT_PAGE_ASPECT = 612f / 792f

@Composable
private fun ShareButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.common_share))
    }
}
