package com.archeion.reader.ui.library

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.recyclerview.widget.LinearLayoutManager
import com.archeion.reader.ArcheionApp
import com.archeion.reader.R
import com.archeion.reader.databinding.ActivityLibraryBinding
import com.archeion.reader.domain.Book
import com.archeion.reader.ui.reader.ReaderLauncher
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

        val adapter = BookAdapter(CoverLoader(lifecycleScope), ::openBook, ::confirmDelete)
        binding.bookList.layoutManager = LinearLayoutManager(this)
        binding.bookList.adapter = adapter

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.books.collect { books ->
                        adapter.submitList(books)
                        binding.emptyView.visibility =
                            if (books.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
                    }
                }
                launch {
                    viewModel.importing.collect {
                        binding.importProgress.visibility =
                            if (it) android.view.View.VISIBLE else android.view.View.GONE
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
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.action_import) {
            pickBooks.launch(
                arrayOf("application/epub+zip", "application/pdf", MIME_DOCX, "application/octet-stream"),
            )
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun openBook(book: Book) {
        val intent = ReaderLauncher.intentFor(this, book)
        if (intent == null) {
            Toast.makeText(
                this, getString(R.string.format_not_ready, book.format.label), Toast.LENGTH_SHORT,
            ).show()
            return
        }
        startActivity(intent)
    }

    private fun confirmDelete(book: Book) {
        AlertDialog.Builder(this)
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
