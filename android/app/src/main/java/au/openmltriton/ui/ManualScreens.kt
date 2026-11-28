package au.openmltriton.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import au.openmltriton.App
import au.openmltriton.core.Guide
import au.openmltriton.data.ManualDoc
import au.openmltriton.data.ManualHit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread

/** Where the manual viewer should open. `topic` is what a page can be pinned to (a code or service job). */
data class ViewerRequest(val doc: Long, val page: Int, val topic: String? = null)

@Composable
fun ManualScreen(app: App, initialQuery: String, open: (ViewerRequest) -> Unit) {
    val revision by app.manuals.revision.collectAsState()
    val importing by app.manuals.state.collectAsState()
    var query by rememberSaveable(initialQuery) { mutableStateOf(initialQuery) }
    var remove by remember { mutableStateOf<ManualDoc?>(null) }
    var problem by remember { mutableStateOf("") }
    val docs = remember(revision) { app.manuals.docs() }
    val hits by produceState(emptyList<ManualHit>(), query, revision) {
        value = withContext(Dispatchers.IO) { if (query.length < 3) emptyList() else app.manuals.search(listOf(query)) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) thread {
            val files = uris.map { uri ->
                val name = runCatching {
                    app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    }
                }.getOrNull() ?: "Workshop manual"
                name to uri
            }
            // A ".idx.gz" chosen along with its PDF is that PDF's ready-made search index.
            val indexes = files.filter { it.first.endsWith(".idx.gz", true) }.associate { it.first.dropLast(7).lowercase() to it.second }
            for ((name, uri) in files) {
                if (name.endsWith(".idx.gz", true)) continue
                val title = if (name.endsWith(".pdf", true)) name.dropLast(4) else name
                app.manuals.import(uri, title, indexes[title.lowercase()])
            }
        }
    }
    Page("Workshop manual", if (docs.isEmpty()) "Add your own copy" else "${docs.size} file(s) · ${num(docs.sumOf { it.pages }.toDouble())} pages", actions = {
        Button("Add PDF from USB", kind = Kind.FILLED, enabled = !importing.busy) {
            try { picker.launch(arrayOf("application/pdf", "application/gzip", "application/x-gzip", "application/octet-stream")) } catch (e: Exception) { problem = "This head unit has no file picker." }
        }
    }) {
        if (importing.message.isNotEmpty()) Card(Modifier.fillMaxWidth()) { Label(importing.message, 16, colors.blue) }
        if (problem.isNotEmpty()) Label(problem, 14, colors.red)
        if (docs.isEmpty()) Card(Modifier.fillMaxWidth()) {
            Label("No manual loaded", 18, weight = FontWeight.SemiBold)
            Secondary("Put your Mitsubishi workshop manual PDFs on a USB stick and tap Add PDF (hold to choose several). The app copies them, " +
                "makes them searchable, and links fault codes and service jobs to their pages. For a large manual, also select its .idx.gz file (made on a computer) so it is ready in seconds.")
        } else {
            Field("Search the manual", query, Modifier.fillMaxWidth()) { query = it }
            if (query.length >= 3) {
                Secondary(if (hits.isEmpty()) "No pages found." else "${hits.size} pages")
                HitList(hits) { open(ViewerRequest(it.docId, it.page)) }
            } else Card(Modifier.fillMaxWidth()) {
                docs.forEachIndexed { i, d ->
                    if (i > 0) Divider()
                    ListRow(d.title, "${d.pages} pages · ${if (d.indexed > 0) "${d.indexed} searchable" else "not searchable"}",
                        onClick = { open(ViewerRequest(d.id, 0)) }) { Button("Remove", kind = Kind.DANGER) { remove = d } }
                }
            }
        }
    }
    remove?.let { d ->
        Sheet("Remove ${d.title}?", { remove = null }, "Remove", danger = true, onConfirm = { app.manuals.delete(d.id); remove = null }) {
            Secondary("Its pinned pages are removed too. The file on your USB stick is not touched.")
        }
    }
}

@Composable
fun HitList(hits: List<ManualHit>, onOpen: (ManualHit) -> Unit) {
    if (hits.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        hits.forEachIndexed { i, h ->
            if (i > 0) Divider()
            ListRow("${h.title} · page ${h.page + 1}", h.snippet, onClick = { onOpen(h) }) { Label("›", 24, colors.secondary) }
        }
    }
}

