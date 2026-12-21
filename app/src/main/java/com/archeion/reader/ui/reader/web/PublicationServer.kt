package com.archeion.reader.ui.reader.web

import android.content.res.AssetManager
import android.net.Uri
import android.webkit.WebResourceResponse
import com.archeion.reader.format.web.ResourcePaths
import com.archeion.reader.format.web.WebPublication
import java.io.ByteArrayInputStream
import java.io.IOException

/**
 * Answers the WebView's requests from the open publication and the bundled reader assets.
 *
 * Everything is served from a fixed https origin that never reaches the network (the app
 * has no INTERNET permission, and any other host is refused here). This is what
 * androidx.webkit's WebViewAssetLoader does, without the extra dependency.
 */
class PublicationServer(
    private val publication: WebPublication,
    private val assets: AssetManager,
    /** Markup added to the head of each spine document, e.g. the current reader style. */
    private val headExtras: () -> String,
) {
    private val spine = publication.spine.toHashSet()

    fun urlFor(path: String, progression: Float? = null, fragment: String? = null): String {
        val encoded = path.split('/').joinToString("/") { Uri.encode(it) }
        val query = progression?.let { "?p=$it" }.orEmpty()
        val hash = fragment?.let { "#" + Uri.encode(it) }.orEmpty()
        return "$ORIGIN$BOOK_PREFIX$encoded$query$hash"
    }

    /** The resource path for a URL on our origin, or null for anything else. */
    fun pathOf(uri: Uri): String? {
        if (uri.scheme != "https" || uri.host != HOST) return null
        val path = uri.path ?: return null
        if (!path.startsWith(BOOK_PREFIX)) return null
        return ResourcePaths.normalize(path.removePrefix(BOOK_PREFIX))
    }

    fun serve(uri: Uri): WebResourceResponse {
        if (uri.scheme != "https" || uri.host != HOST) return error(403, "Forbidden")
        val path = uri.path.orEmpty()
        return try {
            when {
                path.startsWith(READER_PREFIX) -> serveAsset(path.removePrefix(READER_PREFIX))
                path.startsWith(BOOK_PREFIX) -> serveBook(ResourcePaths.normalize(path.removePrefix(BOOK_PREFIX)))
                else -> error(404, "Not Found")
            }
        } catch (e: IOException) {
            error(404, "Not Found")
        }
    }

    private fun serveAsset(name: String): WebResourceResponse {
        if (name.contains("..")) return error(404, "Not Found")
        val stream = assets.open("reader/$name")
        return WebResourceResponse(ResourcePaths.guessMediaType(name), "utf-8", stream)
    }

    private fun serveBook(path: String): WebResourceResponse {
        val bytes = publication.read(path) ?: return error(404, "Not Found")
        val type = publication.mediaType(path)
        if (path in spine && (type == "application/xhtml+xml" || type == "text/html")) {
            val html = inject(String(bytes, Charsets.UTF_8), readerHead())
            return WebResourceResponse(type, "utf-8", ByteArrayInputStream(html.toByteArray(Charsets.UTF_8)))
        }
        val encoding = if (type.startsWith("text/") || type.endsWith("xml")) "utf-8" else null
        return WebResourceResponse(type, encoding, ByteArrayInputStream(bytes))
    }

    /** Written as XHTML (self-closed link, no raw '<' in scripts) so it is valid in both syntaxes. */
    private fun readerHead() =
        "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no\"/>" +
            "<link rel=\"stylesheet\" type=\"text/css\" href=\"$ORIGIN${READER_PREFIX}reader.css\"/>" +
            headExtras() +
            "<script type=\"text/javascript\" src=\"$ORIGIN${READER_PREFIX}reader.js\"></script>"

    private fun error(code: Int, reason: String) =
        WebResourceResponse("text/plain", "utf-8", code, reason, emptyMap(), ByteArrayInputStream(ByteArray(0)))

    companion object {
        const val HOST = "appassets.androidplatform.net"
        const val ORIGIN = "https://$HOST"
        private const val BOOK_PREFIX = "/book/"
        private const val READER_PREFIX = "/reader/"

        private val HEAD_END = Regex("</head\\s*>", RegexOption.IGNORE_CASE)
        private val BODY_START = Regex("<body[\\s>]", RegexOption.IGNORE_CASE)

        fun inject(html: String, head: String): String {
            HEAD_END.find(html)?.let { return html.replaceRange(it.range.first, it.range.first, head) }
            BODY_START.find(html)?.let {
                return html.replaceRange(it.range.first, it.range.first, "<head>$head</head>")
            }
            return head + html
        }
    }
}
