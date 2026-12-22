package com.archeion.reader.format.docx

import com.archeion.reader.format.BookMetadata
import com.archeion.reader.format.BookParser
import com.archeion.reader.format.epub.bytes
import com.archeion.reader.format.web.ResourcePaths
import com.archeion.reader.format.web.Xml
import com.archeion.reader.format.web.WebPublication
import com.archeion.reader.format.web.descendants
import com.archeion.reader.format.web.text
import java.io.File
import java.util.zip.ZipFile

/** A .docx converted to XHTML sections in memory; images are read from the zip as needed. */
class DocxPublication private constructor(
    private val zip: ZipFile,
    book: DocxBook,
    fallbackTitle: String,
) : WebPublication {

    private val sections = book.sections.associate { it.path to it.html.toByteArray(Charsets.UTF_8) }

    override val title = book.title ?: fallbackTitle
    override val spine = book.sections.map { it.path }
    override val toc = book.toc
    override val pageList = book.pageList

    override fun read(path: String): ByteArray? = sections[path] ?: zip.bytes(path)

    override fun mediaType(path: String) =
        if (path in sections) "application/xhtml+xml" else ResourcePaths.guessMediaType(path)

    override fun close() = zip.close()

    companion object {
        fun open(file: File, fallbackTitle: String = file.nameWithoutExtension): DocxPublication {
            val zip = ZipFile(file)
            return try {
                DocxPublication(zip, DocxConverter.convert(zip), fallbackTitle)
            } catch (e: Exception) {
                zip.close()
                throw e
            }
        }
    }
}

/** Reads only the document properties, so importing doesn't convert the whole file. */
object DocxParser : BookParser {
    override fun parse(file: File, fallbackTitle: String): BookMetadata = ZipFile(file).use { zip ->
        val core = zip.bytes("docProps/core.xml")?.let { runCatching { Xml.parse(it) }.getOrNull() }
        BookMetadata(
            title = core?.descendants("title")?.firstOrNull()?.text()?.ifBlank { null } ?: fallbackTitle,
            author = core?.descendants("creator")?.firstOrNull()?.text()?.ifBlank { null },
        )
    }
}
