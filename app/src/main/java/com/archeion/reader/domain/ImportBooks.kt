package com.archeion.reader.domain

import android.net.Uri
import com.archeion.reader.data.files.BookStorage
import com.archeion.reader.data.repository.BookRepository
import com.archeion.reader.format.BookParsers
import com.archeion.reader.format.FormatDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ImportResult(val imported: Int, val skipped: Int, val failed: List<String>)

/** Copies documents into the library: detect format, drop duplicates, read metadata. */
class ImportBooks(
    private val storage: BookStorage,
    private val repository: BookRepository,
) {

    suspend fun run(uris: List<Uri>): ImportResult {
        var imported = 0
        var skipped = 0
        val failed = mutableListOf<String>()
        for (uri in uris) {
            val outcome = runCatching { importOne(uri) }
            when {
                outcome.isFailure -> failed += uri.lastPathSegment ?: uri.toString()
                outcome.getOrNull() == null -> skipped++
                else -> imported++
            }
        }
        return ImportResult(imported, skipped, failed)
    }

    /** Returns the new book id, or null when the book is already in the library. */
    private suspend fun importOne(uri: Uri): Long? {
        val staged = withContext(Dispatchers.IO) { storage.stage(uri) }
        try {
            if (repository.findByHash(staged.sha256) != null) {
                staged.file.delete()
                return null
            }
            val format = withContext(Dispatchers.IO) { FormatDetector.detect(staged.file) }
                ?: throw IllegalArgumentException("Unsupported file: ${staged.displayName}")

            val stored = withContext(Dispatchers.IO) { storage.commit(staged, format.extension) }
            val fallbackTitle = staged.displayName.substringBeforeLast('.').ifBlank { "Untitled" }
            val metadata = withContext(Dispatchers.IO) {
                runCatching { BookParsers.forFormat(format).parse(stored, fallbackTitle) }
                    .getOrNull()
            }
            val coverPath = metadata?.cover?.let {
                withContext(Dispatchers.IO) { storage.saveCover(it, staged.sha256.take(16)).path }
            }
            return repository.insert(
                NewBook(
                    title = metadata?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle,
                    author = metadata?.author,
                    format = format,
                    filePath = stored.path,
                    coverPath = coverPath,
                    contentHash = staged.sha256,
                ),
            )
        } finally {
            // No-op once committed; cleans up the staged copy if anything above threw.
            staged.file.delete()
        }
    }
}
