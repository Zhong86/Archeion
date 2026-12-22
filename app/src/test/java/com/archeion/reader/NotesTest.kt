package com.archeion.reader

import com.archeion.reader.domain.Highlight
import com.archeion.reader.domain.Locator
import com.archeion.reader.domain.NoteEntry
import com.archeion.reader.ui.notes.NoteRow
import com.archeion.reader.ui.notes.NoteRows
import com.archeion.reader.ui.notes.OutlineItem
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

    private val sample = listOf(
        NoteEntry(highlight(1, book = 1, chapter = 0, start = 0, end = 5), "Alpha"),
        NoteEntry(highlight(2, book = 1, chapter = 0, start = 9, end = 12), "Alpha"),
        NoteEntry(highlight(3, book = 1, chapter = 2, start = 0, end = 5), "Alpha"),
        NoteEntry(highlight(4, book = 2, chapter = 0, start = 0, end = 5), "Beta"),
    )

    @Test
    fun collapsedBookShowsOnlyItsHeadingWithCount() {
        val rows = NoteRows.build(sample, showBooks = true, collapsed = setOf(1L)) { it.chapterTitle!! }
        val alpha = rows.first() as NoteRow.BookHeader
        assertEquals(3, alpha.count)
        assertFalse(alpha.expanded)
        // Next row is Beta's heading: none of Alpha's chapters or notes are listed.
        assertEquals("Beta", (rows[1] as NoteRow.BookHeader).title)
        assertEquals(4, rows.size)
    }

    @Test
    fun chapterHeadingsCarryCounts() {
        val rows = NoteRows.build(sample, showBooks = true) { it.chapterTitle!! }
        assertEquals(listOf(2, 1, 1), rows.filterIsInstance<NoteRow.ChapterHeader>().map { it.count })
    }

    @Test
    fun outlineListsBooksThenChaptersAndFindsTheirRows() {
        val outline = NoteRows.outline(sample, showBooks = true) { it.chapterTitle!! }
        assertEquals(
            listOf("0:Alpha:3", "1:Chapter 0:2", "1:Chapter 2:1", "0:Beta:1", "1:Chapter 0:1"),
            outline.map { "${it.level}:${it.title}:${it.count}" },
        )
        val rows = NoteRows.build(sample, showBooks = true) { it.chapterTitle!! }
        // "Chapter 2" of Alpha sits after Alpha's heading, its first chapter and two notes.
        assertEquals(4, NoteRows.positionOf(rows, outline[2]))
        // Beta's own "Chapter 0" is not confused with Alpha's.
        assertEquals(7, NoteRows.positionOf(rows, outline[4]))
        // Hidden inside a folded book: not found until it is opened.
        val folded = NoteRows.build(sample, showBooks = true, collapsed = setOf(1L)) { it.chapterTitle!! }
        assertEquals(-1, NoteRows.positionOf(folded, outline[2]))
    }

    @Test
    fun singleBookOutlineIsChaptersOnly() {
        val outline = NoteRows.outline(sample.take(3), showBooks = false) { it.chapterTitle!! }
        assertEquals(listOf(OutlineItem(0, 1, "c0.xhtml", "Chapter 0", 2), OutlineItem(0, 1, "c2.xhtml", "Chapter 2", 1)), outline)
    }
}
