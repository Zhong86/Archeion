package com.archeion.reader.format.epub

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

class ManifestItem(val id: String, val path: String, val mediaType: String, val properties: Set<String>)

/** What the OPF package document says about a book, with every href resolved to a zip path. */
class EpubPackage(
    val title: String?,
    val author: String?,
    val manifest: Map<String, ManifestItem>,
    val spine: List<String>,
    val toc: List<TocEntry>,
    val coverPath: String?,
    val pageList: List<PageTarget> = emptyList(),
) {
    private val byPath = manifest.values.associateBy { it.path }

    fun mediaType(path: String): String =
        byPath[path]?.mediaType ?: ResourcePaths.guessMediaType(path)

    companion object {

        fun read(zip: ZipFile): EpubPackage {
            val opfPath = rootFile(zip)
            val opf = Xml.parse(zip.bytes(opfPath) ?: throw IOException("Missing $opfPath"))

            val metadata = opf.child("metadata")
            val title = metadata?.descendants("title")?.firstOrNull()?.text()?.ifBlank { null }
            val author = metadata?.descendants("creator")?.map { it.text() }
                ?.filter { it.isNotBlank() }?.joinToString(", ")?.ifBlank { null }

            val manifest = LinkedHashMap<String, ManifestItem>()
            opf.child("manifest")?.children("item")?.forEach { item ->
                val id = item.attr("id") ?: return@forEach
                val href = item.attr("href") ?: return@forEach
                manifest[id] = ManifestItem(
                    id = id,
                    path = ResourcePaths.resolve(opfPath, href),
                    mediaType = item.attr("media-type") ?: ResourcePaths.guessMediaType(href),
                    properties = item.attr("properties").orEmpty().split(' ').filter { it.isNotBlank() }.toSet(),
                )
            }

            val spineElement = opf.child("spine")
            val spine = spineElement?.children("itemref").orEmpty()
                .filter { it.attr("linear") != "no" }
                .mapNotNull { manifest[it.attr("idref")]?.path }
                .ifEmpty {
                    // Some books mark everything non-linear; show it all rather than nothing.
                    spineElement?.children("itemref").orEmpty().mapNotNull { manifest[it.attr("idref")]?.path }
                }

            val ncx = spineElement?.attr("toc")?.let { manifest[it] }
                ?: manifest.values.firstOrNull { it.mediaType == "application/x-dtbncx+xml" }
            val toc = navToc(zip, manifest.values) ?: ncxToc(zip, ncx) ?: emptyList()
            val pageList = navPageList(zip, manifest.values) ?: ncxPageList(zip, ncx) ?: emptyList()

            return EpubPackage(title, author, manifest, spine, toc, coverPath(metadata, manifest), pageList)
        }

        private fun rootFile(zip: ZipFile): String {
            val container = zip.bytes("META-INF/container.xml")?.let { Xml.parse(it) }
            val fromContainer = container?.descendants("rootfile")
                ?.firstOrNull { it.attr("media-type") == null || it.attr("media-type") == "application/oebps-package+xml" }
                ?.attr("full-path")
            if (fromContainer != null && zip.getEntry(fromContainer) != null) return fromContainer
            // Broken container.xml: fall back to the first .opf file in the archive.
            return zip.entries().asSequence().map { it.name }.firstOrNull { it.endsWith(".opf", true) }
                ?: throw IOException("No package document")
        }

        private fun coverPath(metadata: Element?, manifest: Map<String, ManifestItem>): String? {
            manifest.values.firstOrNull { "cover-image" in it.properties }?.let { return it.path }
            val coverId = metadata?.descendants("meta")
                ?.firstOrNull { it.attr("name") == "cover" }?.attr("content")
            manifest[coverId]?.takeIf { it.mediaType.startsWith("image/") }?.let { return it.path }
            return manifest.values.firstOrNull {
                it.mediaType.startsWith("image/") && it.id.contains("cover", ignoreCase = true)
            }?.path
        }

        /** EPUB 3 navigation document. */
        private fun navToc(zip: ZipFile, items: Collection<ManifestItem>): List<TocEntry>? {
            val nav = items.firstOrNull { "nav" in it.properties } ?: return null
            val root = runCatching { Xml.parseXhtml(zip.bytes(nav.path) ?: return null) }.getOrNull()
                ?: return null
            val navs = root.descendants("nav")
            val tocNav = navs.firstOrNull { it.attr("type")?.split(' ')?.contains("toc") == true }
                ?: navs.firstOrNull() ?: return null
            val entries = ArrayList<TocEntry>()
            fun walk(list: Element, depth: Int) {
                for (li in list.children("li")) {
                    val label = li.childElements().firstOrNull { it.local == "a" || it.local == "span" }
                    val href = label?.attr("href")
                    if (label != null && href != null) {
                        entries += TocEntry(
                            label.text().ifBlank { "•" },
                            ResourcePaths.resolve(nav.path, href),
                            ResourcePaths.fragment(href),
                            depth,
                        )
                    }
                    li.child("ol")?.let { walk(it, depth + 1) }
                }
            }
            tocNav.child("ol")?.let { walk(it, 0) }
            return entries.ifEmpty { null }
        }

        /** EPUB 3 page list: the print edition's page numbers, as a nav of links. */
        private fun navPageList(zip: ZipFile, items: Collection<ManifestItem>): List<PageTarget>? {
            val nav = items.firstOrNull { "nav" in it.properties } ?: return null
            val root = runCatching { Xml.parseXhtml(zip.bytes(nav.path) ?: return null) }.getOrNull()
                ?: return null
            val pages = root.descendants("nav")
                .firstOrNull { it.attr("type")?.split(' ')?.contains("page-list") == true } ?: return null
            return pages.descendants("a").mapNotNull { a ->
                val href = a.attr("href") ?: return@mapNotNull null
                val label = a.text().ifBlank { return@mapNotNull null }
                PageTarget(label, ResourcePaths.resolve(nav.path, href), ResourcePaths.fragment(href))
            }.ifEmpty { null }
        }

        /** EPUB 2 page list, from the NCX. */
        private fun ncxPageList(zip: ZipFile, ncx: ManifestItem?): List<PageTarget>? {
            ncx ?: return null
            val root = runCatching { Xml.parse(zip.bytes(ncx.path) ?: return null) }.getOrNull()
                ?: return null
            return root.child("pageList")?.children("pageTarget").orEmpty().mapNotNull { target ->
                val src = target.child("content")?.attr("src") ?: return@mapNotNull null
                val label = target.child("navLabel")?.child("text")?.text()?.ifBlank { null }
                    ?: target.attr("value") ?: return@mapNotNull null
                PageTarget(label, ResourcePaths.resolve(ncx.path, src), ResourcePaths.fragment(src))
            }.ifEmpty { null }
        }

        /** EPUB 2 NCX table of contents. */
        private fun ncxToc(zip: ZipFile, ncx: ManifestItem?): List<TocEntry>? {
            ncx ?: return null
            val root = runCatching { Xml.parse(zip.bytes(ncx.path) ?: return null) }.getOrNull()
                ?: return null
            val entries = ArrayList<TocEntry>()
            fun walk(parent: Element, depth: Int) {
                for (point in parent.children("navPoint")) {
                    val label = point.child("navLabel")?.child("text")?.text().orEmpty()
                    val src = point.child("content")?.attr("src")
                    if (src != null) {
                        entries += TocEntry(
                            label.ifBlank { "•" },
                            ResourcePaths.resolve(ncx.path, src),
                            ResourcePaths.fragment(src),
                            depth,
                        )
                    }
                    walk(point, depth + 1)
                }
            }
            root.child("navMap")?.let { walk(it, 0) }
            return entries.ifEmpty { null }
        }
    }
}

internal fun ZipFile.bytes(path: String): ByteArray? =
    getEntry(path)?.let { entry -> getInputStream(entry).use { it.readBytes() } }
