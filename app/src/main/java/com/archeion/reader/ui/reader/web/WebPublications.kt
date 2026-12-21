package com.archeion.reader.ui.reader.web

import com.archeion.reader.domain.Book
import com.archeion.reader.domain.BookFormat
import com.archeion.reader.format.docx.DocxPublication
import com.archeion.reader.format.epub.EpubPublication
import com.archeion.reader.format.web.WebPublication
import java.io.File

/** Opens the books that the WebView reader can show. Call off the main thread. */
object WebPublications {
    fun open(book: Book): WebPublication = when (book.format) {
        BookFormat.EPUB -> EpubPublication.open(File(book.filePath), book.title)
        BookFormat.DOCX -> DocxPublication.open(File(book.filePath), book.title)
        BookFormat.PDF -> throw IllegalArgumentException("PDF is not a web publication")
    }
}