/** Manual pages for a fault code or service job: pinned ones first, then search results. */
@Composable
fun ManualLinks(app: App, topic: String, phrases: List<String>, open: (ViewerRequest) -> Unit) {
    val revision by app.manuals.revision.collectAsState()
    val data by produceState<Triple<Boolean, List<ManualHit>, List<ManualHit>>?>(null, topic, phrases, revision) {
        value = withContext(Dispatchers.IO) {
            val pins = app.manuals.pins(topic)
            val petrolOnly = Guide.aboutEngine(topic, phrases.joinToString(" "))
            val found = phrases.flatMap { app.manuals.search(listOf(it), 8, petrolOnly) }
                .distinctBy { it.docId to it.page }.filter { f -> pins.none { it.docId == f.docId && it.page == f.page } }.take(10)
            Triple(app.manuals.docs().isNotEmpty(), pins, found)
        }
    }
    val d = data ?: return
    Label("In your workshop manual", 17, weight = FontWeight.SemiBold)
    Secondary(if (Guide.aboutEngine(topic, phrases.joinToString(" ")))
        "Engine topic: manuals with DIESEL in their name are skipped, because yours is the 2.4 petrol."
    else "Check that a page matches your ute before following it.", 13)
    when {
        !d.first -> Secondary("No manual loaded. Add your PDF on the Manual screen to see the repair pages here.")
        d.second.isEmpty() && d.third.isEmpty() -> Secondary("No matching pages found. Find the right page on the Manual screen and pin it.")
        else -> {
            Column {
                (d.second + d.third).forEach { h ->
                    ListRow((if (h.snippet == "Pinned page") "📌 " else "") + "${h.title} · page ${h.page + 1}", h.snippet,
                        onClick = { open(ViewerRequest(h.docId, h.page, topic)) }) { Label("›", 24, colors.secondary) }
                    Divider()
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ManualViewer(app: App, request: ViewerRequest, close: () -> Unit) {
    var page by rememberSaveable(request) { mutableStateOf(request.page) }
    var zoom by rememberSaveable(request) { mutableStateOf(1f) }
    var jump by remember { mutableStateOf<String?>(null) }
    var pinTo by remember { mutableStateOf<String?>(null) }
    val revision by app.manuals.revision.collectAsState()
    val doc = remember(request.doc, revision) { app.manuals.doc(request.doc) }
    BackHandler(onBack = close)
    if (doc == null) { close(); return }
    val pinned = remember(request, page, revision) {
        request.topic?.let { t -> app.manuals.pins(t).any { it.docId == doc.id && it.page == page } } == true
    }
    Column(Modifier.fillMaxSize().background(colors.bg)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button("Close", onClick = close)
            Button("‹ Prev", enabled = page > 0) { page-- }
            Button("${page + 1} / ${doc.pages}") { jump = "" }
            Button("Next ›", enabled = page < doc.pages - 1) { page++ }
            Button("−", enabled = zoom > 1f) { zoom = (zoom - 0.5f).coerceAtLeast(1f) }
            Button("+", enabled = zoom < 3f) { zoom = (zoom + 0.5f).coerceAtMost(3f) }
            val topic = request.topic
            if (topic != null) Button(if (pinned) "Unpin from $topic" else "Pin to $topic") { app.manuals.setPin(topic, doc.id, page, !pinned) }
            else Button("Pin to code or job") { pinTo = "" }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = maxWidth
            val pixels = with(LocalDensity.current) { (width * zoom).toPx().toInt() }
            val image by produceState<Pair<Int, Bitmap?>?>(null, doc.id, page, pixels) {
                value = page to withContext(Dispatchers.IO) { app.manuals.render(doc.id, page, pixels) }
            }
            val vertical = remember(page) { androidx.compose.foundation.ScrollState(0) }
            val pinch = rememberTransformableState { change, _, _ -> zoom = (zoom * change).coerceIn(1f, 3f) }
            Box(Modifier.fillMaxSize().transformable(pinch, canPan = { false }).verticalScroll(vertical).horizontalScroll(rememberScrollState())) {
                val current = image
                val bitmap = current?.second
                if (bitmap != null) Image(bitmap.asImageBitmap(), "Manual page ${page + 1}", Modifier.width(width * zoom), contentScale = ContentScale.FillWidth)
                else Secondary(if (current == null) "Loading page…" else "This page could not be displayed.", 16, Modifier.padding(24.dp))
            }
        }
    }
    jump?.let { text ->
        Sheet("Go to page", { jump = null }, "Go", onConfirm = {
            text.toIntOrNull()?.let { page = (it - 1).coerceIn(0, doc.pages - 1) }; jump = null
        }) { Field("Page number", text, Modifier.fillMaxWidth(), number = true) { jump = it } }
    }
    pinTo?.let { text ->
        Sheet("Pin this page", { pinTo = null }, "Pin", enabled = text.isNotBlank(), onConfirm = {
            val t = text.trim()
            val code = Regex("(?i)^[pcbu][0-9a-f]{4}$").matches(t)
            app.manuals.setPin(if (code) t.uppercase() else t, doc.id, page, true); pinTo = null
        }) {
            Secondary("Type a fault code (for example P0171) or the exact name of a service job.")
            Field("Code or job name", text, Modifier.fillMaxWidth()) { pinTo = it }
        }
    }
}
