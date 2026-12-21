package com.archeion.reader.format.web

import java.io.ByteArrayInputStream
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

/**
 * Small DOM helpers. The platform DOM parser exists on Android and on the JVM, so parsers
 * built on it can be unit tested without a device.
 */
internal object Xml {

    /** Named HTML entities that XHTML files use without declaring them. */
    private val HTML_ENTITIES = mapOf(
        "nbsp" to 160, "shy" to 173, "copy" to 169, "reg" to 174, "trade" to 8482,
        "ndash" to 8211, "mdash" to 8212, "hellip" to 8230, "bull" to 8226, "middot" to 183,
        "lsquo" to 8216, "rsquo" to 8217, "ldquo" to 8220, "rdquo" to 8221,
        "laquo" to 171, "raquo" to 187, "eacute" to 233, "egrave" to 232, "aacute" to 225,
    )
    private val ENTITY = Regex("&([a-zA-Z][a-zA-Z0-9]*);")
    private val DOCTYPE = Regex("<!DOCTYPE[^>\\[]*(\\[[^\\]]*\\])?\\s*>", RegexOption.IGNORE_CASE)

    fun parse(bytes: ByteArray): Element {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isValidating = false
            isExpandEntityReferences = false
            runCatching {
                setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            }
        }
        val builder = factory.newDocumentBuilder()
        // Never fetch external DTDs or entities: books are untrusted and the app is offline.
        builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        return builder.parse(ByteArrayInputStream(bytes)).documentElement
    }

    /** Parses XHTML leniently enough for real-world books: no DOCTYPE, HTML entities mapped. */
    fun parseXhtml(bytes: ByteArray): Element {
        val text = String(bytes, Charsets.UTF_8)
            .replace(DOCTYPE, "")
            .replace(ENTITY) { m ->
                val name = m.groupValues[1]
                when {
                    name in setOf("amp", "lt", "gt", "quot", "apos") -> m.value
                    else -> HTML_ENTITIES[name]?.let { "&#$it;" } ?: " "
                }
            }
        return parse(text.toByteArray(Charsets.UTF_8))
    }
}

internal val Node.local: String
    get() = localName ?: nodeName.substringAfter(':')

internal fun Element.childElements(): List<Element> {
    val result = ArrayList<Element>()
    val nodes = childNodes
    for (i in 0 until nodes.length) {
        val n = nodes.item(i)
        if (n is Element) result += n
    }
    return result
}

internal fun Element.children(name: String): List<Element> = childElements().filter { it.local == name }

internal fun Element.child(name: String): Element? = childElements().firstOrNull { it.local == name }

/** All descendants with local name [name], in document order. */
internal fun Element.descendants(name: String): List<Element> {
    val result = ArrayList<Element>()
    fun walk(e: Element) {
        for (c in e.childElements()) {
            if (c.local == name) result += c
            walk(c)
        }
    }
    walk(this)
    return result
}

/** An attribute by local name, whatever its namespace prefix. */
internal fun Element.attr(name: String): String? {
    if (hasAttribute(name)) return getAttribute(name)
    val attrs = attributes
    for (i in 0 until attrs.length) {
        val a = attrs.item(i)
        if (a.local == name) return a.nodeValue
    }
    return null
}

internal fun Element.text(): String = textContent.orEmpty().replace(Regex("\\s+"), " ").trim()
