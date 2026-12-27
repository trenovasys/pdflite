package com.trendoc.pdflite.documents

import com.trendoc.pdflite.export.Rule
import com.trendoc.pdflite.ui.scan.CropPoint
import com.trendoc.pdflite.ui.scan.Enhancement
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

private const val MANIFEST = "document.json"

private const val MIN_FREE_BYTES = 100L * 1024 * 1024

class DocumentStore(
    private val root: File,
    private val freeBytes: () -> Long = { generateSequence(root) { it.parentFile }.first { it.exists() }.usableSpace }
) {

    fun hasRoom(): Boolean = freeBytes() >= MIN_FREE_BYTES

    fun list(): List<CaptureDocument> = synchronized(this) {
        root.listFiles().orEmpty()
            .filter { it.isDirectory }
            .mapNotNull { load(it.name) }
            .sortedByDescending { it.createdAt }
    }

    fun load(documentId: String): CaptureDocument? = synchronized(this) {
        if (!isValidId(documentId)) return null
        val manifest = File(File(root, documentId), MANIFEST)
        if (!manifest.isFile) return null
        try {
            parse(documentId, JSONObject(manifest.readText()))
        } catch (e: Exception) {
            null
        }
    }

    fun create(name: String, createdAt: Long): CaptureDocument = synchronized(this) {
        val document = CaptureDocument(newId(), name, createdAt, emptyList())
        write(document)
        document
    }

    fun rename(documentId: String, name: String): CaptureDocument? {
        val cleaned = name.trim()
        return update(documentId) { if (cleaned.isEmpty()) it else it.copy(name = cleaned) }
    }

    fun addPage(documentId: String, page: CapturePage): CaptureDocument? =
        update(documentId) { it.copy(pages = it.pages + page) }

    fun replacePage(documentId: String, oldPageId: String, page: CapturePage): CaptureDocument? = synchronized(this) {
        val current = load(documentId) ?: return null
        if (current.pages.none { it.id == oldPageId }) return null
        val updated = current.copy(pages = current.pages.map { if (it.id == oldPageId) page else it })
        write(updated)
        deletePageFiles(documentId, oldPageId)
        updated
    }

    fun removePage(documentId: String, pageId: String): CaptureDocument? = synchronized(this) {
        val updated = update(documentId) { document -> document.copy(pages = document.pages.filterNot { it.id == pageId }) }
        if (updated != null) deletePageFiles(documentId, pageId)
        updated
    }

    fun movePage(documentId: String, from: Int, to: Int): CaptureDocument? = update(documentId) { document ->
        if (from !in document.pages.indices || to !in document.pages.indices) {
            document
        } else {
            document.copy(pages = document.pages.toMutableList().apply { add(to, removeAt(from)) })
        }
    }

    fun delete(documentId: String) {
        synchronized(this) {
            if (isValidId(documentId)) File(root, documentId).deleteRecursively()
        }
    }

    fun saveText(documentId: String, pageId: String, text: PageText): Boolean = synchronized(this) {
        val document = load(documentId) ?: return false
        if (document.pages.none { it.id == pageId }) return false
        val blocks = JSONArray()
        text.blocks.forEach { block ->
            val lines = JSONArray()
            block.lines.forEach { line ->
                val box = JSONArray()
                    .put(line.box.left.toDouble()).put(line.box.top.toDouble())
                    .put(line.box.right.toDouble()).put(line.box.bottom.toDouble())
                val words = JSONArray()
                line.words.forEach { word ->
                    val json = JSONObject().put("text", word.text).put("confidence", word.confidence.toDouble())
                    word.box?.let {
                        json.put("box", JSONArray().put(it.left.toDouble()).put(it.top.toDouble()).put(it.right.toDouble()).put(it.bottom.toDouble()))
                    }
                    words.put(json)
                }
                lines.put(
                    JSONObject()
                        .put("text", line.text)
                        .put("confidence", line.confidence.toDouble())
                        .put("box", box)
                        .put("words", words)
                        .put("slope", line.slope.toDouble())
                )
            }
            blocks.put(lines)
        }
        val json = JSONObject().put("blocks", blocks)
        text.edited?.let { json.put("edited", it) }
        val rules = JSONArray()
        text.rules.forEach {
            rules.put(JSONArray().put(it.startX.toDouble()).put(it.startY.toDouble()).put(it.endX.toDouble()).put(it.endY.toDouble()))
        }
        if (rules.length() > 0) json.put("rules", rules)
        writeAtomically(textFile(documentId, pageId), json.toString())
        true
    }

    fun saveEdit(documentId: String, pageId: String, edited: String): Boolean = synchronized(this) {
        val text = loadText(documentId, pageId) ?: return false
        saveText(documentId, pageId, text.copy(edited = edited.takeIf { it != text.recognized }))
    }

    fun search(query: String): List<CaptureDocument> = synchronized(this) {
        val wanted = query.trim()
        list().filter { document ->
            document.pages.isNotEmpty() && (
                document.name.contains(wanted, ignoreCase = true) ||
                    document.pages.any { loadText(document.id, it.id)?.text?.contains(wanted, ignoreCase = true) == true }
                )
        }
    }

    fun loadText(documentId: String, pageId: String): PageText? = synchronized(this) {
        if (!isValidId(documentId) || !isValidId(pageId)) return null
        val file = textFile(documentId, pageId)
        if (!file.isFile) return null
        try {
            val json = JSONObject(file.readText())
            val blocks = json.getJSONArray("blocks")
            PageText(
                edited = if (json.has("edited")) json.getString("edited") else null,
                rules = json.optJSONArray("rules")?.let { rules ->
                    (0 until rules.length()).map {
                        val rule = rules.getJSONArray(it)
                        Rule(
                            rule.getDouble(0).toFloat(),
                            rule.getDouble(1).toFloat(),
                            rule.getDouble(2).toFloat(),
                            rule.getDouble(3).toFloat()
                        )
                    }
                }.orEmpty(),
                blocks = (0 until blocks.length()).map { blockIndex ->
                    val lines = blocks.getJSONArray(blockIndex)
                    TextBlock(
                        (0 until lines.length()).map { lineIndex ->
                            val line = lines.getJSONObject(lineIndex)
                            val box = line.getJSONArray("box")
                            val words = line.optJSONArray("words") ?: JSONArray()
                            TextLine(
                                line.getString("text"),
                                line.getDouble("confidence").toFloat(),
                                TextBox(
                                    box.getDouble(0).toFloat(),
                                    box.getDouble(1).toFloat(),
                                    box.getDouble(2).toFloat(),
                                    box.getDouble(3).toFloat()
                                ),
                                (0 until words.length()).map {
                                    val word = words.getJSONObject(it)
                                    val own = word.optJSONArray("box")
                                    TextWord(
                                        word.getString("text"),
                                        word.getDouble("confidence").toFloat(),
                                        own?.let {
                                            TextBox(
                                                it.getDouble(0).toFloat(),
                                                it.getDouble(1).toFloat(),
                                                it.getDouble(2).toFloat(),
                                                it.getDouble(3).toFloat()
                                            )
                                        }
                                    )
                                },
                                line.optDouble("slope", 0.0).toFloat()
                            )
                        }
                    )
                }
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun textFile(documentId: String, pageId: String) = File(File(root, documentId), "text_$pageId.json")

    fun originalFile(documentId: String, pageId: String): File = File(File(root, documentId), "original_$pageId.jpg")

    fun pageFile(documentId: String, pageId: String): File = File(File(root, documentId), "page_$pageId.jpg")

    fun deletePageFiles(documentId: String, pageId: String) {
        originalFile(documentId, pageId).delete()
        pageFile(documentId, pageId).delete()
        textFile(documentId, pageId).delete()
    }

    private fun update(documentId: String, change: (CaptureDocument) -> CaptureDocument): CaptureDocument? =
        synchronized(this) {
            val current = load(documentId) ?: return null
            val updated = change(current)
            write(updated)
            updated
        }

    private fun write(document: CaptureDocument) {
        val directory = File(root, document.id).apply { mkdirs() }
        val pages = JSONArray()
        document.pages.forEach { page ->
            val corners = JSONArray()
            page.corners.forEach { corners.put(it.x.toDouble()).put(it.y.toDouble()) }
            pages.put(
                JSONObject()
                    .put("id", page.id)
                    .put("corners", corners)
                    .put("brightness", page.brightness.toDouble())
                    .put("grayscale", page.enhancement.grayscale)
                    .put("contrast", page.enhancement.contrast)
                    .put("sharpen", page.enhancement.sharpen)
            )
        }
        val json = JSONObject().put("name", document.name).put("createdAt", document.createdAt).put("pages", pages)
        writeAtomically(File(directory, MANIFEST), json.toString())
    }

    private fun writeAtomically(target: File, content: String) {
        val temporary = File(target.path + ".tmp")
        temporary.writeText(content)
        if (!temporary.renameTo(target)) {
            temporary.copyTo(target, overwrite = true)
            temporary.delete()
        }
    }

    private fun parse(documentId: String, json: JSONObject): CaptureDocument {
        val pages = json.getJSONArray("pages")
        return CaptureDocument(
            id = documentId,
            name = json.getString("name"),
            createdAt = json.getLong("createdAt"),
            pages = (0 until pages.length()).map { index ->
                val page = pages.getJSONObject(index)
                val corners = page.getJSONArray("corners")
                CapturePage(
                    id = page.getString("id"),
                    corners = (0 until corners.length() / 2).map {
                        CropPoint(corners.getDouble(it * 2).toFloat(), corners.getDouble(it * 2 + 1).toFloat())
                    },
                    brightness = page.getDouble("brightness").toFloat(),
                    enhancement = Enhancement(
                        grayscale = page.optBoolean("grayscale"),
                        contrast = page.optBoolean("contrast"),
                        sharpen = page.optBoolean("sharpen")
                    )
                )
            }
        )
    }

    private fun isValidId(id: String) = id.isNotEmpty() && id.all { it.isLetterOrDigit() || it == '-' }

    companion object {
        fun newId(): String = UUID.randomUUID().toString()
    }
}
