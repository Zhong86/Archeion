package com.archeion.reader.ui.reader.web

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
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
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.archeion.reader.ArcheionApp
import com.archeion.reader.R
import com.archeion.reader.databinding.ActivityWebReaderBinding
import com.archeion.reader.domain.Book
import com.archeion.reader.domain.Highlight
import com.archeion.reader.domain.Locator
import com.archeion.reader.domain.ReaderSettings
import com.archeion.reader.format.web.WebPublication
import com.archeion.reader.ui.reader.ReaderDialogs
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

    private var chapter = 0
    private var page = 0
    private var pageCount = 1
    private var chapterReady = false

    /** Highlights of the chapter on screen, by id. */
    private var chapterHighlights = emptyMap<Long, Highlight>()
    private var pendingHighlight: Long? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWebReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)
        supportActionBar?.hide()
        configureWebView()
        binding.highlightButton.setOnClickListener { highlightSelection() }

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
        container.books.markOpened(loaded.id)

        val saved = container.progress.get(loaded.id)
        openChapter(indexOf(saved) ?: 0, saved?.progression ?: 0f)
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
        chapterReady = false
        chapterHighlights = emptyMap()
        binding.highlightButton.visibility = View.GONE
        binding.loading.visibility = View.VISIBLE
        val url = srv.urlFor(pub.spine[index], progression.takeIf { fragment == null }, fragment)
        binding.webView.loadUrl(url)
    }

    private fun onChapterReady() {
        chapterReady = true
        binding.loading.visibility = View.GONE
        val bookId = book?.id ?: return
        val href = publication?.spine?.getOrNull(chapter) ?: return
        val loadingChapter = chapter
        lifecycleScope.launch {
            val list = container.annotations.highlights(bookId, href)
            if (loadingChapter != chapter || !chapterReady) return@launch
            chapterHighlights = list.associateBy { it.id }
            if (list.isNotEmpty()) {
                val json = list.joinToString(",", "[", "]") {
                    """{"id":${it.id},"start":${it.startOffset},"end":${it.endOffset}}"""
                }
                runJs("archeion.addHighlights($json)")
            }
            pendingHighlight?.let { runJs("archeion.goToHighlight($it)") }
            pendingHighlight = null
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
        binding.root.setBackgroundColor(settings.theme.background)
        binding.webView.setBackgroundColor(settings.theme.background)
        binding.indicator.setTextColor(settings.theme.foreground)
        if (chapterReady) runJs("archeion.setStyle(${settings.toStyleJson()})")
    }

    private fun updateIndicator() {
        val total = publication?.spine?.size ?: return
        binding.indicator.text =
            getString(R.string.chapter_indicator, chapter + 1, total, page + 1, pageCount)
    }

    private fun toggleControls() {
        val bar = supportActionBar ?: return
        if (bar.isShowing) bar.hide() else bar.show()
    }

    private fun chapterTitle(index: Int): String {
        val path = publication?.spine?.getOrNull(index)
        return publication?.toc?.firstOrNull { it.path == path }?.title
            ?: getString(R.string.chapter_number, index + 1)
    }

    // --- Contents, bookmarks, highlights ------------------------------------------------

    private fun showContents() {
        val pub = publication ?: return
        if (pub.toc.isEmpty()) {
            Toast.makeText(this, R.string.no_contents, Toast.LENGTH_SHORT).show()
            return
        }
        val labels = pub.toc.map { "    ".repeat(it.depth.coerceAtMost(4)) + it.title }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.action_contents)
            .setItems(labels) { _, which ->
                val entry = pub.toc[which]
                val index = pub.spine.indexOf(entry.path)
                if (index >= 0) openChapter(index, 0f, entry.fragment)
                supportActionBar?.hide()
            }
            .show()
    }

    private fun addBookmark() {
        val id = book?.id ?: return
        val locator = currentLocator() ?: return
        val percent = (locator.progression * 100).toInt()
        val label = getString(R.string.bookmark_chapter, chapterTitle(chapter), percent)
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
                    supportActionBar?.hide()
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
                supportActionBar?.hide()
                val index = indexOf(h.locator) ?: return@highlights
                if (index == chapter && chapterReady) {
                    runJs("archeion.goToHighlight(${h.id})")
                } else {
                    pendingHighlight = h.id
                    openChapter(index, h.locator.progression)
                }
            }
        }
    }

    private fun highlightSelection() {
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
                val newId = container.annotations.addHighlight(id, locator, start, end, text)
                chapterHighlights = chapterHighlights +
                    (newId to Highlight(newId, id, locator, start, end, text, System.currentTimeMillis()))
                runJs("archeion.clearSelection();archeion.addHighlights([{\"id\":$newId,\"start\":$start,\"end\":$end}])")
                binding.highlightButton.visibility = View.GONE
            }
        }
    }

    private fun onHighlightTapped(highlightId: Long) {
        val highlight = chapterHighlights[highlightId] ?: return
        ReaderDialogs.confirmRemoveHighlight(this, highlight) {
            lifecycleScope.launch {
                container.annotations.deleteHighlight(highlightId)
                chapterHighlights = chapterHighlights - highlightId
                runJs("archeion.removeHighlight($highlightId)")
            }
        }
    }

    private fun runJs(script: String) = binding.webView.evaluateJavascript(script, null)

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.web_reader_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_contents -> showContents()
            R.id.action_add_bookmark -> addBookmark()
            R.id.action_bookmarks -> showBookmarks()
            R.id.action_highlights -> showHighlights()
            R.id.action_settings -> ReaderDialogs.settings(this, container.readerSettings)
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    override fun onPause() {
        super.onPause()
        val id = book?.id ?: return
        val locator = currentLocator() ?: return
        val total = publication?.spine?.size ?: return
        container.appScope.launch {
            container.progress.save(id, locator, total)
            container.books.refresh()
        }
    }

    override fun onDestroy() {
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
        fun onPageChanged(page: Int, count: Int) = runOnUiThread { onPage(page, count) }

        @JavascriptInterface
        fun nextChapter() = runOnUiThread { openChapter(chapter + 1, 0f) }

        @JavascriptInterface
        fun previousChapter() = runOnUiThread { openChapter(chapter - 1, 1f) }

        @JavascriptInterface
        fun toggleControls() = runOnUiThread { this@WebReaderActivity.toggleControls() }

        @JavascriptInterface
        fun onSelectionChanged(hasSelection: Boolean) = runOnUiThread {
            binding.highlightButton.visibility = if (hasSelection) View.VISIBLE else View.GONE
        }

        @JavascriptInterface
        fun onHighlightTapped(id: Int) = runOnUiThread { this@WebReaderActivity.onHighlightTapped(id.toLong()) }

        private fun onPage(newPage: Int, count: Int) {
            page = newPage
            pageCount = count.coerceAtLeast(1)
            updateIndicator()
        }
    }

    private companion object {
        fun jsString(value: String) =
            "'" + value.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n") + "'"
    }
}
