package dev.metzook.teleprompter.vault.importing

import dev.metzook.teleprompter.vault.MarkdownParser
import dev.metzook.teleprompter.vault.ParaKind
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * .docx → Markdown on hand-built packages: the XML is what Word and Google
 * Docs write (namespaces, rPr toggles, numbering indirection, localized style
 * ids), trimmed to the elements under test.
 */
class DocxImportTest {

    private val ns = """xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """ +
        """xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006""""

    private fun doc(body: String) =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:document $ns><w:body>$body</w:body></w:document>"""

    private val styles = """<?xml version="1.0" encoding="UTF-8"?>
        <w:styles $ns>
          <w:docDefaults><w:rPrDefault><w:rPr><w:lang w:val="en-US"/></w:rPr></w:rPrDefault></w:docDefaults>
          <w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style>
          <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/>
            <w:pPr><w:outlineLvl w:val="0"/></w:pPr><w:rPr><w:b/></w:rPr></w:style>
          <w:style w:type="paragraph" w:styleId="Titre2"><w:name w:val="heading 2"/><w:basedOn w:val="Normal"/></w:style>
          <w:style w:type="paragraph" w:styleId="Heading3"><w:name w:val="Heading 3"/></w:style>
          <w:style w:type="paragraph" w:styleId="MyHeading"><w:name w:val="My heading"/><w:basedOn w:val="Heading3"/></w:style>
          <w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/></w:style>
          <w:style w:type="paragraph" w:styleId="ListBullet"><w:name w:val="List Bullet"/>
            <w:pPr><w:numPr><w:numId w:val="1"/></w:numPr></w:pPr></w:style>
          <w:style w:type="paragraph" w:styleId="ListBullet2"><w:name w:val="List Bullet 2"/>
            <w:pPr><w:numPr><w:numId w:val="1"/></w:numPr></w:pPr></w:style>
          <w:style w:type="character" w:styleId="Strong"><w:name w:val="Strong"/><w:rPr><w:b/></w:rPr></w:style>
        </w:styles>"""

    private val numbering = """<?xml version="1.0" encoding="UTF-8"?>
        <w:numbering $ns>
          <w:abstractNum w:abstractNumId="10">
            <w:lvl w:ilvl="0"><w:numFmt w:val="bullet"/></w:lvl>
            <w:lvl w:ilvl="1"><w:numFmt w:val="bullet"/></w:lvl>
          </w:abstractNum>
          <w:abstractNum w:abstractNumId="20">
            <w:lvl w:ilvl="0"><w:numFmt w:val="decimal"/></w:lvl>
            <w:lvl w:ilvl="1"><w:numFmt w:val="lowerLetter"/></w:lvl>
          </w:abstractNum>
          <w:num w:numId="1"><w:abstractNumId w:val="10"/></w:num>
          <w:num w:numId="2"><w:abstractNumId w:val="20"/></w:num>
        </w:numbering>"""

    private fun docx(body: String, withStyles: Boolean = true): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun put(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            put("[Content_Types].xml", "<Types/>")
            put("word/document.xml", doc(body))
            if (withStyles) {
                put("word/styles.xml", styles)
                put("word/numbering.xml", numbering)
            }
        }
        return out.toByteArray()
    }

    private fun convert(body: String, withStyles: Boolean = true) =
        DocxImport.convert(ByteArrayInputStream(docx(body, withStyles)))

    private fun md(body: String, withStyles: Boolean = true) = convert(body, withStyles).markdown

    private fun p(text: String, pPr: String = "") = """<w:p><w:pPr>$pPr</w:pPr><w:r><w:t xml:space="preserve">$text</w:t></w:r></w:p>"""

    private fun style(id: String) = """<w:pStyle w:val="$id"/>"""

    private fun num(id: Int, level: Int) = """<w:numPr><w:ilvl w:val="$level"/><w:numId w:val="$id"/></w:numPr>"""

    @Test
    fun `paragraphs become blank-line separated paragraphs`() {
        assertEquals("First one.\n\nSecond one.", md(p("First one.") + p("Second one.")))
    }

    @Test
    fun `heading styles map by name, including localized ids and inherited styles`() {
        val out = md(
            p("Big", style("Title")) +
                p("Intro", style("Heading1")) +
                p("Partie deux", style("Titre2")) +
                p("Third", style("Heading3")) +
                p("Custom", style("MyHeading")) +
                p("Body"),
        )
        assertEquals("# Big\n\n# Intro\n\n## Partie deux\n\n### Third\n\n### Custom\n\nBody", out)
    }

    @Test
    fun `a direct outline level makes a heading`() {
        assertEquals("## Outline", md(p("Outline", """<w:outlineLvl w:val="1"/>""")))
    }

    @Test
    fun `headings carry no inline marks`() {
        val body = """<w:p><w:pPr>${style("Heading1")}</w:pPr><w:r><w:rPr><w:b/></w:rPr><w:t>Bold</w:t></w:r><w:r><w:t xml:space="preserve"> title</w:t></w:r></w:p>"""
        assertEquals("# Bold title", md(body))
    }

    @Test
    fun `bold and italic runs, with spaces kept outside the marks`() {
        val body = "<w:p>" +
            """<w:r><w:t xml:space="preserve">Say </w:t></w:r>""" +
            """<w:r><w:rPr><w:b/></w:rPr><w:t xml:space="preserve">this </w:t></w:r>""" +
            """<w:r><w:rPr><w:b w:val="1"/></w:rPr><w:t>loud</w:t></w:r>""" +
            """<w:r><w:t xml:space="preserve"> and </w:t></w:r>""" +
            """<w:r><w:rPr><w:i/></w:rPr><w:t>this</w:t></w:r>""" +
            """<w:r><w:rPr><w:i w:val="0"/></w:rPr><w:t xml:space="preserve"> soft, </w:t></w:r>""" +
            """<w:r><w:rPr><w:rStyle w:val="Strong"/></w:rPr><w:t>strong</w:t></w:r>""" +
            "</w:p>"
        val out = md(body)
        assertEquals("Say **this loud** and *this* soft, **strong**", out)
        val inlines = MarkdownParser.parse(out).paragraphs.single().inlines
        assertEquals(listOf("this loud", "strong"), inlines.filter { it.bold }.map { it.text })
        assertEquals(listOf("this"), inlines.filter { it.italic }.map { it.text })
    }

    @Test
    fun `a styled span holding the marker character stays plain`() {
        val body = """<w:p><w:r><w:rPr><w:b/></w:rPr><w:t>5 * 3</w:t></w:r></w:p>""" +
            """<w:p><w:r><w:rPr><w:i/></w:rPr><w:t>a*b</w:t></w:r></w:p>"""
        assertEquals("5 * 3\n\n_a*b_", md(body))
    }

    @Test
    fun `bulleted and numbered lists with nesting and restart per list`() {
        val out = md(
            p("Intro") +
                p("Apples", num(1, 0)) +
                p("Green", num(1, 1)) +
                p("Pears", num(1, 0)) +
                p("Then") +
                p("One", num(2, 0)) +
                p("Sub", num(2, 1)) +
                p("Two", num(2, 0)) +
                p("Sub again", num(2, 1)) +
                p("Styled bullet", style("ListBullet")),
        )
        assertEquals(
            "Intro\n\n- Apples\n  - Green\n- Pears\n\nThen\n\n1. One\n  1. Sub\n2. Two\n  1. Sub again\n- Styled bullet",
            out,
        )
        val paras = MarkdownParser.parse(out).paragraphs
        val items = paras.filter { it.kind == ParaKind.LIST_ITEM }
        assertEquals(listOf("Apples", "Green", "Pears", "One", "Sub", "Two", "Sub again", "Styled bullet"), items.map { it.inlines.joinToString("") { i -> i.text } })
        assertEquals(listOf(0, 1, 0, 0, 1, 0, 1, 0), items.map { it.level })
    }

    @Test
    fun `Word's numbered list styles nest by the digit in their name`() {
        assertEquals("- Top\n  - Under", md(p("Top", style("ListBullet")) + p("Under", style("ListBullet2"))))
    }

    @Test
    fun `numId 0 turns a styled list paragraph back into body text`() {
        assertEquals("Plain", md(p("Plain", style("ListBullet") + """<w:numPr><w:numId w:val="0"/></w:numPr>""")))
    }

    @Test
    fun `tabs, line breaks, hyperlinks and fields keep their text`() {
        val body = "<w:p>" +
            """<w:r><w:t>One</w:t><w:tab/><w:t>two</w:t><w:br/><w:t>three</w:t></w:r>""" +
            """<w:hyperlink><w:r><w:t xml:space="preserve"> link</w:t></w:r></w:hyperlink>""" +
            """<w:r><w:fldChar w:fldCharType="begin"/></w:r><w:r><w:instrText> PAGE </w:instrText></w:r>""" +
            """<w:r><w:fldChar w:fldCharType="separate"/></w:r><w:r><w:t xml:space="preserve"> 7</w:t></w:r>""" +
            """<w:r><w:fldChar w:fldCharType="end"/></w:r>""" +
            "</w:p>"
        assertEquals("One two\nthree link 7", md(body))
    }

    @Test
    fun `deleted, moved-from, hidden and alternate-choice content is dropped`() {
        val body = "<w:p>" +
            """<w:r><w:t xml:space="preserve">Keep </w:t></w:r>""" +
            """<w:del><w:r><w:delText>gone </w:delText></w:r></w:del>""" +
            """<w:ins><w:r><w:t xml:space="preserve">added </w:t></w:r></w:ins>""" +
            """<w:moveFrom><w:r><w:t>moved </w:t></w:r></w:moveFrom>""" +
            """<w:r><w:rPr><w:vanish/></w:rPr><w:t>hidden </w:t></w:r>""" +
            """<w:r><mc:AlternateContent><mc:Choice Requires="wps"><w:t>choice</w:t></mc:Choice>""" +
            """<mc:Fallback><w:t>fallback</w:t></mc:Fallback></mc:AlternateContent></w:r>""" +
            "</w:p>"
        assertEquals("Keep added fallback", md(body))
    }

    @Test
    fun `table cells become paragraphs and empty paragraphs vanish`() {
        val body = p("Before") + p("") +
            "<w:tbl><w:tr><w:tc>${p("Cell A")}</w:tc><w:tc>${p("Cell B")}</w:tc></w:tr></w:tbl>" +
            p("After")
        assertEquals("Before\n\nCell A\n\nCell B\n\nAfter", md(body))
    }

    @Test
    fun `without styles or numbering parts the text still comes through`() {
        // Unknown style: body text. A numPr with no numbering part: still a list item, bulleted.
        assertEquals("Hello\n\n- World", md(p("Hello", style("Heading1")) + p("World", num(1, 0)), withStyles = false))
    }

    @Test
    fun `xml entities decode`() {
        assertEquals("Tom & Jerry <3 \"quotes\"", md(p("Tom &amp; Jerry &lt;3 &quot;quotes&quot;")))
    }

    @Test
    fun `strict OOXML namespace reads the same`() {
        val strict = """<?xml version="1.0"?><w:document xmlns:w="http://purl.oclc.org/ooxml/wordprocessingml/main"><w:body>""" +
            """<w:p><w:r><w:rPr><w:b/></w:rPr><w:t>Strict</w:t></w:r></w:p></w:body></w:document>"""
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(strict.toByteArray())
            zip.closeEntry()
        }
        assertEquals("**Strict**", DocxImport.convert(ByteArrayInputStream(out.toByteArray())).markdown)
    }

    @Test
    fun `the language most text is tagged with is reported`() {
        val body = """<w:p><w:r><w:rPr><w:lang w:val="fr-FR"/></w:rPr><w:t>Bonjour à toutes et à tous</w:t></w:r>""" +
            """<w:r><w:rPr><w:lang w:val="en-US"/></w:rPr><w:t>OK</w:t></w:r></w:p>"""
        assertEquals("fr", convert(body).taggedLanguage)
        assertEquals("only run tags count, not document defaults", null, convert(p("Hi")).taggedLanguage)
    }

    @Test
    fun `not a zip, or a zip without a document, is a DocxException`() {
        for (bytes in listOf("plain text, not a zip".toByteArray(), ByteArray(0))) {
            try {
                DocxImport.convert(ByteArrayInputStream(bytes))
                fail("must throw")
            } catch (_: DocxException) {
            }
        }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("content.xml"))
            zip.write("<x/>".toByteArray())
            zip.closeEntry()
        }
        try {
            DocxImport.convert(ByteArrayInputStream(out.toByteArray()))
            fail("an .odt-like zip must throw")
        } catch (e: DocxException) {
            assertTrue(e.message!!.contains("document.xml"))
        }
    }

    @Test
    fun `a doctype with an external entity is refused, never resolved`() {
        val evil = """<?xml version="1.0"?><!DOCTYPE w:document [<!ENTITY x SYSTEM "file:///etc/passwd">]>""" +
            """<w:document $ns><w:body><w:p><w:r><w:t>&x;safe</w:t></w:r></w:p></w:body></w:document>"""
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(evil.toByteArray())
            zip.closeEntry()
        }
        val result = runCatching { DocxImport.convert(ByteArrayInputStream(out.toByteArray())).markdown }
        // Either refused outright (JVM) or read with the entity empty (parsers
        // without the feature): never the file's contents.
        result.getOrNull()?.let { assertTrue(!it.contains("root:")) }
    }
}
