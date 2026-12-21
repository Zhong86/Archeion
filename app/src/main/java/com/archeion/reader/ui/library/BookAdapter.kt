package com.archeion.reader.ui.library

import android.view.LayoutInflater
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
    private val onLongClick: (Book) -> Unit,
) : ListAdapter<Book, BookAdapter.Holder>(Diff) {

    inner class Holder(private val binding: ItemBookBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(book: Book) {
            binding.title.text = book.title
            binding.subtitle.text =
                book.author ?: binding.root.context.getString(R.string.unknown_author)
            binding.formatBadge.text = book.format.label
            covers.load(binding.cover, book.coverPath)
            binding.root.setOnClickListener { onClick(book) }
            binding.root.setOnLongClickListener {
                onLongClick(book)
                true
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemBookBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    private object Diff : DiffUtil.ItemCallback<Book>() {
        override fun areItemsTheSame(a: Book, b: Book) = a.id == b.id
        override fun areContentsTheSame(a: Book, b: Book) = a == b
    }
}
