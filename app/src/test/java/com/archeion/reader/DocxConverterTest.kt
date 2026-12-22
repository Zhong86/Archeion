package com.archeion.reader

import com.archeion.reader.format.docx.DocxConverter
import com.archeion.reader.format.web.Xml
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DocxConverterTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val w = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" " +
        "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
        "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
        "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\""

    private fun docx(body: String, vararg extra: Pair<String, String>): ZipFile {
        val file = tmp.newFile("doc.docx")
        val parts = mapOf(
            "word/document.xml" to "<w:document $w><w:body>$body</w:body></w:document>",
            "word/_rels/document.xml.rels" to """
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId5" Type="image" Target="media/image1.png"/>
                  <Relationship Id="rId9" Type="hyperlink" Target="https://example.com/?a=1&amp;b=2" TargetMode="External"/>
                </Relationships>
            """.trimIndent(),
            "word/styles.xml" to """
                <w:styles $w>
                  <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/></w:style>
                  <w:style w:type="paragraph" w:styleId="Kop2"><w:name w:val="Kop 2"/><w:pPr><w:outlineLvl w:val="1"/></w:pPr></w:style>
                  <w:style w:type="paragraph" w:styleId="MyChapter"><w:name w:val="My Chapter"/><w:basedOn w:val="Heading1"/></w:style>
                </w:styles>
            """.trimIndent(),
            "word/numbering.xml" to """
                <w:numbering $w>
                  <w:abstractNum w:abstractNumId="0">
                    <w:lvl w:ilvl="0"><w:numFmt w:val="bullet"/></w:lvl>
                    <w:lvl w:ilvl="1"><w:numFmt w:val="decimal"/></w:lvl>
                  </w:abstractNum>
                  <w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num>
                </w:numbering>
            """.trimIndent(),
            "docProps/core.xml" to """
                <cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/">
                  <dc:title>Annual &amp; Report</dc:title><dc:creator>Sam Doe</dc:creator>
                </cp:coreProperties>
            """.trimIndent(),
        ) + extra
        ZipOutputStream(file.outputStream()).use { out ->
            for ((name, content) in parts) {
                out.putNextEntry(ZipEntry(name))
                out.write(content.toByteArray())
            }
        }
        return ZipFile(file)
    }

    private fun p(text: String, style: String? = null, rPr: String = "") =
        "<w:p>" + (style?.let { "<w:pPr><w:pStyle w:val=\"$it\"/></w:pPr>" } ?: "") +
            "<w:r><w:rPr>$rPr</w:rPr><w:t xml:space=\"preserve\">$text</w:t></w:r></w:p>"

    private fun li(text: String, level: Int) =
        "<w:p><w:pPr><w:numPr><w:ilvl w:val=\"$level\"/><w:numId w:val=\"1\"/></w:numPr></w:pPr>" +
            "<w:r><w:t>$text</w:t></w:r></w:p>"

    @Test
    fun convertsStructureFormattingAndSections() {
        val body = p("Intro &lt;text&gt;") +
            p("Chapter One", "Heading1") +
            p("bold", rPr = "<w:b/>") + p("not bold", rPr = "<w:b w:val=\"0\"/>") +
            p("Details", "Kop2") +
            li("apple", 0) + li("first", 1) + li("second", 1) + li("pear", 0) +
            "<w:p><w:hyperlink r:id=\"rId9\"><w:r><w:t>site</w:t></w:r></w:hyperlink>" +
            "<w:hyperlink w:anchor=\"later\"><w:r><w:t>jump</w:t></w:r></w:hyperlink></w:p>" +
            "<w:p><w:r><w:drawing><wp:inline><wp:extent cx=\"952500\" cy=\"952500\"/>" +
            "<a:graphic><a:graphicData><a:blip r:embed=\"rId5\"/></a:graphicData></a:graphic>" +
            "</wp:inline></w:drawing></w:r></w:p>" +
            "<w:tbl><w:tr><w:tc><w:tcPr><w:gridSpan w:val=\"2\"/></w:tcPr>${p("cell")}</w:tc></w:tr></w:tbl>" +
            p("Chapter Two", "MyChapter") +
            "<w:p><w:bookmarkStart w:id=\"0\" w:name=\"later\"/><w:r><w:t>target</w:t></w:r></w:p>" +
            "<w:sectPr/>"

        val book = docx(body).use { DocxConverter.convert(it) }

        assertEquals("Annual & Report", book.title)
        assertEquals("Sam Doe", book.author)
        assertEquals(listOf("section-1.xhtml", "section-2.xhtml", "section-3.xhtml"), book.sections.map { it.path })
        assertEquals(listOf("Chapter One", "Details", "Chapter Two"), book.toc.map { it.title })
        assertEquals(listOf(0, 1, 0), book.toc.map { it.depth })
        assertEquals("section-2.xhtml", book.toc[1].path)

        // Every section must be well-formed XHTML, since it is served as application/xhtml+xml.
        book.sections.forEach { Xml.parse(it.html.toByteArray()) }

        val intro = book.sections[0].html
        assertTrue(intro.contains("<p>Intro &lt;text&gt;</p>"))

        val one = book.sections[1].html
        assertTrue(one.contains("<h1 id=\"h1\">Chapter One</h1>"))
        assertTrue(one.contains("<strong>bold</strong>"))
        assertFalse(one.contains("<strong>not bold"))
        assertTrue(one.contains("<h2 id=\"h2\">Details</h2>"))
        assertTrue(one.contains("<ul><li>apple</li>\n<ol><li>first</li>\n<li>second</li>\n</ol><li>pear</li>\n</ul>"))
        assertTrue(one.contains("<a href=\"https://example.com/?a=1&amp;b=2\">site</a>"))
        assertTrue(one.contains("<a href=\"section-3.xhtml#later\">jump</a>"))
        assertTrue(one.contains("<img src=\"word/media/image1.png\" alt=\"\" style=\"width:100px\"/>"))
        assertTrue(one.contains("<td colspan=\"2\"><p>cell</p>\n</td>"))

        assertTrue(book.sections[2].html.contains("<a id=\"later\"></a>target"))
    }

    @Test
    fun wordPageBreaksBecomeOriginalPageNumbers() {
        val body = "<w:p><w:r><w:t>Cover</w:t></w:r></w:p>" +
            // Word laid out a new page here.
            "<w:p><w:r><w:lastRenderedPageBreak/><w:t>Second page</w:t></w:r></w:p>" +
            // A manual break, then Word's own rendered-break marker for the same page: one page.
            "<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>" +
            "<w:p><w:r><w:lastRenderedPageBreak/><w:t>Third page</w:t></w:r></w:p>" +
            p("Chapter Two", "Heading1") +
            "<w:p><w:r><w:lastRenderedPageBreak/><w:t>Fourth page</w:t></w:r></w:p>"

        val book = docx(body).use { DocxConverter.convert(it) }

        assertEquals(listOf("1", "2", "3", "4"), book.pageList.map { it.label })
        assertEquals(
            listOf("section-1.xhtml", "section-1.xhtml", "section-1.xhtml", "section-2.xhtml"),
            book.pageList.map { it.path },
        )
        // Every marker exists as an anchor in its section, and the sections stay valid XHTML.
        for (page in book.pageList) {
            val html = book.sections.first { it.path == page.path }.html
            assertTrue(html.contains("<a id=\"${page.fragment}\"></a>"))
            Xml.parse(html.toByteArray())
        }
    }

    @Test
    fun noPageNumbersWithoutWordLayout() {
        // Files not saved by Word have no rendered breaks: page numbers would be guesses.
        val book = docx(p("one") + "<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>" + p("two")).use { DocxConverter.convert(it) }
        assertTrue(book.pageList.isEmpty())
    }

    @Test
    fun leadingHeadingDoesNotLeaveAnEmptySection() {
        val book = docx(p("Title", "Heading1") + p("text")).use { DocxConverter.convert(it) }
        assertEquals(1, book.sections.size)
    }

    @Test
    fun documentWithoutHeadingsIsOneSection() {
        val book = docx(p("just text")).use { DocxConverter.convert(it) }
        assertEquals(1, book.sections.size)
        assertTrue(book.toc.isEmpty())
    }

    @Test
    fun escapesAndDropsInvalidCharacters() {
        assertEquals("a&amp;b&lt;c&gt;&quot;d", DocxConverter.escape("a&b<c>\"d\u0001"))
    }
}
