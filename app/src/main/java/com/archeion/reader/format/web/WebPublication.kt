package com.archeion.reader.format.web

import java.io.Closeable
import java.net.URLDecoder

class TocEntry(val title: String, val path: String, val fragment: String?, val depth: Int)

/**
 * Where a page of the original (printed or laid-out) book starts: [label] is its page number
 * as printed, such as "10" or "xii", and [fragment] the id of the marker in [path].
 */
data class PageTarget(val label: String, val path: String, val fragment: String?)

/**
 * A book that is shown as a sequence of (X)HTML documents in the WebView reader.
 * EPUB is the native case; DOCX is converted into this shape.
 */
interface WebPublication : Closeable {
    val title: String

    /** Reading order: resource paths of the documents to show. */
    val spine: List<String>

    val toc: List<TocEntry>

    /** The original page numbers, in reading order; empty when the book doesn't have them. */
    val pageList: List<PageTarget> get() = emptyList()

    /** Bytes of the resource at [path], or null if there is none. */
    fun read(path: String): ByteArray?

    fun mediaType(path: String): String
}

/** Path helpers for resources addressed relative to one another, as in EPUB. */
object ResourcePaths {

    /** Resolves [href] (relative to the resource [base]) into a normalized resource path. */
    fun resolve(base: String, href: String): String {
        val target = decode(href.substringBefore('#').substringBefore('?'))
        if (target.isEmpty()) return base
        val joined = when {
            target.startsWith("/") -> target.drop(1)
            base.contains('/') -> base.substringBeforeLast('/') + "/" + target
            else -> target
        }
        return normalize(joined)
    }

    fun fragment(href: String): String? = href.substringAfter('#', "").ifEmpty { null }

    fun normalize(path: String): String {
        val out = ArrayDeque<String>()
        for (segment in path.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> out.removeLastOrNull()
                else -> out.addLast(segment)
            }
        }
        return out.joinToString("/")
    }

    /** Percent-decodes a path; unlike form decoding, '+' stays a plus sign. */
    fun decode(value: String): String =
        if ('%' !in value) value
        else runCatching { URLDecoder.decode(value.replace("+", "%2B"), "UTF-8") }.getOrDefault(value)

    fun guessMediaType(path: String): String = when (path.substringAfterLast('.').lowercase()) {
        "xhtml", "xht" -> "application/xhtml+xml"
        "html", "htm" -> "text/html"
        "css" -> "text/css"
        "js", "mjs" -> "text/javascript"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "svg" -> "image/svg+xml"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "xml", "ncx", "opf" -> "application/xml"
        "mp3" -> "audio/mpeg"
        "mp4" -> "video/mp4"
        else -> "application/octet-stream"
    }
}
