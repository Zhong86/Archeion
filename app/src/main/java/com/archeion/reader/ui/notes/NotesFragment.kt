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
import androidx.recyclerview.widget.RecyclerView
import com.archeion.reader.ArcheionApp
import com.archeion.reader.R
import com.archeion.reader.databinding.FragmentNotesBinding
import com.archeion.reader.databinding.ItemOutlineBinding
import com.archeion.reader.databinding.SheetNotesOutlineBinding
import com.archeion.reader.domain.Highlight
import com.archeion.reader.domain.NoteEntry
import com.archeion.reader.ui.main.ScreenHost
import com.archeion.reader.ui.reader.ReaderLauncher
import com.archeion.reader.ui.reader.web.WebReaderActivity
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.NumberFormat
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
    private val adapter = NotesAdapter(::edit, ::showInBook, ::showMenu, ::toggleBook)

    private var entries: List<NoteEntry> = emptyList()

    /** Books folded to just their heading. */
    private val collapsed = HashSet<Long>()

    /** Set when showing a single book's notes. */
    private val bookId by lazy { arguments?.getLong(ARG_BOOK_ID, -1)?.takeIf { it > 0 } }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentNotesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        savedInstanceState?.getLongArray(KEY_COLLAPSED)?.let { collapsed.addAll(it.toList()) }
        binding.noteList.layoutManager = LinearLayoutManager(requireContext())
        binding.noteList.adapter = adapter
        binding.contentsFab.setOnClickListener { showOutline() }
        // Collapse the Contents button to its icon while scrolling down, so it covers less.
        binding.noteList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0) binding.contentsFab.shrink() else if (dy < 0) binding.contentsFab.extend()
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLongArray(KEY_COLLAPSED, collapsed.toLongArray())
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
            val loaded = container.annotations.notes(bookId)
            val view = _binding ?: return@launch
            entries = loaded
            render()
            view.emptyView.visibility = if (loaded.isEmpty()) View.VISIBLE else View.GONE
            // The outline only helps once there is more than one section to jump between.
            view.contentsFab.visibility =
                if (NoteRows.outline(loaded, showBooks, ::chapterTitle).size > 1) View.VISIBLE else View.GONE
            (activity as? ScreenHost)?.onScreenSubtitle(
                this@NotesFragment,
                if (loaded.isEmpty()) null else resources.getQuantityString(R.plurals.note_count, loaded.size, loaded.size),
            )
        }
    }

    private val showBooks get() = bookId == null

    private fun render(onShown: (() -> Unit)? = null) {
        adapter.submitList(NoteRows.build(entries, showBooks, collapsed, ::chapterTitle)) { onShown?.invoke() }
    }

    private fun toggleBook(id: Long) {
        if (!collapsed.remove(id)) collapsed += id
        render()
    }

    /** The Contents sheet: books and chapters with counts; a tap jumps to that heading. */
    private fun showOutline() {
        val context = requireContext()
        val items = NoteRows.outline(entries, showBooks, ::chapterTitle)
        val sheet = SheetNotesOutlineBinding.inflate(layoutInflater)
        val dialog = BottomSheetDialog(context)
        for (item in items) {
            val row = ItemOutlineBinding.inflate(layoutInflater, sheet.outline, false)
            row.title.text = item.title
            row.count.text = NumberFormat.getIntegerInstance().format(item.count)
            val chapter = item.level > 0 || !showBooks
            if (chapter) {
                row.title.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
                row.root.setPaddingRelative(row.root.paddingStart + dp(item.level * 16), 0, row.root.paddingEnd, 0)
            } else {
                row.title.setTextAppearance(R.style.TextAppearance_Archeion_BookTitle)
                row.rail.setBackgroundResource(R.color.primary)
            }
            row.root.contentDescription = item.title + ", " +
                resources.getQuantityString(R.plurals.note_count, item.count, item.count)
            row.root.setOnClickListener {
                dialog.dismiss()
                jumpTo(item)
            }
            sheet.outline.addView(row.root)
        }
        dialog.setContentView(sheet.root)
        dialog.show()
    }

    private fun jumpTo(item: OutlineItem) {
        val scroll = {
            val position = NoteRows.positionOf(adapter.currentList, item)
            if (position >= 0) {
                (binding.noteList.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(position, 0)
            }
        }
        // A folded book has no chapter headings to land on, so open it first.
        if (collapsed.remove(item.bookId)) render(scroll) else scroll()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun chapterTitle(h: Highlight) =
        h.chapterTitle ?: getString(R.string.section_number, h.locator.index + 1)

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
        private const val KEY_COLLAPSED = "collapsed_books"

        /** All notes, or only [bookId]'s. */
        fun newInstance(bookId: Long? = null) = NotesFragment().apply {
            if (bookId != null) arguments = bundleOf(ARG_BOOK_ID to bookId)
        }
    }
}
