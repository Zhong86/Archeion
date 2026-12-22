package com.archeion.reader.format.docx

import com.archeion.reader.format.epub.bytes
import com.archeion.reader.format.web.PageTarget
import com.archeion.reader.format.web.ResourcePaths
import com.archeion.reader.format.web.TocEntry
import com.archeion.reader.format.web.Xml
import com.archeion.reader.format.web.attr
import com.archeion.reader.format.web.child
import com.archeion.reader.format.web.childElements
import com.archeion.reader.format.web.children
import com.archeion.reader.format.web.descendants
import com.archeion.reader.format.web.local
import com.archeion.reader.format.web.text
import java.io.IOException
import java.util.zip.ZipFile
import org.w3c.dom.Element

class DocxSection(val path: String, val html: String)

class DocxBook(
    val title: String?,
    val author: String?,
    val sections: List<DocxSection>,
    val toc: List<TocEntry>,
    /** Word's page numbers, from where it last laid the document out; empty if unknown. */
    val pageList: List<PageTarget> = emptyList(),
)

/**
 * Converts a .docx (WordprocessingML) into XHTML sections for the web reader.
 *
 * Covers what books and long documents mostly use: headings (by style), paragraph
 * alignment, bold/italic/underline/strike/super/subscript/colour, lists, tables, images,
 * hyperlinks and internal bookmarks. The document is split into sections at each Heading 1
 * so long files load and paginate chapter by chapter.
 */
class DocxConverter private constructor(private val zip: ZipFile) {

    private class Relationship(val target: String, val external: Boolean)
    private class Heading(val title: String, val section: Int, val id: String, val level: Int)

    private val rels = readRelationships()
    private val headingStyles = readHeadingStyles()
    private val orderedLists = readNumbering()

    private val sections = ArrayList<String>()
    private var current = StringBuilder()
    private val headings = ArrayList<Heading>()
    private val anchorSections = HashMap<String, Int>()
    private val openLists = ArrayList<String>()
    private var tableDepth = 0
    private var headingCounter = 0

    // Original pages: Word records a lastRenderedPageBreak wherever a page began when it last
    // laid the document out. Each one becomes an anchor the reader can find.
    private val pages = ArrayList<PageTarget>()
    private var sawRenderedBreak = false
    private var textSinceBreak = true
    private var explicitBreakPending = false

    private fun convert(): DocxBook {
        val document = zip.bytes(DOCUMENT)?.let { Xml.parse(it) } ?: throw IOException("Missing $DOCUMENT")
        val body = document.child("body") ?: throw IOException("Document has no body")
        current.append(pageMarker(explicit = false))
        blocks(body)
        closeLists()
        finishSection()
        if (sections.isEmpty()) sections += ""

        val core = zip.bytes("docProps/core.xml")?.let { runCatching { Xml.parse(it) }.getOrNull() }
        val title = core?.descendants("title")?.firstOrNull()?.text()?.ifBlank { null }
            ?: headings.firstOrNull()?.title
        val author = core?.descendants("creator")?.firstOrNull()?.text()?.ifBlank { null }

        val docs = sections.mapIndexed { i, html ->
            DocxSection(sectionPath(i), page(title ?: "Document", resolveAnchors(html)))
        }
        val toc = headings.filter { it.level <= 3 }.map {
            TocEntry(it.title, sectionPath(it.section), it.id, it.level - 1)
        }
        return DocxBook(title, author, docs, toc, if (sawRenderedBreak) pages else emptyList())
    }

    // --- Block level ----------------------------------------------------------------------

    private fun blocks(container: Element) {
        for (e in container.childElements()) {
            when (e.local) {
                "p" -> paragraph(e)
                "tbl" -> {
                    closeLists()
                    table(e)
                }
                "sdt" -> e.child("sdtContent")?.let { blocks(it) }
                "customXml", "ins" -> blocks(e)
            }
        }
    }

