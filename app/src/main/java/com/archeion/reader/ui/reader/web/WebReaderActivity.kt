package com.archeion.reader.ui.reader.web

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.archeion.reader.ArcheionApp
import com.archeion.reader.R
import com.archeion.reader.databinding.ActivityWebReaderBinding
import com.archeion.reader.domain.AddHighlightResult
import com.archeion.reader.domain.Book
import com.archeion.reader.domain.Highlight
import com.archeion.reader.domain.Locator
import com.archeion.reader.domain.ReaderSettings
import com.archeion.reader.format.web.PageNumbers
import com.archeion.reader.format.web.Sections
import com.archeion.reader.format.web.WebPublication
import com.archeion.reader.ui.reader.ReaderDialogs
import com.archeion.reader.ui.notes.NoteEditor
import com.archeion.reader.ui.notes.NotesActivity
import com.archeion.reader.ui.reader.ReaderLauncher
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Reader for books shown as HTML documents: EPUB, and DOCX after conversion. */
class WebReaderActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWebReaderBinding
    private val container by lazy { (application as ArcheionApp).container }
    private val settings get() = container.readerSettings.settings.value

    private var book: Book? = null
    private var publication: WebPublication? = null
    private var server: PublicationServer? = null

    /** Counts every chapter's pages for the whole-book "page / total"; see [PageCounter]. */
    private var counter: PageCounter? = null

    /** Pages in each chapter at the current size and settings, once counted. */
    private var chapterCounts: IntArray? = null

    private var chapter = 0
    private var page = 0
    private var pageCount = 1

    /** The original (printed) page on screen, when the book has a page list. */
    private var originalPage: String? = null

    /** The contents entry you are in, such as "Chapter 6"; null for books without contents. */
    private var currentSection: String? = null
    private var chapterReady = false

    /** Highlights of the chapter on screen, by id. */
    private var chapterHighlights = emptyMap<Long, Highlight>()
    private var pendingHighlight: Long? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWebReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)
        configureWebView()
        counter = PageCounter(binding.counterView, getSharedPreferences(PAGE_COUNTS, MODE_PRIVATE)) {
            chapterCounts = it
            updateIndicator()
        }
        // Rotation or a new window size changes how many pages there are: count again.
        binding.webView.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) countPages()
        }
        binding.highlightButton.setOnClickListener { highlightSelection(withNote = false) }
        binding.addNoteButton.setOnClickListener { highlightSelection(withNote = true) }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.readerSettings.settings.collect(::applySettings)
            }
        }

        val bookId = intent.getLongExtra(ReaderLauncher.EXTRA_BOOK_ID, -1)
        lifecycleScope.launch { load(bookId) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        WebView.setWebContentsDebuggingEnabled(debuggable)
        binding.webView.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            setSupportZoom(false)
            builtInZoomControls = false
            // Font size is applied through the reader stylesheet, not the system text zoom.
            textZoom = 100
        }
        binding.webView.isVerticalScrollBarEnabled = false
        binding.webView.isHorizontalScrollBarEnabled = false
        binding.webView.addJavascriptInterface(Bridge(), "ArcheionBridge")
        binding.webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                server?.serve(request.url)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                openLink(request.url)
                return true
            }
        }
    }

    private suspend fun load(bookId: Long) {
        val loaded = container.books.get(bookId)
        val opened = loaded?.let {
            withContext(Dispatchers.IO) { runCatching { WebPublications.open(it) }.getOrNull() }
        }
        if (loaded == null || opened == null || opened.spine.isEmpty()) {
            opened?.close()
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        book = loaded
        publication = opened
        server = PublicationServer(opened, assets) {
            // Read on a WebView thread; the settings flow is safe to read from any thread.
            "<script type=\"text/javascript\">window.ARCHEION_STYLE=${settings.toStyleJson()};</script>"
        }
        title = opened.title
        invalidateOptionsMenu()
        container.books.markOpened(loaded.id)
        binding.webView.post { countPages() }

        // Opened from the Notes page: go to that note instead of the last reading position.
        val target = intent.getLongExtra(ReaderLauncher.EXTRA_HIGHLIGHT_ID, -1).takeIf { it > 0 }
            ?.let { container.annotations.highlight(it) }
            ?.takeIf { it.bookId == loaded.id }
        if (target != null) {
            showHighlight(target)
            return
        }
        val saved = container.progress.get(loaded.id)
        openChapter(indexOf(saved) ?: 0, saved?.progression ?: 0f)
    }

    override fun onResume() {
        super.onResume()
        countPages()
        // Notes may have been edited or deleted on the Notes page meanwhile.
        if (chapterReady) refreshChapterHighlights()
    }

    /** Prefers the stored href, which survives a book whose spine changed. */
    private fun indexOf(locator: Locator?): Int? {
        val spine = publication?.spine ?: return null
        locator ?: return null
        return locator.href?.let { spine.indexOf(it) }?.takeIf { it >= 0 }
            ?: locator.index.takeIf { it in spine.indices }
    }

    private fun openChapter(index: Int, progression: Float = 0f, fragment: String? = null) {
        val pub = publication ?: return
        val srv = server ?: return
        if (index !in pub.spine.indices) return
        chapter = index
        page = 0
        pageCount = 1
        originalPage = null
        currentSection = null
        chapterReady = false
        chapterHighlights = emptyMap()
        binding.selectionBar.visibility = View.GONE
        binding.loading.visibility = View.VISIBLE
        val url = srv.urlFor(pub.spine[index], progression.takeIf { fragment == null }, fragment)
        binding.webView.loadUrl(url)
    }

    private fun onChapterReady() {
        chapterReady = true
        binding.loading.visibility = View.GONE
        sendMarkers()
        refreshChapterHighlights()
    }

    /** Loads this chapter's highlights from the database and redraws their marks. */
    private fun refreshChapterHighlights() {
        val bookId = book?.id ?: return
        val href = publication?.spine?.getOrNull(chapter) ?: return
        val loadingChapter = chapter
        lifecycleScope.launch {
            val list = container.annotations.highlights(bookId, href)
            if (loadingChapter != chapter || !chapterReady) return@launch
            chapterHighlights = list.associateBy { it.id }
            runJs("archeion.setHighlights(${list.joinToString(",", "[", "]") { markJson(it) }})")
            pendingHighlight?.let { runJs("archeion.goToHighlight($it)") }
            pendingHighlight = null
        }
    }

    private fun markJson(h: Highlight) =
        """{"id":${h.id},"start":${h.startOffset},"end":${h.endOffset},"note":${h.hasNote}}"""

    /** Goes to [highlight], loading its chapter first if needed. */
    private fun showHighlight(highlight: Highlight) {
        val index = indexOf(highlight.locator) ?: return
        if (index == chapter && chapterReady) {
            runJs("archeion.goToHighlight(${highlight.id})")
        } else {
            pendingHighlight = highlight.id
            openChapter(index, highlight.locator.progression)
        }
    }

    private fun openLink(uri: Uri) {
        val pub = publication ?: return
        val path = server?.pathOf(uri)
        if (path != null) {
            val index = pub.spine.indexOf(path)
            val fragment = uri.fragment
            when {
                index < 0 -> Unit
                index == chapter && fragment != null -> runJs("archeion.goToId(${jsString(fragment)})")
                else -> openChapter(index, 0f, fragment)
            }
            return
        }
        if (uri.scheme in setOf("http", "https", "mailto")) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(this, R.string.external_link_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun currentLocator(): Locator? {
        val pub = publication ?: return null
        val progression = if (pageCount > 1) page.toFloat() / pageCount else 0f
        return Locator(chapter, progression, pub.spine.getOrNull(chapter))
    }

    private fun applySettings(settings: ReaderSettings) {
        // The page card takes the reading theme; the frame around it keeps the app's colours.
        binding.pageCard.setCardBackgroundColor(settings.theme.background)
        binding.webView.setBackgroundColor(settings.theme.background)
        if (chapterReady) runJs("archeion.setStyle(${settings.toStyleJson()})")
        countPages()
    }

    /**
     * Starts (or reuses saved) page counts for the current size and settings. Books that carry
     * their original page numbers use those instead, so they need no counting.
     */
    private fun countPages() {
        val pub = publication ?: return
        val srv = server ?: return
        val id = book?.id ?: return
        if (pub.pageList.isNotEmpty()) return
        val width = binding.webView.width
        val height = binding.webView.height
        if (width == 0 || height == 0) return
        counter?.start(srv, pub.spine, id, "${settings.toStyleJson()}|${width}x$height")
    }

    /**
     * Tells reader.js where, in this document, each original page and each contents entry
     * begins, and what carries in from earlier documents, so it can say where you are.
     */
    private fun sendMarkers() {
        val pub = publication ?: return
        val path = pub.spine.getOrNull(chapter) ?: return
        if (pub.pageList.isNotEmpty()) {
            val pages = PageNumbers.inDocument(pub.pageList, path).map { markerJson(it.fragment, it.label) }
            val carried = PageNumbers.carriedInto(pub.pageList, pub.spine, chapter).orEmpty()
            runJs("archeion.setMarkers('page',${pages.joinToString(",", "[", "]")},${jsString(carried)})")
        }
        if (pub.toc.isNotEmpty()) {
            // Entries without an anchor start at the top, so they come first.
            val sections = Sections.inDocument(pub.toc, path).sortedBy { it.fragment != null }
                .map { markerJson(it.fragment, it.title.trim()) }
            val carried = Sections.carriedInto(pub.toc, pub.spine, chapter).orEmpty()
            runJs("archeion.setMarkers('section',${sections.joinToString(",", "[", "]")},${jsString(carried)})")
        }
    }

    private fun markerJson(id: String?, label: String) =
        """{"id":${id?.let { jsString(it) } ?: "null"},"label":${jsString(label)}}"""

    /** Middle: where you are in the whole book. Right: the chapter and its page. */
    private fun updateIndicator() {
        val pub = publication ?: return
        val counts = chapterCounts
        binding.indicator.text = when {
            pub.pageList.isNotEmpty() ->
                getString(R.string.book_page_indicator, originalPage ?: "–", pub.pageList.last().label)
            counts != null && counts.size == pub.spine.size -> {
                // This chapter's live count wins over the saved one if they ever differ.
                val before = counts.take(chapter).sum()
                val total = counts.sum() - counts[chapter] + pageCount
                getString(R.string.book_page_indicator, (before + page + 1).toString(), total.toString())
            }
            else -> getString(R.string.counting_pages)
        }
        binding.chapterInfo.text = currentSection?.let { getString(R.string.chapter_position, it, page + 1, pageCount) }
            ?: getString(R.string.page_indicator, page + 1, pageCount)
    }

    /** The contents section for document [index]: live where you are, else the best guess. */
    private fun chapterTitle(index: Int): String {
        if (index == chapter) currentSection?.let { return it }
        val pub = publication
        return pub?.let { Sections.titleFor(it.toc, it.spine, index) }
            ?: getString(R.string.section_number, index + 1)
    }

    // --- Contents, bookmarks, highlights ------------------------------------------------

    private fun showContents() {
        val pub = publication ?: return
        if (pub.toc.isEmpty()) {
            Toast.makeText(this, R.string.no_contents, Toast.LENGTH_SHORT).show()
            return
        }
        // With original page numbers, each entry shows the page it starts on, as in a print contents page.
        val labels = pub.toc.map { entry ->
            val title = "    ".repeat(entry.depth.coerceAtMost(4)) + entry.title
            PageNumbers.forEntry(pub.pageList, pub.spine, entry)
                ?.let { getString(R.string.contents_entry_page, title, it) } ?: title
        }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.action_contents)
            .setItems(labels) { _, which ->
                val entry = pub.toc[which]
                val index = pub.spine.indexOf(entry.path)
                if (index >= 0) openChapter(index, 0f, entry.fragment)
            }
            .show()
    }

    private fun addBookmark() {
        val id = book?.id ?: return
        val locator = currentLocator() ?: return
        val percent = (locator.progression * 100).toInt()
        val label = originalPage?.let { getString(R.string.bookmark_original_page, chapterTitle(chapter), it) }
            ?: getString(R.string.bookmark_chapter, chapterTitle(chapter), percent)
        lifecycleScope.launch {
            container.annotations.addBookmark(id, locator, label)
            Toast.makeText(this@WebReaderActivity, R.string.bookmark_added, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showBookmarks() {
        val id = book?.id ?: return
        lifecycleScope.launch {
            val list = container.annotations.bookmarks(id)
            ReaderDialogs.bookmarks(
                this@WebReaderActivity, list,
                onOpen = { b ->
                    indexOf(b.locator)?.let { openChapter(it, b.locator.progression) }
                },
                onDelete = { b -> lifecycleScope.launch { container.annotations.deleteBookmark(b.id) } },
            )
        }
    }

    private fun showHighlights() {
        val id = book?.id ?: return
        lifecycleScope.launch {
            val list = container.annotations.highlights(id)
            ReaderDialogs.highlights(this@WebReaderActivity, list) { h ->
                showHighlight(h)
            }
        }
    }

    /** Highlights the current selection, then opens the note editor if [withNote]. */
    private fun highlightSelection(withNote: Boolean) {
        val id = book?.id ?: return
        val href = publication?.spine?.getOrNull(chapter) ?: return
        val forChapter = chapter
        binding.webView.evaluateJavascript("archeion.selectionInfo()") { value ->
            val info = runCatching { JSONObject(value) }.getOrNull() ?: return@evaluateJavascript
            val start = info.optInt("start", -1)
            val end = info.optInt("end", -1)
            val text = info.optString("text")
            if (start < 0 || end <= start || forChapter != chapter) return@evaluateJavascript
            val locator = Locator(chapter, info.optDouble("progression", 0.0).toFloat(), href)
            lifecycleScope.launch {
                when (val result = container.annotations.addHighlight(id, locator, start, end, text, chapterTitle(forChapter))) {
                    is AddHighlightResult.Overlaps -> showOverlap(result.existing)
                    is AddHighlightResult.Added -> {
                        val h = result.highlight
                        chapterHighlights = chapterHighlights + (h.id to h)
                        runJs("archeion.clearSelection();archeion.addHighlights([${markJson(h)}])")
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
                runJs("archeion.clearSelection()")
                editNote(chapterHighlights[existing.id] ?: existing)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun onHighlightTapped(highlightId: Long) {
        chapterHighlights[highlightId]?.let { editNote(it) }
    }

    /** Opens the note editor for [highlight]: save sets or clears its note, delete removes both. */
    private fun editNote(highlight: Highlight) {
        NoteEditor.show(
            this, highlight, highlight.chapterTitle ?: chapterTitle(chapter),
            onSave = { text ->
                lifecycleScope.launch {
                    container.annotations.updateNote(highlight.id, text)
                    val updated = highlight.copy(note = text.trim().ifEmpty { null })
                    chapterHighlights = chapterHighlights + (highlight.id to updated)
                    runJs("archeion.setNoteMark(${highlight.id},${updated.hasNote})")
                    if (highlight.hasNote && !updated.hasNote) {
                        Toast.makeText(this@WebReaderActivity, R.string.note_removed, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDelete = {
                lifecycleScope.launch {
                    container.annotations.deleteHighlight(highlight.id)
                    chapterHighlights = chapterHighlights - highlight.id
                    runJs("archeion.removeHighlight(${highlight.id})")
                }
            },
        )
    }

    private val openNotes = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val highlightId = result.data?.getLongExtra(ReaderLauncher.EXTRA_HIGHLIGHT_ID, -1) ?: -1
        if (highlightId <= 0) return@registerForActivityResult
        lifecycleScope.launch {
            container.annotations.highlight(highlightId)?.let { showHighlight(it) }
        }
    }

    private fun runJs(script: String) = binding.webView.evaluateJavascript(script, null)

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.web_reader_menu, menu)
        return true
    }

    /** "Go to page" only makes sense for books that carry their original page numbers. */
    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_go_to_page)?.isVisible = publication?.pageList?.isNotEmpty() == true
        return super.onPrepareOptionsMenu(menu)
    }

    private fun showGoToPage() {
        val pub = publication ?: return
        val first = pub.pageList.firstOrNull()?.label ?: return
        val last = pub.pageList.last().label
        val input = EditText(this).apply {
            hint = getString(R.string.go_to_page_hint, first, last)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine()
            originalPage?.let { setText(it); selectAll() }
        }
        val frame = FrameLayout(this).apply {
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.action_go_to_page)
            .setView(frame)
            .setPositiveButton(R.string.go_to) { _, _ ->
                val typed = input.text.toString()
                val target = PageNumbers.find(pub.pageList, typed)
                val index = target?.let { pub.spine.indexOf(it.path) } ?: -1
                if (target == null || index < 0) {
                    Toast.makeText(this, getString(R.string.go_to_page_missing, typed), Toast.LENGTH_SHORT).show()
                } else {
                    openChapter(index, 0f, target.fragment)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        input.requestFocus()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_contents -> showContents()
            R.id.action_go_to_page -> showGoToPage()
            R.id.action_add_bookmark -> addBookmark()
            R.id.action_bookmarks -> showBookmarks()
            R.id.action_highlights -> showHighlights()
            R.id.action_notes -> book?.let { openNotes.launch(NotesActivity.intent(this, it.id)) }
            R.id.action_settings -> ReaderDialogs.settings(this, container.readerSettings)
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    override fun onPause() {
        super.onPause()
        counter?.stop()
        val id = book?.id ?: return
        val locator = currentLocator() ?: return
        val total = publication?.spine?.size ?: return
        container.appScope.launch {
            container.progress.save(id, locator, total)
            container.books.refresh()
        }
    }

    override fun onDestroy() {
        counter?.destroy()
        binding.webView.destroy()
        super.onDestroy()
        val pub = publication ?: return
        container.appScope.launch(Dispatchers.IO) { pub.close() }
    }

    /** Called by reader.js on a WebView thread; everything hops to the main thread. */
    private inner class Bridge {
        @JavascriptInterface
        fun onReady(page: Int, count: Int) = runOnUiThread {
            onPage(page, count)
            onChapterReady()
        }

        @JavascriptInterface
        fun onPageChanged(page: Int, count: Int, original: String, section: String) = runOnUiThread {
            originalPage = original.ifEmpty { null }
            currentSection = section.ifEmpty { null }
            onPage(page, count)
        }

        @JavascriptInterface
        fun nextChapter() = runOnUiThread { openChapter(chapter + 1, 0f) }

        @JavascriptInterface
        fun previousChapter() = runOnUiThread { openChapter(chapter - 1, 1f) }

        @JavascriptInterface
        fun onSelectionChanged(hasSelection: Boolean) = runOnUiThread {
            binding.selectionBar.visibility = if (hasSelection) View.VISIBLE else View.GONE
        }

        @JavascriptInterface
        fun onHighlightTapped(id: Int) = runOnUiThread { this@WebReaderActivity.onHighlightTapped(id.toLong()) }

        private fun onPage(newPage: Int, count: Int) {
            page = newPage
            pageCount = count.coerceAtLeast(1)
            updateIndicator()
        }
    }

    companion object {
        private const val PAGE_COUNTS = "page_counts"

        private fun jsString(value: String) =
            "'" + value.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n") + "'"
    }
}
