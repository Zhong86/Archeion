package com.archeion.reader.ui.notes

import com.archeion.reader.domain.Highlight
import com.archeion.reader.domain.NoteEntry

/** One row of the Notes list: a book heading, a chapter heading, or a note. */
sealed interface NoteRow {
    data class BookHeader(val bookId: Long, val title: String, val count: Int, val expanded: Boolean) : NoteRow
    data class ChapterHeader(val bookId: Long, val key: String, val title: String, val count: Int) : NoteRow
    data class Note(val entry: NoteEntry) : NoteRow
}

/** An entry of the Contents outline: a book (level 0) or one of its chapters (level 1). */
data class OutlineItem(val level: Int, val bookId: Long, val chapterKey: String?, val title: String, val count: Int)

object NoteRows {

    /**
     * Interleaves headings with [entries], which must already be in book then reading order.
     * Book headings are left out when the list shows a single book; books in [collapsed] show
     * only their heading.
     */
    fun build(
        entries: List<NoteEntry>,
        showBooks: Boolean,
        collapsed: Set<Long> = emptySet(),
        chapterTitle: (Highlight) -> String,
    ): List<NoteRow> {
        val rows = ArrayList<NoteRow>()
        for (book in groupBooks(entries)) {
            val expanded = !showBooks || book.bookId !in collapsed
            if (showBooks) rows += NoteRow.BookHeader(book.bookId, book.title, book.size, expanded)
            if (!expanded) continue
            for (chapter in book.chapters) {
                rows += NoteRow.ChapterHeader(book.bookId, chapter.key, chapterTitle(chapter.notes.first().highlight), chapter.notes.size)
                chapter.notes.forEach { rows += NoteRow.Note(it) }
            }
        }
        return rows
    }

    /** The Contents outline: books (when several are shown) and their chapters, with note counts. */
    fun outline(entries: List<NoteEntry>, showBooks: Boolean, chapterTitle: (Highlight) -> String): List<OutlineItem> =
        groupBooks(entries).flatMap { book ->
            val chapters = book.chapters.map {
                OutlineItem(if (showBooks) 1 else 0, book.bookId, it.key, chapterTitle(it.notes.first().highlight), it.notes.size)
            }
            if (showBooks) listOf(OutlineItem(0, book.bookId, null, book.title, book.size)) + chapters else chapters
        }

    /** Position of the heading for [item] in [rows], or -1 if it isn't shown. */
    fun positionOf(rows: List<NoteRow>, item: OutlineItem): Int = rows.indexOfFirst {
        when {
            item.chapterKey == null -> it is NoteRow.BookHeader && it.bookId == item.bookId
            else -> it is NoteRow.ChapterHeader && it.bookId == item.bookId && it.key == item.chapterKey
        }
    }

    fun chapterKey(h: Highlight): String = h.locator.href ?: h.locator.index.toString()

    private class Chapter(val key: String, val notes: MutableList<NoteEntry> = ArrayList())

    private class Book(val bookId: Long, val title: String, val chapters: MutableList<Chapter> = ArrayList()) {
        val size get() = chapters.sumOf { it.notes.size }
    }

    /** Groups consecutive entries by book, then by chapter, keeping their order. */
    private fun groupBooks(entries: List<NoteEntry>): List<Book> {
        val books = ArrayList<Book>()
        for (entry in entries) {
            val h = entry.highlight
            val book = books.lastOrNull()?.takeIf { it.bookId == h.bookId }
                ?: Book(h.bookId, entry.bookTitle).also { books += it }
            val key = chapterKey(h)
            val chapter = book.chapters.lastOrNull()?.takeIf { it.key == key }
                ?: Chapter(key).also { book.chapters += it }
            chapter.notes += entry
        }
        return books
    }
}
