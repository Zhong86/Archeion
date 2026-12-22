package com.archeion.reader.format.web

/** Lookups over a book's original page list. */
object PageNumbers {

    /** Page markers inside one document, in reading order. */
    fun inDocument(pages: List<PageTarget>, path: String): List<PageTarget> = pages.filter { it.path == path }

    /**
     * The page a document starts on when it has no marker at its very top: the last page that
     * began in an earlier document of the [spine].
     */
    fun carriedInto(pages: List<PageTarget>, spine: List<String>, index: Int): String? {
        val earlier = spine.take(index).toHashSet()
        return pages.lastOrNull { it.path in earlier }?.label
    }

    /**
     * The original page a table-of-contents entry starts on: its exact marker when it links to
     * one, else the first page marked in its document, else the page carried over from before.
     */
    fun forEntry(pages: List<PageTarget>, spine: List<String>, entry: TocEntry): String? {
        if (pages.isEmpty()) return null
        pages.firstOrNull { it.path == entry.path && it.fragment != null && it.fragment == entry.fragment }
            ?.let { return it.label }
        pages.firstOrNull { it.path == entry.path }?.let { return it.label }
        val index = spine.indexOf(entry.path)
        return if (index >= 0) carriedInto(pages, spine, index) else null
    }

    /** The target for a typed page number, ignoring case and surrounding spaces ("XII" = "xii"). */
    fun find(pages: List<PageTarget>, label: String): PageTarget? {
        val wanted = label.trim()
        return pages.firstOrNull { it.label.trim().equals(wanted, ignoreCase = true) }
    }
}
