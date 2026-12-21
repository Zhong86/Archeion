package com.archeion.reader.domain

/**
 * A reading position that every format can express.
 *
 * - PDF: [index] is the page, [progression] how far down that page (0..1).
 * - EPUB/DOCX: [index] is the chapter in reading order, [href] its resource,
 *   [progression] how far through that chapter (0..1).
 */
data class Locator(
    val index: Int,
    val progression: Float = 0f,
    val href: String? = null,
)
