package com.archeion.reader

import com.archeion.reader.format.web.PageNumbers
import com.archeion.reader.format.web.PageTarget
import com.archeion.reader.format.web.TocEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageNumbersTest {

    private val spine = listOf("front.xhtml", "c1.xhtml", "c2.xhtml", "c3.xhtml")
    private val pages = listOf(
        PageTarget("i", "front.xhtml", "p-i"),
        PageTarget("1", "c1.xhtml", "p1"),
        PageTarget("2", "c1.xhtml", "p2"),
        PageTarget("3", "c1.xhtml", "p3"),
        PageTarget("4", "c3.xhtml", "p4"),
    )

    @Test
    fun markersOfOneDocument() {
        assertEquals(listOf("1", "2", "3"), PageNumbers.inDocument(pages, "c1.xhtml").map { it.label })
    }

    @Test
    fun documentWithoutMarkersContinuesThePreviousPage() {
        // c2 has no marker of its own: it starts on page 3, where c1 left off.
        assertEquals("3", PageNumbers.carriedInto(pages, spine, 2))
        assertNull(PageNumbers.carriedInto(pages, spine, 0))
    }

    @Test
    fun contentsEntriesGetTheirStartingPage() {
        assertEquals("2", PageNumbers.forEntry(pages, spine, TocEntry("Part", "c1.xhtml", "p2", 1)))
        assertEquals("1", PageNumbers.forEntry(pages, spine, TocEntry("One", "c1.xhtml", null, 0)))
        assertEquals("3", PageNumbers.forEntry(pages, spine, TocEntry("Two", "c2.xhtml", null, 0)))
        assertEquals("4", PageNumbers.forEntry(pages, spine, TocEntry("Three", "c3.xhtml", "sec", 0)))
        assertNull(PageNumbers.forEntry(emptyList(), spine, TocEntry("One", "c1.xhtml", null, 0)))
    }

    @Test
    fun findIgnoresCaseAndSpaces() {
        assertEquals("p-i", PageNumbers.find(pages, " I ")?.fragment)
        assertEquals("p3", PageNumbers.find(pages, "3")?.fragment)
        assertNull(PageNumbers.find(pages, "99"))
    }
}
