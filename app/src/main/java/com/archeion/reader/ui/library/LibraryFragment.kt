package com.archeion.reader.ui.library

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.archeion.reader.ArcheionApp
import com.archeion.reader.R
import com.archeion.reader.databinding.FragmentLibraryBinding
import com.archeion.reader.domain.Book
import com.archeion.reader.ui.main.ScreenHost
import com.archeion.reader.ui.reader.ReaderLauncher
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/** The Library tab: imported books as cards, with Import. */
class LibraryFragment : Fragment() {

    private var _binding: FragmentLibraryBinding? = null
    private val binding get() = _binding!!

    private val viewModel: LibraryViewModel by lazy {
        val factory = viewModelFactory {
            initializer { LibraryViewModel((requireActivity().application as ArcheionApp).container) }
        }
        ViewModelProvider(this, factory)[LibraryViewModel::class.java]
    }

    private val pickBooks =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            viewModel.import(uris)
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentLibraryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val adapter = BookAdapter(CoverLoader(viewLifecycleOwner.lifecycleScope), ::openBook, ::showBookMenu)
        binding.bookList.layoutManager = LinearLayoutManager(requireContext())
        binding.bookList.adapter = adapter
        binding.importFab.setOnClickListener { launchImport() }
        binding.emptyImport.setOnClickListener { launchImport() }
        // Collapse the Import button to its icon while scrolling down, so it covers less.
        binding.bookList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0) binding.importFab.shrink() else if (dy < 0) binding.importFab.extend()
            }
        })

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.books.collect { books ->
                        adapter.submitList(books)
                        val empty = books.isEmpty()
                        binding.emptyView.visibility = if (empty) View.VISIBLE else View.GONE
                        binding.importFab.visibility = if (empty) View.GONE else View.VISIBLE
                        (activity as? ScreenHost)?.onScreenSubtitle(
                            this@LibraryFragment,
                            if (empty) null else resources.getQuantityString(R.plurals.book_count, books.size, books.size),
                        )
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
                        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun launchImport() {
        pickBooks.launch(arrayOf("application/epub+zip", "application/pdf", MIME_DOCX, "application/octet-stream"))
    }

    private fun openBook(book: Book) {
        startActivity(ReaderLauncher.intentFor(requireContext(), book))
    }

    private fun showBookMenu(book: Book, anchor: View) {
        PopupMenu(requireContext(), anchor).apply {
            menu.add(R.string.action_remove).setOnMenuItemClickListener {
                confirmDelete(book)
                true
            }
            show()
        }
    }

    private fun confirmDelete(book: Book) {
        MaterialAlertDialogBuilder(requireContext())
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
