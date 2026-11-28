package au.openmltriton.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.zip.GZIPInputStream

data class ManualDoc(val id: Long, val title: String, val file: String, val pages: Int, val indexed: Int)
data class ManualHit(val docId: Long, val title: String, val page: Int, val snippet: String)
data class ImportState(val busy: Boolean = false, val message: String = "")

/**
 * The owner's own copy of the workshop manual (PDF files from a USB stick), copied onto the head unit
 * and made searchable. Nothing from any manual ships with the app. Kept apart from trip backups.
 */
class Manuals(private val context: Context) : SQLiteOpenHelper(context, "manuals.db", null, 1) {
    val state = MutableStateFlow(ImportState())
    val revision = MutableStateFlow(0)
    private val folder = File(context.filesDir, "manuals")

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE docs(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, file TEXT NOT NULL, pages INTEGER NOT NULL, indexed INTEGER NOT NULL)")
        db.execSQL("CREATE VIRTUAL TABLE pages USING fts4(doc, page, body)")
        db.execSQL("CREATE TABLE pins(topic TEXT NOT NULL, doc INTEGER NOT NULL, page INTEGER NOT NULL, PRIMARY KEY(topic, doc, page))")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    private fun bump() { revision.value++ }

    fun docs(): List<ManualDoc> = readableDatabase.rawQuery("SELECT id,title,file,pages,indexed FROM docs ORDER BY title", null).use { c ->
        ArrayList<ManualDoc>().apply { while (c.moveToNext()) add(ManualDoc(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getInt(4))) }
    }

    fun doc(id: Long) = docs().firstOrNull { it.id == id }

    /** Copy a PDF in and index its text. Long manuals take a while; run off the main thread. */
    @Synchronized
    fun import(uri: Uri, title: String, indexFile: Uri? = null) {
        state.value = ImportState(true, "Copying $title…")
        folder.mkdirs()
        val target = File(folder, "m${System.currentTimeMillis()}.pdf")
        try {
            context.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
            val pages = pageCount(target)
            val id = writableDatabase.insertOrThrow("docs", null, ContentValues().apply {
                put("title", title); put("file", target.name); put("pages", pages); put("indexed", 0)
            })
            bump()
            if (indexFile == null || !loadIndex(id, indexFile, title, pages, target.length())) index(id, target, title, pages)
        } catch (e: Throwable) { // includes running out of memory on a huge file
            if (docs().none { it.file == target.name }) target.delete()
            state.value = ImportState(false, "Could not import $title: ${e.message ?: e.javaClass.simpleName}")
            bump()
        }
    }

    /**
     * A search index built on a computer (name.pdf + name.idx.gz): seconds instead of a very long time
     * for a large manual. Returns false if it does not belong to this PDF.
     */
    private fun loadIndex(id: Long, uri: Uri, title: String, pages: Int, size: Long): Boolean = try {
        state.value = ImportState(true, "Loading the search index for $title…")
        GZIPInputStream(context.contentResolver.openInputStream(uri)!!).bufferedReader().use { reader ->
            val head = reader.readLine().split('\t')
            require(head[0] == "OMLIDX1" && head[1].toInt() == pages && head[2].toLong() == size) { "index is for a different file" }
            val db = writableDatabase
            var count = 0
            db.beginTransaction()
            try {
                while (true) {
                    val line = reader.readLine() ?: break
                    val tab = line.indexOf('\t')
                    val page = line.substring(0, tab).toInt()
                    require(page in 0 until pages) { "bad index" }
                    db.insert("pages", null, ContentValues().apply { put("doc", id); put("page", page); put("body", line.substring(tab + 1)) })
                    count++
                }
                db.update("docs", ContentValues().apply { put("indexed", count) }, "id=?", arrayOf(id.toString()))
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            state.value = ImportState(false, "$title added: $count of $pages pages are searchable.")
        }
        bump()
        true
    } catch (e: Exception) {
        android.util.Log.w("OpenMLTriton", "search index not used", e)
        false
    }

    private fun pageCount(file: File): Int =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { it.pageCount } }

