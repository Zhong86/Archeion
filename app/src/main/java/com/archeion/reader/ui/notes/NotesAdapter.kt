package com.archeion.reader.ui.notes

import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.archeion.reader.R
import com.archeion.reader.databinding.ItemNoteBinding
import com.archeion.reader.databinding.ItemNoteChapterBinding
import com.archeion.reader.databinding.ItemNoteHeaderBinding
import com.archeion.reader.domain.NoteEntry
import java.text.NumberFormat

class NotesAdapter(
    private val onOpen: (NoteEntry) -> Unit,
    private val onShowInBook: (NoteEntry) -> Unit,
    private val onMore: (NoteEntry, View) -> Unit,
    private val onToggleBook: (Long) -> Unit,
) : ListAdapter<NoteRow, RecyclerView.ViewHolder>(Diff) {

    private class HeaderHolder(val binding: ItemNoteHeaderBinding) : RecyclerView.ViewHolder(binding.root)
    private class ChapterHolder(val binding: ItemNoteChapterBinding) : RecyclerView.ViewHolder(binding.root)
    private class NoteHolder(val binding: ItemNoteBinding) : RecyclerView.ViewHolder(binding.root)

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is NoteRow.BookHeader -> TYPE_BOOK
        is NoteRow.ChapterHeader -> TYPE_CHAPTER
        is NoteRow.Note -> TYPE_NOTE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_BOOK -> HeaderHolder(ItemNoteHeaderBinding.inflate(inflater, parent, false))
            TYPE_CHAPTER -> ChapterHolder(ItemNoteChapterBinding.inflate(inflater, parent, false))
            else -> NoteHolder(ItemNoteBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is NoteRow.BookHeader -> bindBook((holder as HeaderHolder).binding, row)
            is NoteRow.ChapterHeader -> (holder as ChapterHolder).binding.header.apply {
                text = context.getString(R.string.notes_chapter_count, row.title, row.count)
                ViewCompat.setAccessibilityHeading(this, true)
            }
            is NoteRow.Note -> bindNote((holder as NoteHolder).binding, row.entry)
        }
    }

    private fun bindBook(binding: ItemNoteHeaderBinding, row: NoteRow.BookHeader) {
        val context = binding.root.context
        val count = context.resources.getQuantityString(R.plurals.note_count, row.count, row.count)
        binding.header.text = row.title
        binding.count.text = NumberFormat.getIntegerInstance().format(row.count)
        // Chevron points down when open, sideways when folded.
        binding.chevron.rotation = if (row.expanded) 0f else -90f
        binding.root.contentDescription = context.getString(R.string.notes_book_header_description, row.title, count)
        ViewCompat.setStateDescription(
            binding.root, context.getString(if (row.expanded) R.string.state_expanded else R.string.state_collapsed),
        )
        ViewCompat.setAccessibilityHeading(binding.root, true)
        binding.root.setOnClickListener { onToggleBook(row.bookId) }
    }

    private fun bindNote(binding: ItemNoteBinding, entry: NoteEntry) {
        val h = entry.highlight
        binding.quote.text = h.text.replace(Regex("\\s+"), " ").trim()
        binding.note.text = h.note
        binding.updated.text = DateUtils.getRelativeTimeSpanString(
            h.updatedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
        )
        binding.root.setOnClickListener { onOpen(entry) }
        binding.showInBook.setOnClickListener { onShowInBook(entry) }
        binding.more.setOnClickListener { onMore(entry, it) }
    }

    private object Diff : DiffUtil.ItemCallback<NoteRow>() {
        override fun areItemsTheSame(a: NoteRow, b: NoteRow) = when {
            a is NoteRow.Note && b is NoteRow.Note -> a.entry.highlight.id == b.entry.highlight.id
            a is NoteRow.BookHeader && b is NoteRow.BookHeader -> a.bookId == b.bookId
            a is NoteRow.ChapterHeader && b is NoteRow.ChapterHeader -> a.bookId == b.bookId && a.key == b.key
            else -> false
        }

        override fun areContentsTheSame(a: NoteRow, b: NoteRow) = a == b
    }

    private companion object {
        const val TYPE_BOOK = 0
        const val TYPE_CHAPTER = 1
        const val TYPE_NOTE = 2
    }
}
