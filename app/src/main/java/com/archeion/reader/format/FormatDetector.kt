package com.archeion.reader.format

import com.archeion.reader.domain.BookFormat
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/** Identifies a book by its contents, not by its file name. */
object FormatDetector {

    private val PDF_MAGIC = "%PDF-".toByteArray(Charsets.US_ASCII)
    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    fun detect(file: File): BookFormat? {
        val head = ByteArray(PDF_MAGIC.size)
        val read = try {
            file.inputStream().use { it.read(head) }
        } catch (e: IOException) {
            return null
        }
        if (read >= PDF_MAGIC.size && head.contentEquals(PDF_MAGIC)) return BookFormat.PDF
        if (read >= ZIP_MAGIC.size && head.copyOf(ZIP_MAGIC.size).contentEquals(ZIP_MAGIC)) {
            return detectZip(file)
        }
        return null
    }

    private fun detectZip(file: File): BookFormat? = try {
        ZipFile(file).use { zip ->
            val mimetype = zip.getEntry("mimetype")?.let { entry ->
                zip.getInputStream(entry).use { String(it.readBytes(), Charsets.US_ASCII).trim() }
            }
            when {
                mimetype == "application/epub+zip" -> BookFormat.EPUB
                zip.getEntry("META-INF/container.xml") != null -> BookFormat.EPUB
                zip.getEntry("word/document.xml") != null -> BookFormat.DOCX
                else -> null
            }
        }
    } catch (e: IOException) {
        null
    }
}
