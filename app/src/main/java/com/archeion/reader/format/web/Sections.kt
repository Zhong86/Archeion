package com.archeion.reader.format.web

/**
 * Names the part of the book you are in from its table of contents, rather than by file:
 * books are split into files (cover, title page, chapters...) that rarely match chapter numbers.
 */
object Sections {

    /** Contents entries that start inside the document at [path], in order. */
    fun inDocument(toc: List<TocEntry>, path: String): List<TocEntry> = toc.filter { it.path == path }

    /** The section still running at the top of document [index]: the last one begun earlier. */
    fun carriedInto(toc: List<TocEntry>, spine: List<String>, index: Int): String? {
        val earlier = spine.take(index).toHashSet()
        return toc.lastOrNull { it.path in earlier }?.title
    }

    /**
     * A static best guess for document [index], when the live position isn't known: the first
     * entry starting in it, else the section carried over from before.
     */
    fun titleFor(toc: List<TocEntry>, spine: List<String>, index: Int): String? {
        val path = spine.getOrNull(index) ?: return null
        return toc.firstOrNull { it.path == path }?.title ?: carriedInto(toc, spine, index)
    }
}
