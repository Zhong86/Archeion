package com.archeion.reader.domain

data class Bookmark(
    val id: Long,
    val bookId: Long,
    val locator: Locator,
    val label: String,
    val createdAt: Long,
)

/** A text range in one chapter, as character offsets over the chapter body's text. */
data class Highlight(
    val id: Long,
    val bookId: Long,
    val locator: Locator,
    val startOffset: Int,
    val endOffset: Int,
    val text: String,
    val createdAt: Long,
)
