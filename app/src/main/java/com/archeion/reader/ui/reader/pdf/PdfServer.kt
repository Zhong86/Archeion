package com.archeion.reader.ui.reader.pdf

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebResourceResponse
import com.archeion.reader.format.pdf.PdfDocument
import com.archeion.reader.ui.reader.ReaderOrigin
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import kotlinx.coroutines.runBlocking

/**
 * Answers the PDF viewer's requests on the app's own origin:
 * - `/reader/...` the viewer page, its script and pdf.js;
 * - `/pdf/book.pdf` the file itself, which pdf.js reads for the text layer;
 * - `/pdf/page/N?w=W` page N drawn by PdfRenderer, W pixels wide.
 */
class PdfServer(
    private val file: File,
    private val document: PdfDocument,
    private val assets: AssetManager,
) {

    /** Called on a WebView thread; page rendering waits for the document's own thread. */
    fun serve(uri: Uri): WebResourceResponse {
        if (!ReaderOrigin.isOurs(uri)) return ReaderOrigin.error(403, "Forbidden")
        val path = uri.path.orEmpty()
        return try {
            when {
                path.startsWith(ReaderOrigin.READER_PREFIX) ->
                    ReaderOrigin.asset(assets, path.removePrefix(ReaderOrigin.READER_PREFIX))
                path == BOOK_PATH -> WebResourceResponse("application/pdf", null, FileInputStream(file))
                path.startsWith(PAGE_PREFIX) ->
                    page(path.removePrefix(PAGE_PREFIX).toIntOrNull(), uri.getQueryParameter("w")?.toIntOrNull())
                else -> ReaderOrigin.error(404, "Not Found")
            }
        } catch (e: IOException) {
            ReaderOrigin.error(404, "Not Found")
        }
    }

    private fun page(index: Int?, width: Int?): WebResourceResponse {
        if (index == null || index !in 0 until document.pageCount) return ReaderOrigin.error(404, "Not Found")
        val bitmap = runBlocking { document.render(index, (width ?: DEFAULT_WIDTH).coerceIn(MIN_WIDTH, MAX_WIDTH)) }
            ?: return ReaderOrigin.error(404, "Not Found")
        val bytes = ByteArrayOutputStream().use { out ->
            // PNG keeps text edges crisp; the quality argument is ignored for it.
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
        return WebResourceResponse("image/png", null, ByteArrayInputStream(bytes))
    }

    companion object {
        const val VIEWER_URL = "${ReaderOrigin.ORIGIN}${ReaderOrigin.READER_PREFIX}pdf-viewer.html"
        const val BOOK_PATH = "/pdf/book.pdf"
        private const val PAGE_PREFIX = "/pdf/page/"
        private const val DEFAULT_WIDTH = 1080
        private const val MIN_WIDTH = 100
        private const val MAX_WIDTH = 2000
    }
}
