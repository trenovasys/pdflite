package com.trendoc.pdflite.ui.capture

import com.trendoc.pdflite.documents.CapturePage
import com.trendoc.pdflite.documents.PageText
import com.trendoc.pdflite.export.readsClearly

/**
 * Returns one-based page numbers whose OCR is not reliable enough for typed reconstruction.
 * Missing OCR is deliberately excluded: it is reported by the existing read-failure flow.
 */
fun pagesNeedingTypedReview(
    pages: List<CapturePage>,
    texts: Map<String, PageText>
): List<Int> = pages.mapIndexedNotNull { index, page ->
    val text = texts[page.id]
    if (text != null && !readsClearly(text)) index + 1 else null
}
