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

    /** Optional: a highlight to open at instead of the saved reading position. */
    const val EXTRA_HIGHLIGHT_ID = "highlight_id"

    fun intentFor(context: Context, book: Book): Intent {
        val target = when (book.format) {
            BookFormat.PDF -> PdfReaderActivity::class.java
            BookFormat.EPUB, BookFormat.DOCX -> WebReaderActivity::class.java
        }
        return Intent(context, target).putExtra(EXTRA_BOOK_ID, book.id)
    }

    /** Opens [book] at a highlight (or note), whatever its format. */
    fun intentFor(context: Context, book: Book, highlightId: Long): Intent =
        intentFor(context, book).putExtra(EXTRA_HIGHLIGHT_ID, highlightId)
}
