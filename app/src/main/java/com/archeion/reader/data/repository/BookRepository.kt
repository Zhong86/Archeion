package com.archeion.reader.data.repository

import android.content.ContentValues
import android.database.Cursor
import com.archeion.reader.data.db.ArcheionDb
import com.archeion.reader.domain.Book
import com.archeion.reader.domain.BookFormat
import com.archeion.reader.domain.NewBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

class BookRepository(private val db: ArcheionDb) {

    private val _books = MutableStateFlow<List<Book>>(emptyList())

    /** The library, most recently opened or added first. Call [refresh] to load it. */
    val books: StateFlow<List<Book>> = _books.asStateFlow()

    suspend fun refresh() {
        _books.value = withContext(Dispatchers.IO) { queryAll() }
    }

    suspend fun findByHash(hash: String): Book? = withContext(Dispatchers.IO) {
        db.readableDatabase.query(
            "books", null, "content_hash = ?", arrayOf(hash), null, null, null, "1",
        ).use { if (it.moveToFirst()) it.toBook() else null }
    }

    suspend fun get(id: Long): Book? = withContext(Dispatchers.IO) {
        db.readableDatabase.query(
            "books", null, "id = ?", arrayOf(id.toString()), null, null, null, "1",
        ).use { if (it.moveToFirst()) it.toBook() else null }
    }

    suspend fun insert(book: NewBook): Long {
        val id = withContext(Dispatchers.IO) {
            val values = ContentValues().apply {
                put("title", book.title)
                put("author", book.author)
                put("format", book.format.name)
                put("file_path", book.filePath)
                put("cover_path", book.coverPath)
                put("content_hash", book.contentHash)
                put("added_at", System.currentTimeMillis())
            }
            db.writableDatabase.insertOrThrow("books", null, values)
        }
        refresh()
        return id
    }

    suspend fun markOpened(id: Long) {
        withContext(Dispatchers.IO) {
            val values = ContentValues().apply { put("last_opened_at", System.currentTimeMillis()) }
            db.writableDatabase.update("books", values, "id = ?", arrayOf(id.toString()))
        }
        refresh()
    }

    suspend fun delete(id: Long) {
        withContext(Dispatchers.IO) {
            db.writableDatabase.delete("books", "id = ?", arrayOf(id.toString()))
        }
        refresh()
    }

    private fun queryAll(): List<Book> =
        db.readableDatabase.rawQuery(
            """
            SELECT b.*, p.position AS p_position, p.progression AS p_progression, p.total AS p_total
            FROM books b LEFT JOIN reading_progress p ON p.book_id = b.id
            ORDER BY COALESCE(b.last_opened_at, b.added_at) DESC
            """.trimIndent(),
            null,
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.toBook().copy(progress = cursor.progress())) }
        }

    /** Overall progress from the joined reading_progress row: (position + progression) / total. */
    private fun Cursor.progress(): Float? {
        val totalIndex = getColumnIndexOrThrow("p_total")
        if (isNull(totalIndex)) return null
        val total = getInt(totalIndex)
        if (total <= 0) return 0f
        val position = getInt(getColumnIndexOrThrow("p_position"))
        val progression = getFloat(getColumnIndexOrThrow("p_progression"))
        return ((position + progression) / total).coerceIn(0f, 1f)
    }

    private fun Cursor.toBook(): Book {
        fun str(name: String) = getString(getColumnIndexOrThrow(name))
        fun optLong(name: String) =
            getColumnIndexOrThrow(name).let { if (isNull(it)) null else getLong(it) }
        return Book(
            id = getLong(getColumnIndexOrThrow("id")),
            title = str("title"),
            author = str("author"),
            format = BookFormat.fromName(str("format")) ?: BookFormat.EPUB,
            filePath = str("file_path"),
            coverPath = str("cover_path"),
            contentHash = str("content_hash"),
            addedAt = getLong(getColumnIndexOrThrow("added_at")),
            lastOpenedAt = optLong("last_opened_at"),
        )
    }
}
