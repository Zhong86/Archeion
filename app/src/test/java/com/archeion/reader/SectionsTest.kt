package com.archeion.reader

import com.archeion.reader.format.web.Sections
import com.archeion.reader.format.web.TocEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SectionsTest {

    // Like a real book: cover, title page and copyright come before Chapter 1, and
    // Chapter 2 runs over two files.
    private val spine = listOf("cover.xhtml", "title.xhtml", "copy.xhtml", "c1.xhtml", "c2a.xhtml", "c2b.xhtml", "c3.xhtml")
    private val toc = listOf(
        TocEntry("Chapter 1", "c1.xhtml", null, 0),
        TocEntry("Chapter 2", "c2a.xhtml", null, 0),
        TocEntry("Chapter 3", "c3.xhtml", null, 0),
        TocEntry("3.1 Later part", "c3.xhtml", "part", 1),
    )

    @Test
    fun namesTheChapterNotTheFileNumber() {
        // File 4 of 7 is Chapter 1, not "Chapter 4".
        assertEquals("Chapter 1", Sections.titleFor(toc, spine, 3))
        assertEquals("Chapter 3", Sections.titleFor(toc, spine, 6))
    }

    @Test
    fun aChapterSpanningFilesKeepsItsName() {
        assertEquals("Chapter 2", Sections.titleFor(toc, spine, 5))
        assertEquals("Chapter 2", Sections.carriedInto(toc, spine, 5))
    }

    @Test
    fun frontMatterHasNoSection() {
        assertNull(Sections.titleFor(toc, spine, 0))
        assertNull(Sections.carriedInto(toc, spine, 3))
    }

    @Test
    fun entriesOfOneDocument() {
        assertEquals(listOf("Chapter 3", "3.1 Later part"), Sections.inDocument(toc, "c3.xhtml").map { it.title })
    }
}
