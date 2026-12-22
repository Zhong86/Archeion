package com.archeion.reader.domain

data class Bookmark(
    val id: Long,
    val bookId: Long,
    val locator: Locator,
    val label: String,
    val createdAt: Long,
)

/**
 * A text range in one chapter, as character offsets over the chapter body's text.
 * A highlight with a [note] is what the Notes page lists.
 */
data class Highlight(
    val id: Long,
    val bookId: Long,
    val locator: Locator,
    val startOffset: Int,
    val endOffset: Int,
    val text: String,
    val createdAt: Long,
    val note: String? = null,
    /** Chapter title when the highlight was made, so lists don't have to open the book. */
    val chapterTitle: String? = null,
    val updatedAt: Long = createdAt,
) {
    val hasNote: Boolean get() = !note.isNullOrBlank()

    /** True if [start, end) shares at least one character with this highlight. */
    fun overlaps(start: Int, end: Int): Boolean = start < endOffset && end > startOffset
}

/** A note on the Notes page, with the book it belongs to. */
data class NoteEntry(val highlight: Highlight, val bookTitle: String)

/** Result of trying to add a highlight: either its new id, or the highlight already there. */
sealed interface AddHighlightResult {
    data class Added(val highlight: Highlight) : AddHighlightResult
    data class Overlaps(val existing: Highlight) : AddHighlightResult
}
