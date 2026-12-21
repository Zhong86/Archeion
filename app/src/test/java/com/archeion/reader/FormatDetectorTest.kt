package com.archeion.reader

import com.archeion.reader.domain.BookFormat
import com.archeion.reader.format.FormatDetector
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FormatDetectorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun zip(vararg entries: Pair<String, String>): File {
        val file = tmp.newFile()
        ZipOutputStream(file.outputStream()).use { out ->
            for ((name, body) in entries) {
                out.putNextEntry(ZipEntry(name))
                out.write(body.toByteArray())
                out.closeEntry()
            }
        }
        return file
    }

    @Test
    fun detectsPdfByMagicBytes() {
        val file = tmp.newFile().apply { writeText("%PDF-1.7\n...") }
        assertEquals(BookFormat.PDF, FormatDetector.detect(file))
    }

    @Test
    fun detectsEpubByMimetypeEntry() {
        assertEquals(
            BookFormat.EPUB,
            FormatDetector.detect(zip("mimetype" to "application/epub+zip")),
        )
    }

    @Test
    fun detectsEpubByContainerWhenMimetypeMissing() {
        assertEquals(
            BookFormat.EPUB,
            FormatDetector.detect(zip("META-INF/container.xml" to "<container/>")),
        )
    }

    @Test
    fun detectsDocx() {
        assertEquals(BookFormat.DOCX, FormatDetector.detect(zip("word/document.xml" to "<w/>")))
    }

    @Test
    fun ignoresFileExtension() {
        val renamed = File(tmp.root, "book.epub").apply { writeText("%PDF-1.4") }
        assertEquals(BookFormat.PDF, FormatDetector.detect(renamed))
    }

    @Test
    fun rejectsUnknownContent() {
        assertNull(FormatDetector.detect(tmp.newFile().apply { writeText("hello") }))
        assertNull(FormatDetector.detect(zip("readme.txt" to "hi")))
        assertNull(FormatDetector.detect(tmp.newFile()))
    }
}