    private fun paragraph(p: Element) {
        val pPr = p.child("pPr")
        val level = headingLevel(pPr)
        val numPr = pPr?.child("numPr")

        // Page anchors alone don't make a section worth keeping; the heading joins them.
        if (level == 1 && tableDepth == 0 && current.replace(PAGE_ANCHOR, "").isNotBlank()) {
            closeLists()
            finishSection()
        }

        val breakBefore = if (toggled(pPr?.child("pageBreakBefore"))) pageMarker(explicit = true) else ""
        val content = breakBefore + inline(p)
        val align = when (pPr?.child("jc")?.attr("val")) {
            "center" -> "center"
            "right", "end" -> "right"
            "both", "distribute" -> "justify"
            else -> null
        }
        val style = align?.let { " style=\"text-align:$it\"" }.orEmpty()

        when {
            level != null -> {
                closeLists()
                val id = "h${++headingCounter}"
                val tag = "h${level.coerceIn(1, 6)}"
                val title = p.text()
                if (title.isNotBlank()) headings += Heading(title, sections.size, id, level)
                current.append("<$tag id=\"$id\"$style>$content</$tag>\n")
            }
            numPr != null -> {
                val ilvl = numPr.child("ilvl")?.attr("val")?.toIntOrNull()?.coerceIn(0, 8) ?: 0
                val numId = numPr.child("numId")?.attr("val")
                if (numId == null || numId == "0") {
                    closeLists()
                    current.append("<p$style>$content</p>\n")
                } else {
                    val tag = if (orderedLists[numId]?.get(ilvl) == true) "ol" else "ul"
                    while (openLists.size > ilvl + 1) current.append("</${openLists.removeAt(openLists.lastIndex)}>")
                    if (openLists.size == ilvl + 1 && openLists.last() != tag) {
                        current.append("</${openLists.removeAt(openLists.lastIndex)}>")
                    }
                    while (openLists.size < ilvl + 1) {
                        current.append("<$tag>")
                        openLists += tag
                    }
                    current.append("<li$style>$content</li>\n")
                }
            }
            else -> {
                closeLists()
                current.append("<p$style>").append(content.ifEmpty { "&#160;" }).append("</p>\n")
            }
        }
    }

    private fun table(tbl: Element) {
        tableDepth++
        current.append("<table><tbody>\n")
        for (tr in tbl.children("tr")) {
            current.append("<tr>")
            for (tc in tr.children("tc")) {
                val span = tc.child("tcPr")?.child("gridSpan")?.attr("val")?.toIntOrNull()
                current.append(if (span != null && span > 1) "<td colspan=\"$span\">" else "<td>")
                blocks(tc)
                closeLists()
                current.append("</td>")
            }
            current.append("</tr>\n")
        }
        current.append("</tbody></table>\n")
        tableDepth--
    }

    private fun closeLists() {
        while (openLists.isNotEmpty()) current.append("</${openLists.removeAt(openLists.lastIndex)}>\n")
    }

    private fun finishSection() {
        if (current.isNotBlank()) sections += current.toString()
        current = StringBuilder()
    }

    // --- Inline level ---------------------------------------------------------------------

    private fun inline(parent: Element): String {
        val out = StringBuilder()
        for (e in parent.childElements()) {
            when (e.local) {
                "r" -> out.append(run(e))
                "hyperlink" -> {
                    val href = e.attr("id")?.let { rels[it] }?.takeIf { it.external }?.target
                        ?: e.attr("anchor")?.let { "$ANCHOR_START$it$ANCHOR_END" }
                    val inner = inline(e)
                    if (href == null) out.append(inner)
                    else out.append("<a href=\"").append(escape(href)).append("\">").append(inner).append("</a>")
                }
                "bookmarkStart" -> e.attr("name")?.let { name ->
                    anchorSections[name] = sections.size
                    out.append("<a id=\"").append(escape(name)).append("\"></a>")
                }
                "ins", "smartTag", "customXml", "fldSimple", "dir", "bdo" -> out.append(inline(e))
                "sdt" -> e.child("sdtContent")?.let { out.append(inline(it)) }
                "oMath", "oMathPara" -> out.append(escape(e.text()))
            }
        }
        return out.toString()
    }

