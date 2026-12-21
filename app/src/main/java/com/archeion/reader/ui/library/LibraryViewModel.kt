package com.archeion.reader.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.archeion.reader.AppContainer
import com.archeion.reader.domain.Book
import com.archeion.reader.domain.ImportResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LibraryViewModel(private val container: AppContainer) : ViewModel() {

    val books: StateFlow<List<Book>> = container.books.books

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing.asStateFlow()

    private val _results = Channel<ImportResult>(Channel.BUFFERED)

    /** One-shot import outcomes, for showing a message. */
    val importResults: Flow<ImportResult> = _results.receiveAsFlow()

    init {
        viewModelScope.launch { container.books.refresh() }
    }

    fun import(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _importing.value = true
            try {
                _results.send(container.importBooks.run(uris))
            } finally {
                _importing.value = false
            }
        }
    }

    fun delete(book: Book) {
        viewModelScope.launch {
            container.books.delete(book.id)
            withContext(Dispatchers.IO) {
                container.storage.deleteFilesOf(book.filePath, book.coverPath)
            }
        }
    }
}
