package com.archeion.reader.data.repository

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.archeion.reader.data.db.ArcheionDb
import com.archeion.reader.domain.Locator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ProgressRepository(private val db: ArcheionDb) {

    suspend fun get(bookId: Long): Locator? = withContext(Dispatchers.IO) {
        db.readableDatabase.query(
            "reading_progress",
            arrayOf("position", "progression", "href"),
            "book_id = ?", arrayOf(bookId.toString()), null, null, null,
        ).use {
            if (!it.moveToFirst()) return@use null
            Locator(
                index = it.getInt(0),
                progression = it.getFloat(1),
                href = if (it.isNull(2)) null else it.getString(2),
            )
        }
    }

    /** [total] is the number of pages (PDF) or chapters (EPUB/DOCX), used for overall progress. */
    suspend fun save(bookId: Long, locator: Locator, total: Int) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("book_id", bookId)
            put("position", locator.index)
            put("progression", locator.progression.coerceIn(0f, 1f))
            put("href", locator.href)
            put("total", total)
            put("updated_at", System.currentTimeMillis())
        }
        db.writableDatabase.insertWithOnConflict(
            "reading_progress", null, values, SQLiteDatabase.CONFLICT_REPLACE,
        )
        Unit
    }
}