    private fun run(r: Element): String {
        val text = StringBuilder()
        for (e in r.childElements()) {
            when (e.local) {
                "t" -> {
                    val value = e.textContent.orEmpty()
                    if (value.isNotBlank()) textSinceBreak = true
                    text.append(escape(value))
                }
                "tab" -> text.append("&#8195;")
                "br", "cr" -> text.append(if (e.attr("type") == "page") pageMarker(explicit = true) else "<br/>")
                "lastRenderedPageBreak" -> {
                    sawRenderedBreak = true
                    text.append(pageMarker(explicit = false))
                }
                "noBreakHyphen" -> text.append("&#8209;")
                "softHyphen" -> text.append("&#173;")
                "drawing" -> image(e.descendants("blip").firstOrNull()?.attr("embed"), e)?.let { text.append(it) }
                "pict", "object" -> image(e.descendants("imagedata").firstOrNull()?.attr("id"), null)?.let { text.append(it) }
            }
        }
        if (text.isEmpty()) return ""
        val rPr = r.child("rPr") ?: return text.toString()

        val open = StringBuilder()
        val close = ArrayList<String>()
        fun wrap(tag: String, attrs: String = "") {
            open.append("<$tag$attrs>")
            close.add(0, "</$tag>")
        }
        if (toggled(rPr.child("b"))) wrap("strong")
        if (toggled(rPr.child("i"))) wrap("em")
        rPr.child("u")?.let { if (it.attr("val") != "none") wrap("u") }
        if (toggled(rPr.child("strike")) || toggled(rPr.child("dstrike"))) wrap("s")
        when (rPr.child("vertAlign")?.attr("val")) {
            "superscript" -> wrap("sup")
            "subscript" -> wrap("sub")
        }
        rPr.child("color")?.attr("val")?.takeIf { HEX_COLOR.matches(it) }?.let {
            wrap("span", " style=\"color:#$it\"")
        }
        return open.toString() + text + close.joinToString("")
    }

    private fun image(relId: String?, drawing: Element?): String? {
        val rel = relId?.let { rels[it] } ?: return null
        if (rel.external) return null
        val src = rel.target.replace(" ", "%20")
        // Drawing extents are in EMUs: 914400 per inch, 96 CSS px per inch.
        val widthPx = drawing?.descendants("extent")?.firstOrNull()?.attr("cx")?.toLongOrNull()?.div(9525)
        val style = widthPx?.takeIf { it > 0 }?.let { " style=\"width:${it}px\"" }.orEmpty()
        return "<img src=\"${escape(src)}\" alt=\"\"$style/>"
    }

    /**
     * Starts the next original page here and returns its anchor. Word often marks a manual
     * page break twice (the break, then a rendered break before the next text); that's one page.
     */
    private fun pageMarker(explicit: Boolean): String {
        if (!explicit && explicitBreakPending && !textSinceBreak) {
            explicitBreakPending = false
            return ""
        }
        val number = pages.size + 1
        val id = "arch-page-$number"
        pages += PageTarget(number.toString(), sectionPath(sections.size), id)
        explicitBreakPending = explicit
        textSinceBreak = false
        return "<a id=\"$id\"></a>"
    }

    private fun toggled(e: Element?): Boolean =
        e != null && e.attr("val").let { it == null || it !in setOf("0", "false", "off") }

    // --- Document parts -------------------------------------------------------------------

    private fun headingLevel(pPr: Element?): Int? {
        pPr ?: return null
        pPr.child("outlineLvl")?.attr("val")?.toIntOrNull()?.let { if (it in 0..5) return it + 1 }
        val styleId = pPr.child("pStyle")?.attr("val") ?: return null
        return headingStyles[styleId]
    }

    private fun readRelationships(): Map<String, Relationship> {
        val root = zip.bytes("word/_rels/document.xml.rels")?.let { runCatching { Xml.parse(it) }.getOrNull() }
            ?: return emptyMap()
        return root.children("Relationship").mapNotNull { rel ->
            val id = rel.attr("Id") ?: return@mapNotNull null
            val target = rel.attr("Target") ?: return@mapNotNull null
            val external = rel.attr("TargetMode") == "External"
            id to Relationship(if (external) target else ResourcePaths.resolve(DOCUMENT, target), external)
        }.toMap()
    }

