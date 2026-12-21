package com.archeion.reader.format

import com.archeion.reader.domain.BookFormat
import com.archeion.reader.format.epub.EpubParser
import com.archeion.reader.format.pdf.PdfParser
import java.io.File

class BookMetadata(
    val title: String,
    val author: String? = null,
    /** Encoded image bytes (JPEG/PNG), or null when the book has no cover. */
    val cover: ByteArray? = null,
)

/** Reads display metadata from a stored book file. Must not throw for merely odd files. */
interface BookParser {
    fun parse(file: File, fallbackTitle: String): BookMetadata
}

/** Used for any format that has no richer parser yet: the title comes from the file name. */
object FileNameParser : BookParser {
    override fun parse(file: File, fallbackTitle: String) = BookMetadata(title = fallbackTitle)
}

object BookParsers {
    fun forFormat(format: BookFormat): BookParser = when (format) {
        BookFormat.PDF -> PdfParser
        BookFormat.EPUB -> EpubParser
        BookFormat.DOCX -> FileNameParser
    }
}
