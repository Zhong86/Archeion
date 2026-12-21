package com.archeion.reader

import com.archeion.reader.format.epub.EpubPackage
import com.archeion.reader.format.web.ResourcePaths
import com.archeion.reader.ui.reader.web.PublicationServer
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EpubPackageTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun epub(vararg entries: Pair<String, String>): ZipFile {
        val file = tmp.newFile("book.epub")
        ZipOutputStream(file.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("mimetype"))
            out.write("application/epub+zip".toByteArray())
            for ((name, body) in entries) {
                out.putNextEntry(ZipEntry(name))
                out.write(body.toByteArray())
            }
        }
        return ZipFile(file)
    }

    private val container = "META-INF/container.xml" to """
        <?xml version="1.0"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles>
            <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
          </rootfiles>
        </container>
    """.trimIndent()

    @Test
    fun readsEpub3MetadataSpineNavAndCover() {
        val opf = "OEBPS/content.opf" to """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>The   Test Book</dc:title>
                <dc:creator>Ada Writer</dc:creator>
                <dc:creator>Bo Helper</dc:creator>
              </metadata>
              <manifest>
                <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                <item id="c1" href="text/chapter%201.xhtml" media-type="application/xhtml+xml"/>
                <item id="c2" href="text/ch2.xhtml" media-type="application/xhtml+xml"/>
                <item id="notes" href="text/notes.xhtml" media-type="application/xhtml+xml"/>
                <item id="img" href="images/cover.jpg" media-type="image/jpeg" properties="cover-image"/>
              </manifest>
              <spine>
                <itemref idref="c1"/>
                <itemref idref="c2"/>
                <itemref idref="notes" linear="no"/>
              </spine>
            </package>
        """.trimIndent()
        val nav = "OEBPS/nav.xhtml" to """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE html>
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
              <body>
                <nav epub:type="landmarks"><ol><li><a href="text/ch2.xhtml">Wrong</a></li></ol></nav>
                <nav epub:type="toc">
                  <ol>
                    <li><a href="text/chapter%201.xhtml">One&nbsp;&mdash; start</a>
                      <ol><li><a href="text/chapter%201.xhtml#part-b">Part B</a></li></ol>
                    </li>
                    <li><a href="text/ch2.xhtml">Two</a></li>
                  </ol>
                </nav>
              </body>
            </html>
        """.trimIndent()

        val pkg = epub(container, opf, nav).use { EpubPackage.read(it) }

        assertEquals("The Test Book", pkg.title)
        assertEquals("Ada Writer, Bo Helper", pkg.author)
        assertEquals(listOf("OEBPS/text/chapter 1.xhtml", "OEBPS/text/ch2.xhtml"), pkg.spine)
        assertEquals("OEBPS/images/cover.jpg", pkg.coverPath)
        assertEquals(3, pkg.toc.size)
        assertEquals("One — start", pkg.toc[0].title)
        assertEquals("OEBPS/text/chapter 1.xhtml", pkg.toc[1].path)
        assertEquals("part-b", pkg.toc[1].fragment)
        assertEquals(1, pkg.toc[1].depth)
        assertEquals("application/xhtml+xml", pkg.mediaType("OEBPS/text/ch2.xhtml"))
    }

    @Test
    fun readsEpub2NcxAndMetaCover() {
        val opf = "OEBPS/content.opf" to """
            <?xml version="1.0"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:opf="http://www.idpf.org/2007/opf">
                <dc:title>Old Book</dc:title>
                <meta name="cover" content="cov"/>
              </metadata>
              <manifest>
                <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                <item id="a" href="a.html" media-type="application/xhtml+xml"/>
                <item id="cov" href="../cover.png" media-type="image/png"/>
              </manifest>
              <spine toc="ncx"><itemref idref="a"/></spine>
            </package>
        """.trimIndent()
        val ncx = "OEBPS/toc.ncx" to """
            <?xml version="1.0"?>
            <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
              <navMap>
                <navPoint id="p1"><navLabel><text>Start</text></navLabel><content src="a.html#top"/>
                  <navPoint id="p2"><navLabel><text>Inner</text></navLabel><content src="a.html"/></navPoint>
                </navPoint>
              </navMap>
            </ncx>
        """.trimIndent()

        val pkg = epub(container, opf, ncx).use { EpubPackage.read(it) }

        assertEquals("Old Book", pkg.title)
        assertNull(pkg.author)
        assertEquals("cover.png", pkg.coverPath)
        assertEquals(listOf("Start", "Inner"), pkg.toc.map { it.title })
        assertEquals("top", pkg.toc[0].fragment)
        assertEquals(1, pkg.toc[1].depth)
    }

    @Test
    fun fallsBackToFirstOpfWhenContainerIsBroken() {
        val broken = "META-INF/container.xml" to "<container><rootfiles/></container>"
        val opf = "pkg.opf" to """
            <package xmlns="http://www.idpf.org/2007/opf"><metadata/>
              <manifest><item id="a" href="a.xhtml" media-type="application/xhtml+xml"/></manifest>
              <spine><itemref idref="a"/></spine>
            </package>
        """.trimIndent()
        val pkg = epub(broken, opf).use { EpubPackage.read(it) }
        assertEquals(listOf("a.xhtml"), pkg.spine)
        assertTrue(pkg.toc.isEmpty())
    }

    @Test
    fun resolvesRelativePaths() {
        assertEquals("OEBPS/img/a.png", ResourcePaths.resolve("OEBPS/text/c.xhtml", "../img/a.png"))
        assertEquals("OEBPS/text/c.xhtml", ResourcePaths.resolve("OEBPS/text/c.xhtml", "#note"))
        assertEquals("a b+c.xhtml", ResourcePaths.resolve("x.opf", "a%20b+c.xhtml"))
        assertEquals("root.css", ResourcePaths.resolve("a/b/c.xhtml", "/root.css"))
        assertEquals("note", ResourcePaths.fragment("c.xhtml#note"))
    }

    @Test
    fun injectsReaderHead() {
        assertEquals(
            "<html><head><title>t</title>X</head><body/></html>",
            PublicationServer.inject("<html><head><title>t</title></head><body/></html>", "X"),
        )
        assertEquals(
            "<html><head>X</head><body>b</body></html>",
            PublicationServer.inject("<html><body>b</body></html>", "X"),
        )
        assertEquals("X<p>bare</p>", PublicationServer.inject("<p>bare</p>", "X"))
    }
}
