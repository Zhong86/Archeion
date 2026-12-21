package com.archeion.reader.data.repository

import android.content.ContentValues
import android.database.Cursor
import com.archeion.reader.data.db.ArcheionDb
import com.archeion.reader.domain.Bookmark
import com.archeion.reader.domain.Highlight
import com.archeion.reader.domain.Locator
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

    suspend fun addHighlight(bookId: Long, locator: Locator, start: Int, end: Int, text: String): Long =
        withContext(Dispatchers.IO) {
            val values = ContentValues().apply {
                put("book_id", bookId)
                putLocator(locator)
                put("start_offset", start)
                put("end_offset", end)
                put("text", text)
                put("created_at", System.currentTimeMillis())
            }
            db.writableDatabase.insertOrThrow("highlights", null, values)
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

    private fun Cursor.toHighlight() = Highlight(
        id = getLong(getColumnIndexOrThrow("id")),
        bookId = getLong(getColumnIndexOrThrow("book_id")),
        locator = locator(),
        startOffset = getInt(getColumnIndexOrThrow("start_offset")),
        endOffset = getInt(getColumnIndexOrThrow("end_offset")),
        text = getString(getColumnIndexOrThrow("text")),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
    )
}
