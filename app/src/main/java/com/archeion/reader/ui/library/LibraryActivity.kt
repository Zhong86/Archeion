package com.archeion.reader.ui.library

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.archeion.reader.ArcheionApp
import com.archeion.reader.R
import com.archeion.reader.databinding.ActivityLibraryBinding
import com.archeion.reader.domain.Book
import com.archeion.reader.ui.notes.NotesActivity
import com.archeion.reader.ui.reader.ReaderLauncher
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class LibraryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLibraryBinding

    private val viewModel: LibraryViewModel by viewModels {
        viewModelFactory {
            initializer { LibraryViewModel((application as ArcheionApp).container) }
        }
    }

    private val pickBooks =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            viewModel.import(uris)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLibraryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val adapter = BookAdapter(CoverLoader(lifecycleScope), ::openBook, ::showBookMenu)
        binding.bookList.layoutManager = LinearLayoutManager(this)
        binding.bookList.adapter = adapter
        binding.importFab.setOnClickListener { launchImport() }
        binding.emptyImport.setOnClickListener { launchImport() }
        // Collapse the Import button to its icon while scrolling down, so it covers less.
        binding.bookList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0) binding.importFab.shrink() else if (dy < 0) binding.importFab.extend()
            }
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.books.collect { books ->
                        adapter.submitList(books)
                        val empty = books.isEmpty()
                        binding.emptyView.visibility = if (empty) View.VISIBLE else View.GONE
                        binding.importFab.visibility = if (empty) View.GONE else View.VISIBLE
                        supportActionBar?.subtitle =
                            if (empty) null else resources.getQuantityString(R.plurals.book_count, books.size, books.size)
                    }
                }
                launch {
                    viewModel.importing.collect {
                        binding.importProgress.visibility = if (it) View.VISIBLE else View.GONE
                    }
                }
                launch {
                    viewModel.importResults.collect { result ->
                        val message = if (result.failed.isEmpty()) {
                            getString(R.string.import_result, result.imported, result.skipped)
                        } else {
                            getString(R.string.import_failed, result.failed.joinToString())
                        }
                        Toast.makeText(this@LibraryActivity, message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.library_menu, menu)
        // Show where the button takes you: a moon in light mode, a sun in dark mode.
        val dark = (application as ArcheionApp).container.appTheme.isDark(this)
        menu.findItem(R.id.action_toggle_theme).apply {
            setIcon(if (dark) R.drawable.ic_light_mode else R.drawable.ic_dark_mode)
            setTitle(if (dark) R.string.action_light_mode else R.string.action_dark_mode)
        }
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_toggle_theme -> {
                (application as ArcheionApp).container.appTheme.toggle(this)
                return true
            }
            R.id.action_notes -> {
                startActivity(NotesActivity.intent(this))
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun launchImport() {
        pickBooks.launch(arrayOf("application/epub+zip", "application/pdf", MIME_DOCX, "application/octet-stream"))
    }

    private fun openBook(book: Book) {
        startActivity(ReaderLauncher.intentFor(this, book))
    }

    private fun showBookMenu(book: Book, anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add(R.string.action_remove).setOnMenuItemClickListener {
                confirmDelete(book)
                true
            }
            show()
        }
    }

    private fun confirmDelete(book: Book) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete_title)
            .setMessage(getString(R.string.delete_message, book.title))
            .setPositiveButton(R.string.delete_confirm) { _, _ -> viewModel.delete(book) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private companion object {
        const val MIME_DOCX =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    }
}
