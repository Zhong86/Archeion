package com.archeion.reader.data.repository

import android.content.ContentValues
import android.database.Cursor
import com.archeion.reader.data.db.ArcheionDb
import com.archeion.reader.domain.AddHighlightResult
import com.archeion.reader.domain.Bookmark
import com.archeion.reader.domain.Highlight
import com.archeion.reader.domain.Locator
import com.archeion.reader.domain.NoteEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Bookmarks and highlights. Rows go away with their book (ON DELETE CASCADE). */
class AnnotationRepository(private val db: ArcheionDb) {

    suspend fun bookmarks(bookId: Long): List<Bookmark> = withContext(Dispatchers.IO) {
        db.readableDatabase.query(
            "bookmarks", null, "book_id = ?", arrayOf(bookId.toString()),
            null, null, "position, progression",
        ).use { c -> buildList { while (c.moveToNext()) add(c.toBookmark()) } }
    }

    suspend fun addBookmark(bookId: Long, locator: Locator, label: String): Long =
        withContext(Dispatchers.IO) {
            val values = ContentValues().apply {
                put("book_id", bookId)
                putLocator(locator)
                put("label", label)
                put("created_at", System.currentTimeMillis())
            }
            db.writableDatabase.insertOrThrow("bookmarks", null, values)
        }

    suspend fun deleteBookmark(id: Long) = withContext(Dispatchers.IO) {
        db.writableDatabase.delete("bookmarks", "id = ?", arrayOf(id.toString()))
        Unit
    }

    suspend fun highlights(bookId: Long, href: String? = null): List<Highlight> =
        withContext(Dispatchers.IO) {
            val (where, args) = if (href == null) {
                "book_id = ?" to arrayOf(bookId.toString())
            } else {
                "book_id = ? AND href = ?" to arrayOf(bookId.toString(), href)
            }
            db.readableDatabase.query(
                "highlights", null, where, args, null, null, "position, start_offset",
            ).use { c -> buildList { while (c.moveToNext()) add(c.toHighlight()) } }
        }

    /**
     * Adds a highlight unless it overlaps one already in that chapter: each piece of text
     * belongs to at most one highlight (and so at most one note).
     */
    suspend fun addHighlight(
        bookId: Long,
        locator: Locator,
        start: Int,
        end: Int,
        text: String,
        chapterTitle: String?,
        note: String? = null,
    ): AddHighlightResult = withContext(Dispatchers.IO) {
        val href = locator.href.orEmpty()
        highlights(bookId, href).firstOrNull { it.overlaps(start, end) }?.let {
            return@withContext AddHighlightResult.Overlaps(it)
        }
        val now = System.currentTimeMillis()
        val cleanNote = note?.trim()?.ifEmpty { null }
        val values = ContentValues().apply {
            put("book_id", bookId)
            putLocator(locator)
            put("start_offset", start)
            put("end_offset", end)
            put("text", text)
            put("note", cleanNote)
            put("chapter_title", chapterTitle)
            put("created_at", now)
            put("updated_at", now)
        }
        val id = db.writableDatabase.insertOrThrow("highlights", null, values)
        AddHighlightResult.Added(
            Highlight(id, bookId, locator, start, end, text, now, cleanNote, chapterTitle, now),
        )
    }

    suspend fun highlight(id: Long): Highlight? = withContext(Dispatchers.IO) {
        db.readableDatabase.query("highlights", null, "id = ?", arrayOf(id.toString()), null, null, null)
            .use { if (it.moveToFirst()) it.toHighlight() else null }
    }

    /** Sets or clears (blank text) the note on a highlight. */
    suspend fun updateNote(id: Long, note: String?) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("note", note?.trim()?.ifEmpty { null })
            put("updated_at", System.currentTimeMillis())
        }
        db.writableDatabase.update("highlights", values, "id = ?", arrayOf(id.toString()))
        Unit
    }

    /** Highlights that have a note, for one book or all, in book then reading order. */
    suspend fun notes(bookId: Long? = null): List<NoteEntry> = withContext(Dispatchers.IO) {
        val where = "h.note IS NOT NULL AND h.note != ''" + if (bookId != null) " AND h.book_id = ?" else ""
        db.readableDatabase.rawQuery(
            """
            SELECT h.*, b.title AS book_title FROM highlights h JOIN books b ON b.id = h.book_id
            WHERE $where
            ORDER BY b.title COLLATE NOCASE, h.book_id, h.position, h.start_offset
            """.trimIndent(),
            bookId?.let { arrayOf(it.toString()) },
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(NoteEntry(c.toHighlight(), c.getString(c.getColumnIndexOrThrow("book_title"))))
                }
            }
        }
    }

    suspend fun deleteHighlight(id: Long) = withContext(Dispatchers.IO) {
        db.writableDatabase.delete("highlights", "id = ?", arrayOf(id.toString()))
        Unit
    }

    private fun ContentValues.putLocator(locator: Locator) {
        put("position", locator.index)
        put("progression", locator.progression.coerceIn(0f, 1f))
        put("href", locator.href)
    }

    private fun Cursor.locator(): Locator {
        val hrefIndex = getColumnIndexOrThrow("href")
        return Locator(
            index = getInt(getColumnIndexOrThrow("position")),
            progression = getFloat(getColumnIndexOrThrow("progression")),
            href = if (isNull(hrefIndex)) null else getString(hrefIndex),
        )
    }

    private fun Cursor.toBookmark() = Bookmark(
        id = getLong(getColumnIndexOrThrow("id")),
        bookId = getLong(getColumnIndexOrThrow("book_id")),
        locator = locator(),
        label = getString(getColumnIndexOrThrow("label")),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
    )

    private fun Cursor.toHighlight(): Highlight {
        fun optString(name: String) = getColumnIndexOrThrow(name).let { if (isNull(it)) null else getString(it) }
        return Highlight(
            id = getLong(getColumnIndexOrThrow("id")),
            bookId = getLong(getColumnIndexOrThrow("book_id")),
            locator = locator(),
            startOffset = getInt(getColumnIndexOrThrow("start_offset")),
            endOffset = getInt(getColumnIndexOrThrow("end_offset")),
            text = getString(getColumnIndexOrThrow("text")),
            createdAt = getLong(getColumnIndexOrThrow("created_at")),
            note = optString("note"),
            chapterTitle = optString("chapter_title"),
            updatedAt = getLong(getColumnIndexOrThrow("updated_at")),
        )
    }
}
