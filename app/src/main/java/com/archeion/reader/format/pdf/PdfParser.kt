package com.archeion.reader.format.pdf

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.archeion.reader.format.BookMetadata
import com.archeion.reader.format.BookParser
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * PdfRenderer cannot read the document info dictionary, so the title comes from the
 * file name; the cover is the first page.
 */
object PdfParser : BookParser {

    private const val COVER_WIDTH = 300

    override fun parse(file: File, fallbackTitle: String): BookMetadata {
        val cover = runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    if (renderer.pageCount == 0) return@use null
                    val bitmap = PdfDocument.renderPage(renderer, 0, COVER_WIDTH)
                    ByteArrayOutputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                        bitmap.recycle()
                        out.toByteArray()
                    }
                }
            }
        }.getOrNull()
        return BookMetadata(title = fallbackTitle, cover = cover)
    }
}
