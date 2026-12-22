package com.archeion.reader.format.epub

import com.archeion.reader.format.BookMetadata
import com.archeion.reader.format.BookParser
import com.archeion.reader.format.web.WebPublication
import java.io.File
import java.util.zip.ZipFile

/** An EPUB read straight out of its zip; nothing is extracted to disk. */
class EpubPublication private constructor(
    private val zip: ZipFile,
    val pkg: EpubPackage,
    fallbackTitle: String,
) : WebPublication {

    override val title = pkg.title ?: fallbackTitle
    override val spine get() = pkg.spine
    override val toc get() = pkg.toc
    override val pageList get() = pkg.pageList

    override fun read(path: String): ByteArray? = zip.bytes(path)

    override fun mediaType(path: String) = pkg.mediaType(path)

    override fun close() = zip.close()

    companion object {
        fun open(file: File, fallbackTitle: String = file.nameWithoutExtension): EpubPublication {
            val zip = ZipFile(file)
            return try {
                EpubPublication(zip, EpubPackage.read(zip), fallbackTitle)
            } catch (e: Exception) {
                zip.close()
                throw e
            }
        }
    }
}

object EpubParser : BookParser {
    override fun parse(file: File, fallbackTitle: String): BookMetadata =
        EpubPublication.open(file, fallbackTitle).use { book ->
            BookMetadata(
                title = book.title,
                author = book.pkg.author,
                cover = book.pkg.coverPath?.let { book.read(it) },
            )
        }
}
