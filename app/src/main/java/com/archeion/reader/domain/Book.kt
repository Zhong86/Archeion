package com.archeion.reader.domain

enum class BookFormat(val extension: String, val label: String) {
    EPUB("epub", "EPUB"),
    PDF("pdf", "PDF"),
    DOCX("docx", "DOCX");

    companion object {
        fun fromName(name: String): BookFormat? = entries.firstOrNull { it.name == name }
    }
}

data class Book(
    val id: Long,
    val title: String,
    val author: String?,
    val format: BookFormat,
    val filePath: String,
    val coverPath: String?,
    val contentHash: String,
    val addedAt: Long,
    val lastOpenedAt: Long?,
    /** 0..1 through the book, or null if it has never been opened. */
    val progress: Float? = null,
)

/** A book that has been parsed but not yet stored in the database. */
data class NewBook(
    val title: String,
    val author: String?,
    val format: BookFormat,
    val filePath: String,
    val coverPath: String?,
    val contentHash: String,
)
