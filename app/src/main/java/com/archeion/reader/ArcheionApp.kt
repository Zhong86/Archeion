package com.archeion.reader

import android.app.Application
import com.archeion.reader.data.db.ArcheionDb
import com.archeion.reader.data.files.BookStorage
import com.archeion.reader.data.repository.BookRepository
import com.archeion.reader.domain.ImportBooks

/** Hand-wired dependencies; small enough that a DI framework would only add weight. */
class AppContainer(app: Application) {
    val db = ArcheionDb(app)
    val storage = BookStorage(app.filesDir, app.contentResolver)
    val books = BookRepository(db)
    val importBooks = ImportBooks(storage, books)
}

class ArcheionApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
