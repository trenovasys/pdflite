package com.trendoc.pdflite.ui.capture

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.dp
import com.trendoc.pdflite.R
import com.trendoc.pdflite.documents.CaptureDocument
import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.documents.findMatches
import com.trendoc.pdflite.ui.common.ZoomPanBox
import com.trendoc.pdflite.ui.common.rememberZoomPanState
import java.io.File

private const val UNCERTAIN_BELOW = 0.7f

private val doubtColor = Color(0x66FFB300)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PageEditor(
    draft: String,
    onDraftChange: (String) -> Unit,
    pageText: PageText?,
    image: File,
    onCancel: () -> Unit,
    onSave: () -> Unit
) {
    val recognized = pageText?.recognized.orEmpty()
    val marked = remember(pageText, draft) { pageText?.uncertainRanges(UNCERTAIN_BELOW, draft).orEmpty() }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onSave) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                title = { Text(stringResource(R.string.capture_edit_text)) },
                actions = {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.scan_crop_cancel)) }
                    TextButton(onClick = onSave) { Text(stringResource(R.string.capture_rename_confirm)) }
                }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding).imePadding()) {
            if (!WindowInsets.isImeVisible) {
                ZoomPanBox(state = rememberZoomPanState(), modifier = Modifier.weight(0.4f).fillMaxWidth()) {
                    PageImage(file = image, maxSide = 1600, contentDescription = null, modifier = Modifier.fillMaxSize())
                }
            }
            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                visualTransformation = VisualTransformation { original ->
                    val shown = buildAnnotatedString {
                        append(original)
                        marked.filter { it.last < original.length }.forEach { range ->
                            addStyle(SpanStyle(background = doubtColor), range.first, range.last + 1)
                        }
                    }
                    TransformedText(shown, OffsetMapping.Identity)
                },
                modifier = Modifier.weight(0.6f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            )
            if (draft != recognized) {
                TextButton(onClick = { onDraftChange(recognized) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(stringResource(R.string.capture_restore_text))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextReader(
    document: CaptureDocument,
    texts: Map<String, PageText>,
    pageFile: (String) -> File,
    onSaveEdit: (String, String) -> Unit,
    onClose: () -> Unit
) {

    var pageIndex by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var matchIndex by rememberSaveable { mutableIntStateOf(0) }

    val pageTexts = remember(document, texts) { document.pages.map { texts[it.id]?.text.orEmpty() } }
    val matches = remember(pageTexts, query) { findMatches(pageTexts, query) }
    val current = matches.getOrNull(matchIndex.coerceIn(0, maxOf(0, matches.lastIndex)))
    val index = pageIndex.coerceIn(0, maxOf(0, document.pages.lastIndex))
    val page = document.pages.getOrNull(index) ?: return
    val text = pageTexts[index]
    val clipboard = LocalClipboardManager.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var draft by rememberSaveable { mutableStateOf("") }
    val editing = editingId == page.id
    val pageText = texts[page.id]

    fun finishEdit(save: Boolean) {
        if (save) editingId?.let { onSaveEdit(it, draft) }
        editingId = null
    }

    BackHandler { if (editing) finishEdit(true) else onClose() }

    if (editing) {
        PageEditor(
            draft = draft,
            onDraftChange = { draft = it },
            pageText = pageText,
            image = pageFile(page.id),
            onCancel = { finishEdit(false) },
            onSave = { finishEdit(true) }
        )
        return
    }

    val uncertain = remember(pageText) { pageText?.uncertainRanges(UNCERTAIN_BELOW).orEmpty() }

    fun show(match: Int) {
        if (matches.isEmpty()) return
        matchIndex = (match + matches.size) % matches.size
        pageIndex = matches[matchIndex].page
    }

    LaunchedEffect(query) {
        matchIndex = 0
        matches.firstOrNull()?.let { pageIndex = it.page }
    }

    val highlight = MaterialTheme.colorScheme.primary
    val annotated = buildAnnotatedString {
        append(text.replace('\t', '\u2003'))
        pageText?.takeIf { it.text == text }?.headings?.forEach { range ->
            addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 1.2.em), range.first, range.last + 1)
        }
        uncertain.forEach { range ->
            addStyle(SpanStyle(background = doubtColor), range.first, range.last + 1)
        }
        matches.filter { it.page == index }.forEach { match ->
            val alpha = if (match == current) 0.45f else 0.18f
            addStyle(SpanStyle(background = highlight.copy(alpha = alpha)), match.start, match.start + query.length)
        }
    }

    val image: @Composable (Modifier) -> Unit = { modifier ->
        ZoomPanBox(state = rememberZoomPanState(), modifier = modifier) {
            PageImage(file = pageFile(page.id), maxSide = 1600, contentDescription = null, modifier = Modifier.fillMaxSize())
        }
    }

    val body: @Composable (Modifier) -> Unit = { modifier ->
        val scroll = rememberScrollState()
        var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
        LaunchedEffect(current, layout) {
            val result = layout ?: return@LaunchedEffect
            if (current != null && current.page == index && current.start < result.layoutInput.text.length) {
                scroll.animateScrollTo(result.getLineTop(result.getLineForOffset(current.start)).toInt())
            }
        }
        LaunchedEffect(index) { scroll.scrollTo(0) }
        SelectionContainer(modifier = modifier) {
            Column(modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp)) {
                if (text.isEmpty()) {
                    Text(
                        stringResource(if (page.id in texts) R.string.capture_no_text else R.string.capture_not_read),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    if (uncertain.isNotEmpty()) {
                        Text(
                            stringResource(R.string.capture_check_marked),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    Text(annotated, style = MaterialTheme.typography.bodyLarge, onTextLayout = { layout = it })
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                title = { Text(document.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    IconButton(
                        onClick = {
                            draft = text
                            editingId = page.id
                        },
                        enabled = pageText != null
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.capture_edit_text))
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text(stringResource(R.string.capture_search)) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.capture_search_clear))
                            }
                        }
                    }
                )
                if (query.isNotBlank()) {
                    Text(
                        if (matches.isEmpty()) "0/0" else "${matchIndex + 1}/${matches.size}",
                        modifier = Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                    IconButton(onClick = { show(matchIndex - 1) }, enabled = matches.isNotEmpty()) {
                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.capture_search_previous))
                    }
                    IconButton(onClick = { show(matchIndex + 1) }, enabled = matches.isNotEmpty()) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.capture_search_next))
                    }
                }
            }
            if (isLandscape) {
                Row(modifier = Modifier.weight(1f)) {
                    image(Modifier.weight(1f).fillMaxHeight())
                    body(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                image(Modifier.weight(0.4f).fillMaxWidth())
                body(Modifier.weight(0.6f).fillMaxWidth())
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { pageIndex = index - 1 }, enabled = index > 0) {
                    Text(stringResource(R.string.capture_previous_page))
                }
                Text("${index + 1} / ${document.pages.size}", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { pageIndex = index + 1 }, enabled = index < document.pages.lastIndex) {
                    Text(stringResource(R.string.capture_next_page))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                TextButton(onClick = { clipboard.setText(AnnotatedString(text)) }, enabled = text.isNotEmpty()) {
                    Text(stringResource(R.string.capture_copy_page))
                }
                TextButton(
                    onClick = { clipboard.setText(AnnotatedString(pageTexts.filter { it.isNotEmpty() }.joinToString("\n\n"))) },
                    enabled = pageTexts.any { it.isNotEmpty() }
                ) {
                    Text(stringResource(R.string.capture_copy_all))
                }
            }
        }
    }
}
