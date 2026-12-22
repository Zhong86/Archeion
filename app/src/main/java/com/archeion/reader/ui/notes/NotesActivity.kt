package com.archeion.reader.ui.notes

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.PopupMenu
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.archeion.reader.ArcheionApp
import com.archeion.reader.R
import com.archeion.reader.databinding.ActivityNotesBinding
import com.archeion.reader.domain.Highlight
import com.archeion.reader.domain.NoteEntry
import com.archeion.reader.ui.reader.ReaderLauncher
import com.archeion.reader.ui.reader.web.WebReaderActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * Every note, grouped by book then chapter; or one book's notes when opened from its reader.
 * Notes are read, edited and deleted here; they are created from selected text in the reader.
 */
class NotesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityNotesBinding
    private val container by lazy { (application as ArcheionApp).container }
    private val adapter = NotesAdapter(::edit, ::showInBook, ::showMenu)

    /** Set when showing a single book's notes. */
    private val bookId by lazy { intent.getLongExtra(EXTRA_BOOK_ID, -1).takeIf { it > 0 } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityNotesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.noteList.layoutManager = LinearLayoutManager(this)
        binding.noteList.adapter = adapter
        setTitle(R.string.action_notes)
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun reload() {
        lifecycleScope.launch {
            val single = bookId
            val entries = container.annotations.notes(single)
            if (single != null) {
                val title = entries.firstOrNull()?.bookTitle ?: container.books.get(single)?.title
                title?.let { setTitle(getString(R.string.notes_title_book, it)) }
            }
            adapter.submitList(NoteRows.build(entries, showBooks = single == null, ::chapterTitle))
            binding.emptyView.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
            supportActionBar?.subtitle = if (entries.isEmpty()) null
            else resources.getQuantityString(R.plurals.note_count, entries.size, entries.size)
        }
    }

    private fun chapterTitle(h: Highlight) =
        h.chapterTitle ?: getString(R.string.chapter_number, h.locator.index + 1)

    private fun edit(entry: NoteEntry) {
        val h = entry.highlight
        NoteEditor.show(
            this, h, getString(R.string.note_location, entry.bookTitle, chapterTitle(h)),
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
        PopupMenu(this, anchor).apply {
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
        MaterialAlertDialogBuilder(this)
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

    /**
     * Opened from a reader: hand the note back so that reader jumps to it. Opened from the
     * library: start the reader at the note.
     */
    private fun showInBook(entry: NoteEntry) {
        val h = entry.highlight
        if (callingActivity != null) {
            setResult(Activity.RESULT_OK, Intent().putExtra(WebReaderActivity.EXTRA_HIGHLIGHT_ID, h.id))
            finish()
            return
        }
        startActivity(
            Intent(this, WebReaderActivity::class.java)
                .putExtra(ReaderLauncher.EXTRA_BOOK_ID, h.bookId)
                .putExtra(WebReaderActivity.EXTRA_HIGHLIGHT_ID, h.id),
        )
    }

    companion object {
        private const val EXTRA_BOOK_ID = "notes_book_id"

        /** All notes, or only [bookId]'s. */
        fun intent(context: Context, bookId: Long? = null): Intent =
            Intent(context, NotesActivity::class.java).apply { bookId?.let { putExtra(EXTRA_BOOK_ID, it) } }
    }
}
