package com.archeion.reader.ui.reader.pdf

import android.graphics.Bitmap
import android.util.LruCache
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.archeion.reader.databinding.ItemPdfPageBinding
import com.archeion.reader.format.pdf.PdfDocument
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class PdfPageAdapter(
    private val document: PdfDocument,
    private val scope: CoroutineScope,
    private val onPageTap: (Int) -> Unit,
) : RecyclerView.Adapter<PdfPageAdapter.Holder>() {

    /** Rendered pages; sized to a fraction of the heap so old devices don't run out. */
    private val cache = object : LruCache<Int, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 6).toInt(),
    ) {
        override fun sizeOf(key: Int, value: Bitmap) = value.byteCount
    }

    /** Width that pages are laid out and rendered at; set once the list is measured. */
    var pageWidth = 0
        set(value) {
            if (field == value) return
            field = value
            cache.evictAll()
            notifyDataSetChanged()
        }

    inner class Holder(val binding: ItemPdfPageBinding) : RecyclerView.ViewHolder(binding.root) {
        var job: Job? = null
    }

    override fun getItemCount() = document.pageCount

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemPdfPageBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.job?.cancel()
        val image = holder.binding.page
        image.layoutParams = image.layoutParams.apply {
            height = pageHeight(position)
        }
        image.setOnClickListener { onPageTap(holder.bindingAdapterPosition) }
        val cached = cache.get(position)
        if (cached != null) {
            image.setImageBitmap(cached)
            return
        }
        image.setImageDrawable(null)
        if (pageWidth == 0) return
        val width = renderWidth()
        holder.job = scope.launch {
            val bitmap = document.render(position, width) ?: return@launch
            cache.put(position, bitmap)
            if (holder.bindingAdapterPosition == position) image.setImageBitmap(bitmap)
        }
    }

    override fun onViewRecycled(holder: Holder) {
        holder.job?.cancel()
        holder.binding.page.setImageDrawable(null)
    }

    fun pageHeight(position: Int): Int =
        if (pageWidth == 0) 1 else (pageWidth * document.pages[position].aspect).toInt()

    /** Caps the bitmap size: rendering wider than this only costs memory on a phone screen. */
    private fun renderWidth() = pageWidth.coerceAtMost(MAX_RENDER_WIDTH)

    private companion object {
        const val MAX_RENDER_WIDTH = 1440
    }
}
