package com.archeion.reader.ui.reader

import android.content.Context
import android.content.Intent
import com.archeion.reader.domain.Book
import com.archeion.reader.domain.BookFormat
import com.archeion.reader.ui.reader.pdf.PdfReaderActivity
import com.archeion.reader.ui.reader.web.WebReaderActivity

/** Picks the reader screen for a book's format. */
object ReaderLauncher {

    const val EXTRA_BOOK_ID = "book_id"

    fun intentFor(context: Context, book: Book): Intent? {
        val target = when (book.format) {
            BookFormat.PDF -> PdfReaderActivity::class.java
            BookFormat.EPUB -> WebReaderActivity::class.java
            BookFormat.DOCX -> return null
        }
        return Intent(context, target).putExtra(EXTRA_BOOK_ID, book.id)
    }
}
