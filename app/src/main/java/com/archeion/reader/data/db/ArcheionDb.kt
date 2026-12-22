package com.archeion.reader.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Plain SQLite instead of Room: one less runtime dependency (and no annotation processor)
 * for an app that must keep building and running on Android 7.
 */
class ArcheionDb(context: Context) :
    SQLiteOpenHelper(context.applicationContext, NAME, null, VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        migrate(db, 0, VERSION)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        migrate(db, oldVersion, newVersion)
    }

    private fun migrate(db: SQLiteDatabase, from: Int, to: Int) {
        if (from < 1 && to >= 1) {
            db.execSQL(
                """
                CREATE TABLE books (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    title TEXT NOT NULL,
                    author TEXT,
                    format TEXT NOT NULL,
                    file_path TEXT NOT NULL,
                    cover_path TEXT,
                    content_hash TEXT NOT NULL UNIQUE,
                    added_at INTEGER NOT NULL,
                    last_opened_at INTEGER
                )
                """.trimIndent(),
            )
        }
        if (from < 2 && to >= 2) {
            db.execSQL(
                """
                CREATE TABLE reading_progress (
                    book_id INTEGER PRIMARY KEY REFERENCES books(id) ON DELETE CASCADE,
                    position INTEGER NOT NULL,
                    progression REAL NOT NULL,
                    href TEXT,
                    updated_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
        }
        if (from < 3 && to >= 3) {
            db.execSQL(
                """
                CREATE TABLE bookmarks (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    book_id INTEGER NOT NULL REFERENCES books(id) ON DELETE CASCADE,
                    position INTEGER NOT NULL,
                    progression REAL NOT NULL,
                    href TEXT,
                    label TEXT NOT NULL,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX bookmarks_book ON bookmarks(book_id)")
            // Highlights address text by character offsets within one chapter document.
            db.execSQL(
                """
                CREATE TABLE highlights (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    book_id INTEGER NOT NULL REFERENCES books(id) ON DELETE CASCADE,
                    position INTEGER NOT NULL,
                    href TEXT NOT NULL,
                    progression REAL NOT NULL,
                    start_offset INTEGER NOT NULL,
                    end_offset INTEGER NOT NULL,
                    text TEXT NOT NULL,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX highlights_book_href ON highlights(book_id, href)")
        }
        if (from < 4 && to >= 4) {
            // Pages (PDF) or chapters (EPUB/DOCX) in the book, so the library can show progress.
            db.execSQL("ALTER TABLE reading_progress ADD COLUMN total INTEGER NOT NULL DEFAULT 0")
        }
        if (from < 5 && to >= 5) {
            // Notes are optional text on highlights; existing highlights simply have none.
            db.execSQL("ALTER TABLE highlights ADD COLUMN note TEXT")
            db.execSQL("ALTER TABLE highlights ADD COLUMN chapter_title TEXT")
            db.execSQL("ALTER TABLE highlights ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE highlights SET updated_at = created_at")
        }
    }

    companion object {
        const val NAME = "archeion.db"
        const val VERSION = 5
    }
}
