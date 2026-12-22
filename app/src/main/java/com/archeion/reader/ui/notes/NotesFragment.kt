package com.archeion.reader.ui.notes

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.archeion.reader.ArcheionApp
import com.archeion.reader.R
import com.archeion.reader.databinding.FragmentNotesBinding
import com.archeion.reader.domain.Highlight
import com.archeion.reader.domain.NoteEntry
import com.archeion.reader.ui.main.ScreenHost
import com.archeion.reader.ui.reader.ReaderLauncher
import com.archeion.reader.ui.reader.web.WebReaderActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * Every note, grouped by book then chapter; or one book's notes. Notes are read, edited and
 * deleted here; they are created from selected text in the reader.
 */
class NotesFragment : Fragment() {

    /** Lets a host decide what "Show in book" does; without one the reader is started. */
    interface Host {
        fun onShowNote(highlight: Highlight)
    }

    private var _binding: FragmentNotesBinding? = null
    private val binding get() = _binding!!
    private val container by lazy { (requireActivity().application as ArcheionApp).container }
    private val adapter = NotesAdapter(::edit, ::showInBook, ::showMenu)

    /** Set when showing a single book's notes. */
    private val bookId by lazy { arguments?.getLong(ARG_BOOK_ID, -1)?.takeIf { it > 0 } }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentNotesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.noteList.layoutManager = LinearLayoutManager(requireContext())
        binding.noteList.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    /** Tabs are hidden rather than paused, so refresh when this one comes back into view. */
    override fun onHiddenChanged(hidden: Boolean) {
        if (!hidden) reload()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun reload() {
        viewLifecycleOwner.lifecycleScope.launch {
            val entries = container.annotations.notes(bookId)
            val view = _binding ?: return@launch
            adapter.submitList(NoteRows.build(entries, showBooks = bookId == null, ::chapterTitle))
            view.emptyView.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
            (activity as? ScreenHost)?.onScreenSubtitle(
                this@NotesFragment,
                if (entries.isEmpty()) null else resources.getQuantityString(R.plurals.note_count, entries.size, entries.size),
            )
        }
    }

    private fun chapterTitle(h: Highlight) =
        h.chapterTitle ?: getString(R.string.chapter_number, h.locator.index + 1)

    private fun edit(entry: NoteEntry) {
        val h = entry.highlight
        NoteEditor.show(
            requireContext(), h, getString(R.string.note_location, entry.bookTitle, chapterTitle(h)),
            onSave = { text ->
                lifecycleScope.launch {
                    container.annotations.updateNote(h.id, text)
                    reload()
                }
            },
            onDelete = { delete(h) },
        )
    }

    private fun showMenu(entry: NoteEntry, anchor: View) {
        PopupMenu(requireContext(), anchor).apply {
            menu.add(R.string.notes_edit).setOnMenuItemClickListener {
                edit(entry)
                true
            }
            menu.add(R.string.delete).setOnMenuItemClickListener {
                confirmDelete(entry.highlight)
                true
            }
            show()
        }
    }

    private fun confirmDelete(h: Highlight) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.note_delete_title)
            .setMessage(R.string.note_delete_message)
            .setPositiveButton(R.string.delete) { _, _ -> delete(h) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun delete(h: Highlight) {
        lifecycleScope.launch {
            container.annotations.deleteHighlight(h.id)
            reload()
        }
    }

    private fun showInBook(entry: NoteEntry) {
        val h = entry.highlight
        val host = activity as? Host
        if (host != null) {
            host.onShowNote(h)
            return
        }
        startActivity(
            Intent(requireContext(), WebReaderActivity::class.java)
                .putExtra(ReaderLauncher.EXTRA_BOOK_ID, h.bookId)
                .putExtra(WebReaderActivity.EXTRA_HIGHLIGHT_ID, h.id),
        )
    }

    companion object {
        private const val ARG_BOOK_ID = "book_id"

        /** All notes, or only [bookId]'s. */
        fun newInstance(bookId: Long? = null) = NotesFragment().apply {
            if (bookId != null) arguments = bundleOf(ARG_BOOK_ID to bookId)
        }
    }
}
