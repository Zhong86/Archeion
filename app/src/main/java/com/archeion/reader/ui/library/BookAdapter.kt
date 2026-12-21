package com.archeion.reader.ui.library

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.archeion.reader.R
import com.archeion.reader.databinding.ItemBookBinding
import com.archeion.reader.domain.Book

class BookAdapter(
    private val covers: CoverLoader,
    private val onClick: (Book) -> Unit,
    private val onMore: (Book, View) -> Unit,
) : ListAdapter<Book, BookAdapter.Holder>(Diff) {

    inner class Holder(private val binding: ItemBookBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(book: Book) {
            val context = binding.root.context
            val author = book.author ?: context.getString(R.string.unknown_author)
            binding.title.text = book.title
            binding.subtitle.text = author
            binding.formatBadge.text = book.format.label
            binding.coverInitial.text = book.title.trim().take(1).uppercase()
            covers.load(binding.cover, book.coverPath)

            val progress = book.progress
            val progressLabel = when {
                progress == null -> context.getString(R.string.progress_new)
                progress >= DONE -> context.getString(R.string.progress_done)
                else -> context.getString(R.string.percent, (progress * 100).toInt())
            }
            binding.progressText.text = progressLabel
            binding.progressBar.visibility = if (progress == null) View.INVISIBLE else View.VISIBLE
            binding.progressBar.progress = ((progress ?: 0f) * 100).toInt()

            // One spoken summary for the card instead of five separate fragments.
            binding.root.contentDescription =
                context.getString(R.string.book_description, book.title, author, book.format.label, progressLabel)
            binding.more.contentDescription = context.getString(R.string.book_more_options, book.title)

            binding.root.setOnClickListener { onClick(book) }
            binding.root.setOnLongClickListener {
                onMore(book, binding.more)
                true
            }
            binding.more.setOnClickListener { onMore(book, it) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemBookBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    private object Diff : DiffUtil.ItemCallback<Book>() {
        override fun areItemsTheSame(a: Book, b: Book) = a.id == b.id
        override fun areContentsTheSame(a: Book, b: Book) = a == b
    }

    private companion object {
        /** Treat the last page as finished: progress is measured at the start of a page. */
        const val DONE = 0.98f
    }
}
