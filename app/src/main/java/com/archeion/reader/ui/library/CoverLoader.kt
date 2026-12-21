package com.archeion.reader.ui.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Loads small cover thumbnails off the main thread, with an in-memory cache. */
class CoverLoader(private val scope: CoroutineScope) {

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val jobs = HashMap<ImageView, Job>()

    fun load(view: ImageView, path: String?) {
        jobs.remove(view)?.cancel()
        view.setImageDrawable(null)
        if (path == null) return
        cache.get(path)?.let {
            view.setImageBitmap(it)
            return
        }
        jobs[view] = scope.launch {
            val bitmap = withContext(Dispatchers.IO) { decode(path) } ?: return@launch
            cache.put(path, bitmap)
            view.setImageBitmap(bitmap)
        }
    }

    private fun decode(path: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= TARGET_WIDTH) sample *= 2
        return BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }

    private companion object {
        const val TARGET_WIDTH = 200
        const val CACHE_BYTES = 8 * 1024 * 1024
    }
}
