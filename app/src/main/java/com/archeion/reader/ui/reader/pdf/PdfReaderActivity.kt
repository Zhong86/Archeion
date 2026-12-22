package com.archeion.reader.ui.reader.pdf

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.archeion.reader.ArcheionApp
import com.archeion.reader.R
import com.archeion.reader.databinding.ActivityPdfReaderBinding
import com.archeion.reader.domain.AddHighlightResult
import com.archeion.reader.domain.Book
import com.archeion.reader.domain.Highlight
import com.archeion.reader.domain.Locator
import com.archeion.reader.format.pdf.PdfDocument
import com.archeion.reader.ui.notes.NoteEditor
import com.archeion.reader.ui.notes.NotesActivity
import com.archeion.reader.ui.reader.ReaderDialogs
import com.archeion.reader.ui.reader.ReaderLauncher
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * PDF reader: pages drawn by PdfRenderer, shown in a WebView with pdf.js's selectable text
 * layer on top, so PDF text can be highlighted and noted like EPUB text.
 */
class PdfReaderActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfReaderBinding
    private val container by lazy { (application as ArcheionApp).container }

    private var book: Book? = null
    private var document: PdfDocument? = null
    private var server: PdfServer? = null

    /** Read by the viewer once, as it starts. */
    @Volatile
    private var viewerInfo = "{}"
    private var viewerReady = false

    private var page = 0
    private var progression = 0f

    /** Highlights in this book, by id. */
    private var highlights = emptyMap<Long, Highlight>()
    private var pendingHighlight: Long? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPdfReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)
        configureWebView()
        binding.highlightButton.setOnClickListener { highlightSelection(withNote = false) }
        binding.addNoteButton.setOnClickListener { highlightSelection(withNote = true) }

        val bookId = intent.getLongExtra(ReaderLauncher.EXTRA_BOOK_ID, -1)
        lifecycleScope.launch { load(bookId) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        WebView.setWebContentsDebuggingEnabled(debuggable)
        binding.webView.setBackgroundColor(ContextCompat.getColor(this, R.color.pdf_backdrop))
        binding.webView.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            // Pinch to zoom the pages; the on-screen zoom buttons stay hidden.
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            textZoom = 100
        }
        binding.webView.addJavascriptInterface(Bridge(), "ArcheionPdfBridge")
        binding.webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                server?.serve(request.url)

            // The viewer never navigates; links inside PDFs are not followed.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
        }
    }

    private suspend fun load(bookId: Long) {
        val loaded = container.books.get(bookId)
        val file = loaded?.let { File(it.filePath) }
        val doc = file?.let { runCatching { PdfDocument.open(it) }.getOrNull() }
        if (loaded == null || file == null || doc == null) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        book = loaded
        document = doc
        title = loaded.title
        container.books.markOpened(loaded.id)

        // Opened from the Notes page: start at that note, not the last reading position.
        val target = intent.getLongExtra(ReaderLauncher.EXTRA_HIGHLIGHT_ID, -1).takeIf { it > 0 }
            ?.let { container.annotations.highlight(it) }
            ?.takeIf { it.bookId == loaded.id }
        val start = target?.locator ?: container.progress.get(loaded.id) ?: Locator(0)
        pendingHighlight = target?.id
        page = start.index.coerceIn(0, doc.pageCount - 1)
        progression = start.progression

        viewerInfo = JSONObject().apply {
            put("pdfUrl", PdfServer.BOOK_PATH)
            put("pages", JSONArray(doc.pages.map { JSONArray(listOf(it.width, it.height)) }))
            put("start", JSONObject().put("page", page).put("progression", progression.toDouble()))
            put("backdrop", "#%06X".format(ContextCompat.getColor(this@PdfReaderActivity, R.color.pdf_backdrop) and 0xFFFFFF))
        }.toString()
        server = PdfServer(file, doc, assets)
        updateIndicator()
        binding.webView.loadUrl(PdfServer.VIEWER_URL)
    }

    override fun onResume() {
        super.onResume()
        // Notes may have been edited or deleted on the Notes page meanwhile.
        if (viewerReady) refreshHighlights()
    }

    /** Loads the book's highlights from the database and redraws their marks. */
    private fun refreshHighlights() {
        val bookId = book?.id ?: return
        lifecycleScope.launch {
            val list = container.annotations.highlights(bookId)
            highlights = list.associateBy { it.id }
            runJs("archeionPdf.setHighlights(${list.joinToString(",", "[", "]") { markJson(it) }})")
            pendingHighlight?.let { runJs("archeionPdf.goToHighlight($it)") }
            pendingHighlight = null
        }
    }

    private fun markJson(h: Highlight) =
        """{"id":${h.id},"page":${h.locator.index},"start":${h.startOffset},"end":${h.endOffset},"note":${h.hasNote}}"""

    private fun updateIndicator() {
        val count = document?.pageCount ?: return
        binding.pageIndicator.text = getString(R.string.page_indicator, page + 1, count)
    }

    private fun pageTitle(index: Int) = getString(R.string.pdf_page_title, index + 1)

    private fun runJs(script: String) = binding.webView.evaluateJavascript(script, null)

    // --- Highlights and notes -----------------------------------------------------------

    /** Highlights the selected text, then opens the note editor if [withNote]. */
    private fun highlightSelection(withNote: Boolean) {
        val id = book?.id ?: return
        binding.webView.evaluateJavascript("archeionPdf.selectionInfo()") { value ->
            val info = runCatching { JSONObject(value) }.getOrNull() ?: return@evaluateJavascript
            if (info.optString("error") == "pages") {
                Toast.makeText(this, R.string.pdf_select_one_page, Toast.LENGTH_SHORT).show()
                return@evaluateJavascript
            }
            val pageIndex = info.optInt("page", -1)
            val start = info.optInt("start", -1)
            val end = info.optInt("end", -1)
            if (pageIndex < 0 || start < 0 || end <= start) return@evaluateJavascript
            val locator = Locator(pageIndex, info.optDouble("progression", 0.0).toFloat(), pageHref(pageIndex))
            val text = info.optString("text")
            lifecycleScope.launch {
                when (val result = container.annotations.addHighlight(id, locator, start, end, text, pageTitle(pageIndex))) {
                    is AddHighlightResult.Overlaps -> showOverlap(result.existing)
                    is AddHighlightResult.Added -> {
                        val h = result.highlight
                        highlights = highlights + (h.id to h)
                        runJs("archeionPdf.clearSelection();archeionPdf.addHighlight(${markJson(h)})")
                        binding.selectionBar.visibility = View.GONE
                        if (withNote) editNote(h)
                    }
                }
            }
        }
    }

    private fun showOverlap(existing: Highlight) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.overlap_title)
            .setMessage(R.string.overlap_message)
            .setPositiveButton(R.string.overlap_open) { _, _ ->
                runJs("archeionPdf.clearSelection()")
                editNote(highlights[existing.id] ?: existing)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** The note editor for [highlight]: save sets or clears its note, delete removes both. */
    private fun editNote(highlight: Highlight) {
        NoteEditor.show(
            this, highlight, highlight.chapterTitle ?: pageTitle(highlight.locator.index),
            onSave = { text ->
                lifecycleScope.launch {
                    container.annotations.updateNote(highlight.id, text)
                    val updated = highlight.copy(note = text.trim().ifEmpty { null })
                    highlights = highlights + (highlight.id to updated)
                    runJs("archeionPdf.setNoteMark(${highlight.id},${updated.hasNote})")
                    if (highlight.hasNote && !updated.hasNote) {
                        Toast.makeText(this@PdfReaderActivity, R.string.note_removed, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDelete = {
                lifecycleScope.launch {
                    container.annotations.deleteHighlight(highlight.id)
                    highlights = highlights - highlight.id
                    runJs("archeionPdf.removeHighlight(${highlight.id})")
                }
            },
        )
    }

    private fun showHighlights() {
        val id = book?.id ?: return
        lifecycleScope.launch {
            ReaderDialogs.highlights(this@PdfReaderActivity, container.annotations.highlights(id)) { h ->
                runJs("archeionPdf.goToHighlight(${h.id})")
            }
        }
    }

    private val openNotes = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val highlightId = result.data?.getLongExtra(ReaderLauncher.EXTRA_HIGHLIGHT_ID, -1) ?: -1
        if (highlightId > 0) runJs("archeionPdf.goToHighlight($highlightId)")
    }

    // --- Bookmarks ----------------------------------------------------------------------

    private fun addBookmark() {
        val id = book?.id ?: return
        val locator = Locator(page, progression)
        lifecycleScope.launch {
            container.annotations.addBookmark(id, locator, getString(R.string.bookmark_page, page + 1))
            Toast.makeText(this@PdfReaderActivity, R.string.bookmark_added, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showBookmarks() {
        val id = book?.id ?: return
        lifecycleScope.launch {
            ReaderDialogs.bookmarks(
                this@PdfReaderActivity,
                container.annotations.bookmarks(id),
                onOpen = { runJs("archeionPdf.goToPage(${it.locator.index},${it.locator.progression})") },
                onDelete = { b -> lifecycleScope.launch { container.annotations.deleteBookmark(b.id) } },
            )
        }
    }

    // --- Menu and lifecycle -------------------------------------------------------------

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.pdf_reader_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_add_bookmark -> addBookmark()
            R.id.action_bookmarks -> showBookmarks()
            R.id.action_highlights -> showHighlights()
            R.id.action_notes -> book?.let { openNotes.launch(NotesActivity.intent(this, it.id)) }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    override fun onPause() {
        super.onPause()
        val id = book?.id ?: return
        val total = document?.pageCount ?: return
        val locator = Locator(page, progression)
        container.appScope.launch {
            container.progress.save(id, locator, total)
            container.books.refresh()
        }
    }

    override fun onDestroy() {
        binding.webView.destroy()
        super.onDestroy()
        val doc = document ?: return
        // The activity scope is already cancelled; close on a scope that outlives it.
        container.appScope.launch { doc.close() }
    }

    /** Called by pdf-viewer.mjs on a WebView thread; UI work hops to the main thread. */
    private inner class Bridge {
        @JavascriptInterface
        fun info(): String = viewerInfo

        @JavascriptInterface
        fun onReady() = runOnUiThread {
            viewerReady = true
            binding.loading.visibility = View.GONE
            refreshHighlights()
        }

        @JavascriptInterface
        fun onPosition(newPage: Int, count: Int, newProgression: Float) = runOnUiThread {
            page = newPage
            progression = newProgression
            updateIndicator()
        }

        @JavascriptInterface
        fun onSelectionChanged(hasSelection: Boolean) = runOnUiThread {
            binding.selectionBar.visibility = if (hasSelection) View.VISIBLE else View.GONE
        }

        @JavascriptInterface
        fun onHighlightTapped(id: Int) = runOnUiThread {
            highlights[id.toLong()]?.let { editNote(it) }
        }
    }

    private companion object {
        /** Highlights are kept per page; this scopes the overlap check to one page. */
        fun pageHref(index: Int) = "pdf-page-$index"
    }
}
