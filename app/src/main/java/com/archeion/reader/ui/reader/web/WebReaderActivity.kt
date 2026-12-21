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
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.archeion.reader.ArcheionApp
import com.archeion.reader.R
import com.archeion.reader.databinding.ActivityWebReaderBinding
import com.archeion.reader.domain.Book
import com.archeion.reader.domain.Locator
import com.archeion.reader.format.web.WebPublication
import com.archeion.reader.ui.reader.ReaderLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reader for books shown as HTML documents: EPUB, and DOCX after conversion. */
class WebReaderActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWebReaderBinding
    private val container by lazy { (application as ArcheionApp).container }

    private var book: Book? = null
    private var publication: WebPublication? = null
    private var server: PublicationServer? = null

    private var chapter = 0
    private var page = 0
    private var pageCount = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWebReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)
        supportActionBar?.hide()
        configureWebView()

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
        server = PublicationServer(opened, assets) { "" }
        title = opened.title
        container.books.markOpened(loaded.id)

        val saved = container.progress.get(loaded.id)
        val index = saved?.href?.let { opened.spine.indexOf(it) }?.takeIf { it >= 0 }
            ?: saved?.index?.coerceIn(0, opened.spine.lastIndex)
            ?: 0
        openChapter(index, saved?.progression ?: 0f)
    }

    private fun openChapter(index: Int, progression: Float = 0f, fragment: String? = null) {
        val pub = publication ?: return
        val srv = server ?: return
        if (index !in pub.spine.indices) return
        chapter = index
        page = 0
        pageCount = 1
        binding.loading.visibility = View.VISIBLE
        val url = srv.urlFor(pub.spine[index], progression.takeIf { fragment == null }, fragment)
        binding.webView.loadUrl(url)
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

    private fun updateIndicator() {
        val total = publication?.spine?.size ?: return
        binding.indicator.text =
            getString(R.string.chapter_indicator, chapter + 1, total, page + 1, pageCount)
    }

    private fun toggleControls() {
        val bar = supportActionBar ?: return
        if (bar.isShowing) bar.hide() else bar.show()
    }

    private fun showContents() {
        val pub = publication ?: return
        if (pub.toc.isEmpty()) {
            Toast.makeText(this, R.string.no_contents, Toast.LENGTH_SHORT).show()
            return
        }
        val labels = pub.toc.map { "    ".repeat(it.depth.coerceAtMost(4)) + it.title }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.action_contents)
            .setItems(labels) { _, which ->
                val entry = pub.toc[which]
                val index = pub.spine.indexOf(entry.path)
                if (index >= 0) openChapter(index, 0f, entry.fragment)
                supportActionBar?.hide()
            }
            .show()
    }

    private fun runJs(script: String) = binding.webView.evaluateJavascript(script, null)

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.web_reader_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.action_contents) {
            showContents()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onPause() {
        super.onPause()
        val id = book?.id ?: return
        val locator = currentLocator() ?: return
        container.appScope.launch { container.progress.save(id, locator) }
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
            binding.loading.visibility = View.GONE
            onPage(page, count)
        }

        @JavascriptInterface
        fun onPageChanged(page: Int, count: Int) = runOnUiThread { onPage(page, count) }

        @JavascriptInterface
        fun nextChapter() = runOnUiThread { openChapter(chapter + 1, 0f) }

        @JavascriptInterface
        fun previousChapter() = runOnUiThread { openChapter(chapter - 1, 1f) }

        @JavascriptInterface
        fun toggleControls() = runOnUiThread { this@WebReaderActivity.toggleControls() }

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
