package com.archeion.reader.ui.reader

import android.content.res.AssetManager
import android.net.Uri
import android.webkit.WebResourceResponse
import com.archeion.reader.format.web.ResourcePaths
import java.io.ByteArrayInputStream

/**
 * The fixed https origin the reader WebViews load from. It never reaches the network: the app
 * has no INTERNET permission, and every request is answered in-process (any other host is
 * refused). This is what androidx.webkit's WebViewAssetLoader does, without the dependency.
 */
object ReaderOrigin {
    const val HOST = "appassets.androidplatform.net"
    const val ORIGIN = "https://$HOST"

    /** Bundled reader files: assets/reader/... */
    const val READER_PREFIX = "/reader/"

    fun isOurs(uri: Uri) = uri.scheme == "https" && uri.host == HOST

    /** Serves assets/reader/[name], or 404 for paths that try to leave that folder. */
    fun asset(assets: AssetManager, name: String): WebResourceResponse {
        if (name.contains("..")) return error(404, "Not Found")
        return WebResourceResponse(ResourcePaths.guessMediaType(name), "utf-8", assets.open("reader/$name"))
    }

    fun error(code: Int, reason: String) =
        WebResourceResponse("text/plain", "utf-8", code, reason, emptyMap(), ByteArrayInputStream(ByteArray(0)))
}
