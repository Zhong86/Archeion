package com.archeion.reader

import android.app.Application
import com.archeion.reader.data.db.ArcheionDb
import com.archeion.reader.data.files.BookStorage
import com.archeion.reader.data.prefs.AppThemeStore
import com.archeion.reader.data.prefs.ReaderSettingsStore
import com.archeion.reader.data.repository.AnnotationRepository
import com.archeion.reader.data.repository.BookRepository
import com.archeion.reader.data.repository.ProgressRepository
import com.archeion.reader.domain.ImportBooks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Hand-wired dependencies; small enough that a DI framework would only add weight. */
class AppContainer(app: Application) {
    /** For work that must finish even if the screen that started it goes away (saves, closes). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val db = ArcheionDb(app)
    val storage = BookStorage(app.filesDir, app.contentResolver)
    val books = BookRepository(db)
    val progress = ProgressRepository(db)
    val annotations = AnnotationRepository(db)
    val readerSettings = ReaderSettingsStore(app)
    val appTheme = AppThemeStore(app)
    val importBooks = ImportBooks(storage, books)
}

class ArcheionApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appTheme.apply()
    }
}
