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
    }

    companion object {
        const val NAME = "archeion.db"
        const val VERSION = 2
    }
}
