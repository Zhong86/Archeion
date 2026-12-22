package com.archeion.reader

import com.archeion.reader.domain.Highlight
import com.archeion.reader.domain.Locator
import com.archeion.reader.domain.NoteEntry
import com.archeion.reader.ui.notes.NoteRow
import com.archeion.reader.ui.notes.NoteRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesTest {

    private fun highlight(id: Long, book: Long, chapter: Int, start: Int, end: Int, note: String? = "n") =
        Highlight(id, book, Locator(chapter, 0f, "c$chapter.xhtml"), start, end, "text", 0L, note, "Chapter $chapter")

    @Test
    fun overlapMeansSharingAtLeastOneCharacter() {
        val h = highlight(1, 1, 0, start = 10, end = 20)
        assertTrue(h.overlaps(15, 25))
        assertTrue(h.overlaps(0, 11))
        assertTrue(h.overlaps(12, 14))
        assertTrue(h.overlaps(0, 100))
        // Touching ends share no character: [0,10) and [20,30) are free.
        assertFalse(h.overlaps(0, 10))
        assertFalse(h.overlaps(20, 30))
    }

    @Test
    fun blankNoteIsNoNote() {
        assertTrue(highlight(1, 1, 0, 0, 1, note = "x").hasNote)
        assertFalse(highlight(1, 1, 0, 0, 1, note = "  ").hasNote)
        assertFalse(highlight(1, 1, 0, 0, 1, note = null).hasNote)
    }

    @Test
    fun groupsByBookThenChapter() {
        val entries = listOf(
            NoteEntry(highlight(1, book = 1, chapter = 0, start = 0, end = 5), "Alpha"),
            NoteEntry(highlight(2, book = 1, chapter = 0, start = 9, end = 12), "Alpha"),
            NoteEntry(highlight(3, book = 1, chapter = 2, start = 0, end = 5), "Alpha"),
            NoteEntry(highlight(4, book = 2, chapter = 0, start = 0, end = 5), "Beta"),
        )
        val rows = NoteRows.build(entries, showBooks = true) { it.chapterTitle!! }
        assertEquals(
            listOf("book:Alpha", "ch:Chapter 0", "note:1", "note:2", "ch:Chapter 2", "note:3", "book:Beta", "ch:Chapter 0", "note:4"),
            rows.map {
                when (it) {
                    is NoteRow.BookHeader -> "book:${it.title}"
                    is NoteRow.ChapterHeader -> "ch:${it.title}"
                    is NoteRow.Note -> "note:${it.entry.highlight.id}"
                }
            },
        )
        // A single book's page has chapter headings only.
        assertTrue(NoteRows.build(entries.take(3), showBooks = false) { it.chapterTitle!! }.none { it is NoteRow.BookHeader })
    }
}
