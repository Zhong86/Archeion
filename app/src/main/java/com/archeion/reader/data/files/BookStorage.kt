package com.archeion.reader.data.files

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

/** App-private storage for imported books and their cover thumbnails. */
class BookStorage(filesDir: File, private val resolver: ContentResolver) {

    private val booksDir = File(filesDir, "books").apply { mkdirs() }
    private val coversDir = File(filesDir, "covers").apply { mkdirs() }

    class Staged(val file: File, val displayName: String, val sha256: String)

    /** Copies the document behind [uri] into private storage under a temporary name. */
    fun stage(uri: Uri): Staged {
        val target = File(booksDir, "${UUID.randomUUID()}.part")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
            input.use { source ->
                target.outputStream().use { sink ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = source.read(buffer)
                        if (n < 0) break
                        digest.update(buffer, 0, n)
                        sink.write(buffer, 0, n)
                    }
                }
            }
        } catch (e: IOException) {
            target.delete()
            throw e
        }
        return Staged(target, displayName(uri), digest.digest().toHex())
    }

    /** Gives a staged file its final, format-specific name. */
    fun commit(staged: Staged, extension: String): File {
        val final = File(booksDir, "${staged.sha256.take(16)}-${UUID.randomUUID()}.$extension")
        if (!staged.file.renameTo(final)) {
            staged.file.copyTo(final, overwrite = true)
            staged.file.delete()
        }
        return final
    }

    fun saveCover(bytes: ByteArray, key: String): File {
        val file = File(coversDir, "$key.img")
        file.writeBytes(bytes)
        return file
    }

    fun deleteFilesOf(bookPath: String, coverPath: String?) {
        File(bookPath).delete()
        coverPath?.let { File(it).delete() }
    }

    private fun displayName(uri: Uri): String {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) {
                val name = it.getString(0)
                if (!name.isNullOrBlank()) return name
            }
        }
        return uri.lastPathSegment ?: "book"
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
