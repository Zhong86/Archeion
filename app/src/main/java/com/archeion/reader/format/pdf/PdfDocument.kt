package com.archeion.reader.format.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext

class PageSize(val width: Int, val height: Int) {
    val aspect: Float get() = height.toFloat() / width.coerceAtLeast(1)
}

/**
 * Wraps the platform [PdfRenderer] (API 21+, no extra dependency).
 *
 * PdfRenderer allows one open page at a time and is not thread-safe, so every call
 * runs on this document's own single thread.
 */
class PdfDocument private constructor(
    private val dispatcher: ExecutorCoroutineDispatcher,
    private val fd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    val pages: List<PageSize>,
) {
    @Volatile
    private var closed = false

    val pageCount: Int get() = pages.size

    /** Renders [index] at [width] pixels wide, or returns null once the document is closed. */
    suspend fun render(index: Int, width: Int): Bitmap? = withContext(dispatcher) {
        if (closed) return@withContext null
        renderPage(renderer, index, width)
    }

    suspend fun close() {
        withContext(dispatcher) {
            if (closed) return@withContext
            closed = true
            renderer.close()
            fd.close()
        }
        dispatcher.close()
    }

    companion object {
        suspend fun open(file: File): PdfDocument {
            val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
            return try {
                withContext(dispatcher) {
                    val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    val renderer = try {
                        PdfRenderer(fd)
                    } catch (e: Exception) {
                        fd.close()
                        throw e
                    }
                    val sizes = (0 until renderer.pageCount).map { i ->
                        renderer.openPage(i).use { PageSize(it.width, it.height) }
                    }
                    PdfDocument(dispatcher, fd, renderer, sizes)
                }
            } catch (e: Exception) {
                dispatcher.close()
                throw e
            }
        }

        /** Renders one page with a white background. Caller must own [renderer]'s thread. */
        internal fun renderPage(renderer: PdfRenderer, index: Int, width: Int): Bitmap =
            renderer.openPage(index).use { page ->
                val height = (width.toLong() * page.height / page.width.coerceAtLeast(1))
                    .toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
    }
}