    /** Heading level per paragraph style id, following basedOn chains. */
    private fun readHeadingStyles(): Map<String, Int> {
        val root = zip.bytes("word/styles.xml")?.let { runCatching { Xml.parse(it) }.getOrNull() }
            ?: return emptyMap()
        class Style(val name: String?, val outline: Int?, val basedOn: String?)
        val styles = root.children("style").filter { it.attr("type") == "paragraph" }.mapNotNull { s ->
            val id = s.attr("styleId") ?: return@mapNotNull null
            id to Style(
                s.child("name")?.attr("val"),
                s.child("pPr")?.child("outlineLvl")?.attr("val")?.toIntOrNull(),
                s.child("basedOn")?.attr("val"),
            )
        }.toMap()

        fun level(id: String, depth: Int = 0): Int? {
            val style = styles[id] ?: return null
            style.outline?.let { if (it in 0..5) return it + 1 }
            val name = style.name?.lowercase().orEmpty()
            HEADING_NAME.matchEntire(name)?.let { return it.groupValues[1].toInt().coerceIn(1, 6) }
            if (name == "title") return 1
            return if (depth < 10) style.basedOn?.let { level(it, depth + 1) } else null
        }
        return styles.keys.mapNotNull { id -> level(id)?.let { id to it } }.toMap()
    }

    /** Per numId, which indent levels are numbered (true) rather than bulleted. */
    private fun readNumbering(): Map<String, Map<Int, Boolean>> {
        val root = zip.bytes("word/numbering.xml")?.let { runCatching { Xml.parse(it) }.getOrNull() }
            ?: return emptyMap()
        val abstract = root.children("abstractNum").associate { a ->
            a.attr("abstractNumId") to a.children("lvl").associate { lvl ->
                val format = lvl.child("numFmt")?.attr("val")
                (lvl.attr("ilvl")?.toIntOrNull() ?: 0) to (format != null && format != "bullet" && format != "none")
            }
        }
        return root.children("num").mapNotNull { num ->
            val id = num.attr("numId") ?: return@mapNotNull null
            val levels = abstract[num.child("abstractNumId")?.attr("val")] ?: return@mapNotNull null
            id to levels
        }.toMap()
    }

    // --- Output ---------------------------------------------------------------------------

    private fun resolveAnchors(html: String): String =
        ANCHOR.replace(html) { m ->
            val name = m.groupValues[1]
            val section = anchorSections[name]
            (section?.let { sectionPath(it) } ?: "") + "#" + name
        }

    private fun page(title: String, body: String) = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>")
        append(escape(title))
        append("</title><style type=\"text/css\">").append(STYLE).append("</style></head>\n<body>\n")
        append(body)
        append("</body></html>\n")
    }

    companion object {
        private const val DOCUMENT = "word/document.xml"
        private const val ANCHOR_START = "@@anchor:"
        private const val ANCHOR_END = "@@"
        private val ANCHOR = Regex("@@anchor:(.*?)@@")
        private val HEADING_NAME = Regex("heading\\s*([1-9])")
        private val HEX_COLOR = Regex("[0-9A-Fa-f]{6}")
        private val PAGE_ANCHOR = Regex("<a id=\"arch-page-\\d+\"></a>")

        private const val STYLE =
            "body{font-family:serif;line-height:1.5}" +
                "p{margin:0 0 0.6em 0}" +
                "h1,h2,h3,h4,h5,h6{line-height:1.25;margin:1em 0 0.5em 0}" +
                "table{border-collapse:collapse;margin:0.6em 0;max-width:100%}" +
                "td{border:1px solid #999;padding:0.25em 0.4em;vertical-align:top}" +
                "td p{margin:0}"

        fun sectionPath(index: Int) = "section-${index + 1}.xhtml"

        fun convert(zip: ZipFile): DocxBook = DocxConverter(zip).convert()

        /** Escapes text for XHTML, dropping characters XML does not allow. */
        internal fun escape(s: String): String {
            val out = StringBuilder(s.length + 16)
            for (c in s) {
                when {
                    c == '&' -> out.append("&amp;")
                    c == '<' -> out.append("&lt;")
                    c == '>' -> out.append("&gt;")
                    c == '"' -> out.append("&quot;")
                    c < ' ' && c != '\t' && c != '\n' && c != '\r' -> Unit
                    else -> out.append(c)
                }
            }
            return out.toString()
        }
    }
}