    private fun index(id: Long, file: File, title: String, pages: Int) {
        var withText = 0
        try {
            PDFBoxResourceLoader.init(context)
            PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly().apply { tempDir = context.cacheDir }).use { pdf ->
                val stripper = PDFTextStripper()
                val db = writableDatabase
                for (p in 1..pages) {
                    stripper.startPage = p
                    stripper.endPage = p
                    val text = try { stripper.getText(pdf).trim() } catch (e: Exception) { "" }
                    if (text.isNotEmpty()) {
                        db.insert("pages", null, ContentValues().apply { put("doc", id); put("page", p - 1); put("body", text) })
                        withText++
                    }
                    if (p % 10 == 0 || p == pages) state.value = ImportState(true, "Reading $title: page $p of $pages")
                }
                db.update("docs", ContentValues().apply { put("indexed", withText) }, "id=?", arrayOf(id.toString()))
            }
            state.value = ImportState(false, if (withText == 0)
                "$title was added, but its pages are pictures with no text, so it cannot be searched. You can still read it and pin pages."
            else "$title added: $withText of $pages pages are searchable.")
        } catch (e: Throwable) {
            state.value = ImportState(false, "$title was added but could not be made searchable: ${e.message ?: e.javaClass.simpleName}")
        }
        bump()
    }

    fun delete(id: Long) {
        val d = doc(id) ?: return
        writableDatabase.delete("pages", "doc=?", arrayOf(id.toString()))
        writableDatabase.delete("pins", "doc=?", arrayOf(id.toString()))
        writableDatabase.delete("docs", "id=?", arrayOf(id.toString()))
        File(folder, d.file).delete()
        bump()
    }

    /** Pages containing every word/phrase. `phrases` are matched as exact phrases. */
    fun search(phrases: List<String>, limit: Int = 60, skipDiesel: Boolean = false): List<ManualHit> {
        val clean = phrases.map { it.replace(Regex("[^A-Za-z0-9 ]"), " ").trim() }.filter { it.isNotEmpty() }
        if (clean.isEmpty()) return emptyList()
        val query = clean.joinToString(" ") { "\"$it\"" }
        val titles = docs().filterNot { skipDiesel && it.title.contains("diesel", true) }.associate { it.id to it.title }
        if (titles.isEmpty()) return emptyList()
        val hits = readableDatabase.rawQuery(
            "SELECT doc, page, snippet(pages, '', '', '…', 2, 18), length(offsets(pages)) FROM pages WHERE pages.body MATCH ? AND doc IN (${titles.keys.joinToString(",")}) LIMIT 600",
            arrayOf(query),
        ).use { c ->
            ArrayList<Pair<ManualHit, Int>>().apply {
                while (c.moveToNext()) {
                    val doc = c.getLong(0)
                    add(ManualHit(doc, titles[doc] ?: "Manual", c.getInt(1), c.getString(2).replace(Regex("\\s+"), " ")) to c.getInt(3))
                }
            }
        }
        // Pages that mention it most come first.
        return hits.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    // ---- pages the owner has pinned to a fault code or service job
    fun pins(topic: String): List<ManualHit> {
        val titles = docs().associate { it.id to it.title }
        return readableDatabase.rawQuery("SELECT doc,page FROM pins WHERE topic=? ORDER BY doc,page", arrayOf(topic)).use { c ->
            ArrayList<ManualHit>().apply { while (c.moveToNext()) add(ManualHit(c.getLong(0), titles[c.getLong(0)] ?: "Manual", c.getInt(1), "Pinned page")) }
        }
    }

    fun setPin(topic: String, doc: Long, page: Int, pinned: Boolean) {
        if (pinned) writableDatabase.insertWithOnConflict("pins", null,
            ContentValues().apply { put("topic", topic); put("doc", doc); put("page", page) }, SQLiteDatabase.CONFLICT_IGNORE)
        else writableDatabase.delete("pins", "topic=? AND doc=? AND page=?", arrayOf(topic, doc.toString(), page.toString()))
        bump()
    }

    /** Draw one page of the manual at the given pixel width. */
    fun render(docId: Long, page: Int, width: Int): Bitmap? {
        val d = doc(docId) ?: return null
        return try {
            ParcelFileDescriptor.open(File(folder, d.file), ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    renderer.openPage(page.coerceIn(0, renderer.pageCount - 1)).use { p ->
                        val w = width.coerceIn(200, 2200)
                        val h = (w.toLong() * p.height / p.width).toInt().coerceIn(1, 4096)
                        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(Color.WHITE)
                            p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            null
        }
    }
}
