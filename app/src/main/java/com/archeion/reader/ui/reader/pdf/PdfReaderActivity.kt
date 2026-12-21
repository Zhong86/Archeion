package com.archeion.reader.ui.reader.pdf

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.archeion.reader.ArcheionApp
import com.archeion.reader.R
import com.archeion.reader.databinding.ActivityPdfReaderBinding
import com.archeion.reader.domain.Book
import com.archeion.reader.domain.Locator
import com.archeion.reader.format.pdf.PdfDocument
import com.archeion.reader.ui.reader.ReaderDialogs
import com.archeion.reader.ui.reader.ReaderLauncher
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class PdfReaderActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfReaderBinding
    private val container by lazy { (application as ArcheionApp).container }
    private val layoutManager by lazy { LinearLayoutManager(this) }

    private var book: Book? = null
    private var document: PdfDocument? = null
    private var adapter: PdfPageAdapter? = null
    private var zoomJob: Job? = null

    private val closeZoom = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = hideZoom()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPdfReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)
        onBackPressedDispatcher.addCallback(this, closeZoom)

        binding.pages.layoutManager = layoutManager
        binding.pages.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) = updateIndicator()
        })
        // Rotation is handled in place (see manifest), so re-layout pages when the width changes.
        binding.pages.addOnLayoutChangeListener { v, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) applyWidth(v.width)
        }

        val bookId = intent.getLongExtra(ReaderLauncher.EXTRA_BOOK_ID, -1)
        lifecycleScope.launch { load(bookId) }
    }

    private suspend fun load(bookId: Long) {
        val loaded = container.books.get(bookId)
        val doc = loaded?.let { runCatching { PdfDocument.open(File(it.filePath)) }.getOrNull() }
        if (loaded == null || doc == null) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        book = loaded
        document = doc
        title = loaded.title
        container.books.markOpened(loaded.id)

        val pageAdapter = PdfPageAdapter(doc, lifecycleScope, ::showZoom)
        adapter = pageAdapter
        binding.pages.adapter = pageAdapter
        binding.loading.visibility = View.GONE

        val saved = container.progress.get(loaded.id)
        binding.pages.post {
            pageAdapter.pageWidth = binding.pages.width
            saved?.let { restore(it) }
            updateIndicator()
        }
    }

    private fun applyWidth(width: Int) {
        val pageAdapter = adapter ?: return
        val position = currentLocator()
        pageAdapter.pageWidth = width
        position?.let { restore(it) }
    }

    private fun currentLocator(): Locator? {
        val pageAdapter = adapter ?: return null
        val first = layoutManager.findFirstVisibleItemPosition()
        if (first == RecyclerView.NO_POSITION) return null
        val view = layoutManager.findViewByPosition(first) ?: return Locator(first)
        val height = pageAdapter.pageHeight(first).coerceAtLeast(1)
        return Locator(first, (-view.top.toFloat() / height).coerceIn(0f, 1f))
    }

    private fun restore(locator: Locator) {
        val pageAdapter = adapter ?: return
        val index = locator.index.coerceIn(0, (pageAdapter.itemCount - 1).coerceAtLeast(0))
        val offset = (locator.progression * pageAdapter.pageHeight(index)).toInt()
        layoutManager.scrollToPositionWithOffset(index, -offset)
    }

    private fun updateIndicator() {
        val count = document?.pageCount ?: return
        val first = layoutManager.findFirstVisibleItemPosition()
        if (first == RecyclerView.NO_POSITION) return
        binding.pageIndicator.text = getString(R.string.page_indicator, first + 1, count)
    }

    private fun showZoom(index: Int) {
        val doc = document ?: return
        if (index == RecyclerView.NO_POSITION) return
        zoomJob?.cancel()
        zoomJob = lifecycleScope.launch {
            val width = (binding.root.width * ZOOM_RENDER_SCALE).toInt().coerceAtMost(MAX_ZOOM_WIDTH)
            val bitmap = doc.render(index, width) ?: return@launch
            binding.zoomView.setImageBitmap(bitmap)
            binding.zoomView.visibility = View.VISIBLE
            closeZoom.isEnabled = true
        }
    }

    private fun hideZoom() {
        zoomJob?.cancel()
        binding.zoomView.visibility = View.GONE
        binding.zoomView.setImageDrawable(null)
        closeZoom.isEnabled = false
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.pdf_reader_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_add_bookmark -> addBookmark()
            R.id.action_bookmarks -> showBookmarks()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun addBookmark() {
        val id = book?.id ?: return
        val locator = currentLocator() ?: return
        lifecycleScope.launch {
            container.annotations.addBookmark(id, locator, getString(R.string.bookmark_page, locator.index + 1))
            Toast.makeText(this@PdfReaderActivity, R.string.bookmark_added, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showBookmarks() {
        val id = book?.id ?: return
        lifecycleScope.launch {
            ReaderDialogs.bookmarks(
                this@PdfReaderActivity,
                container.annotations.bookmarks(id),
                onOpen = { restore(it.locator) },
                onDelete = { b -> lifecycleScope.launch { container.annotations.deleteBookmark(b.id) } },
            )
        }
    }

    override fun onPause() {
        super.onPause()
        val id = book?.id ?: return
        val locator = currentLocator() ?: return
        val total = document?.pageCount ?: return
        container.appScope.launch {
            container.progress.save(id, locator, total)
            container.books.refresh()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        val doc = document ?: return
        // The activity scope is already cancelled; close on a scope that outlives it.
        container.appScope.launch { doc.close() }
    }

    private companion object {
        const val ZOOM_RENDER_SCALE = 2f
        const val MAX_ZOOM_WIDTH = 2400
    }
}
