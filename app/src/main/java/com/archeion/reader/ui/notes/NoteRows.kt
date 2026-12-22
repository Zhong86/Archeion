package com.archeion.reader.ui.notes

import com.archeion.reader.domain.Highlight
import com.archeion.reader.domain.NoteEntry

/** One row of the Notes list: a book heading, a chapter heading, or a note. */
sealed interface NoteRow {
    data class BookHeader(val bookId: Long, val title: String) : NoteRow
    data class ChapterHeader(val bookId: Long, val title: String) : NoteRow
    data class Note(val entry: NoteEntry) : NoteRow
}

object NoteRows {

    /**
     * Interleaves headings with [entries], which must already be in book then reading order.
     * Book headings are left out when the list shows a single book.
     */
    fun build(entries: List<NoteEntry>, showBooks: Boolean, chapterTitle: (Highlight) -> String): List<NoteRow> {
        val rows = ArrayList<NoteRow>()
        var lastBook: Long? = null
        var lastChapter: String? = null
        for (entry in entries) {
            val h = entry.highlight
            if (h.bookId != lastBook) {
                if (showBooks) rows += NoteRow.BookHeader(h.bookId, entry.bookTitle)
                lastBook = h.bookId
                lastChapter = null
            }
            val chapterKey = h.locator.href ?: h.locator.index.toString()
            if (chapterKey != lastChapter) {
                rows += NoteRow.ChapterHeader(h.bookId, chapterTitle(h))
                lastChapter = chapterKey
            }
            rows += NoteRow.Note(entry)
        }
        return rows
    }
}
