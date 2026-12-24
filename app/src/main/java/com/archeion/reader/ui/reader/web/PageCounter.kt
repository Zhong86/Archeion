package com.archeion.reader.ui.reader.web

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Counts every chapter's pages for a whole-book "page / total", like print page numbers but
 * for this screen and these settings. It loads each chapter in turn into an invisible WebView
 * that has the reader's size, stylesheet and script, and records how many pages it laid out.
 *
 * Counts are saved per book and per layout (settings and size), so a book is counted once
 * and again only after its text size, margins or the screen size change.
 */
class PageCounter(
    private val view: WebView,
    private val prefs: SharedPreferences,
    /** Called with every chapter's page count when known, or null while counting. */
    private val onCounts: (IntArray?) -> Unit,
) {
    private var server: PublicationServer? = null
    private var spine: List<String> = emptyList()
    private var counts = IntArray(0)
    private var next = 0
    private var storeKey: String? = null
    private var running = false

    init {
        configure()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure() {
        view.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            textZoom = 100
        }
        view.addJavascriptInterface(Bridge(), "ArcheionBridge")
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                server?.serve(request.url)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
        }
    }

    /** Uses saved counts for this [layoutKey] if there are any, else counts every chapter. */
    fun start(server: PublicationServer, spine: List<String>, bookId: Long, layoutKey: String) {
        stop()
        this.server = server
        this.spine = spine
        val key = "$bookId|${layoutKey.hashCode()}"
        storeKey = key
        val saved = prefs.getString(key, null)?.split(',')?.mapNotNull { it.toIntOrNull() }
        if (saved != null && saved.size == spine.size) {
            counts = saved.toIntArray()
            onCounts(counts)
            return
        }
        onCounts(null)
        counts = IntArray(spine.size)
        next = 0
        running = true
        loadNext()
    }

    fun stop() {
        if (!running) return
        running = false
        view.stopLoading()
        view.loadUrl("about:blank")
    }

    fun destroy() {
        stop()
        view.destroy()
    }

    private fun loadNext() {
        val srv = server ?: return
        if (next >= spine.size) {
            running = false
            storeKey?.let { prefs.edit().putString(it, counts.joinToString(",")).apply() }
            onCounts(counts)
            return
        }
        view.loadUrl(srv.urlFor(spine[next], 0f))
    }

    private fun counted(count: Int) {
        if (!running || next >= counts.size) return
        counts[next] = count.coerceAtLeast(1)
        next++
        loadNext()
    }

    /** reader.js reports each laid-out chapter here; the other calls don't apply to counting. */
    private inner class Bridge {
        @JavascriptInterface
        fun onReady(page: Int, count: Int) {
            view.post { counted(count) }
        }

        @JavascriptInterface
        fun onPageChanged(page: Int, count: Int, original: String, section: String) = Unit

        @JavascriptInterface
        fun nextChapter() = Unit

        @JavascriptInterface
        fun previousChapter() = Unit

        @JavascriptInterface
        fun onSelectionChanged(hasSelection: Boolean) = Unit

        @JavascriptInterface
        fun onHighlightTapped(id: Int) = Unit
    }
}
