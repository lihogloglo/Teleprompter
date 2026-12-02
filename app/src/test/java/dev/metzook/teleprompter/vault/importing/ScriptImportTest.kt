package dev.metzook.teleprompter.vault.importing

import dev.metzook.teleprompter.follow.LangDetect
import dev.metzook.teleprompter.follow.MatchLang
import dev.metzook.teleprompter.vault.MarkdownParser
import dev.metzook.teleprompter.vault.ParaKind
import dev.metzook.teleprompter.vault.toDisplaySegments
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptImportTest {

    @Test
    fun `pasted text is titled from its first line and kept whole`() {
        val s = ScriptImport.fromText("Welcome everyone\r\nToday we launch.\r\n")
        assertEquals("Welcome everyone", s.title)
        assertEquals("Welcome everyone\nToday we launch.", s.body)
    }

    @Test
    fun `a share subject wins over the first line`() {
        assertEquals("Board meeting", ScriptImport.fromText("Hi all", title = " Board  meeting ").title)
        assertEquals("Hi all", ScriptImport.fromText("Hi all", title = "  ").title)
    }

    @Test
    fun `a Markdown heading gives the title`() {
        assertEquals("Opening", ScriptImport.fromText("# Opening\n\nGood evening.").title)
    }

    @Test(expected = EmptyImportException::class)
    fun `blank text is refused`() {
        ScriptImport.fromText(" \n​\n ")
    }

    @Test
    fun `a text file is decoded and titled from its name`() {
        val s = ScriptImport.fromTextFile("# Plan\n\nBonjour à tous".toByteArray(Charsets.UTF_16LE).let {
            byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + it
        }, title = "Mon discours")
        assertEquals("Mon discours", s.title)
        assertEquals("# Plan\n\nBonjour à tous", s.body)
    }

    @Test
    fun `imported text parses and detects its language like a typed script`() {
        val s = ScriptImport.fromText(
            "Intro\n\n• Nous sommes très heureux de vous voir ce soir.\n• Merci pour votre présence.",
        )
        val parsed = MarkdownParser.parse(s.body)
        assertEquals(2, parsed.paragraphs.count { it.kind == ParaKind.LIST_ITEM })
        val spoken = parsed.toDisplaySegments().filter { it.spoken }.joinToString(" ") { it.text }
        assertEquals(MatchLang.FR, LangDetect.detect(spoken))
        assertTrue("no frontmatter added to pasted text", !s.body.startsWith("---"))
    }

    private fun docx(vararg runs: Pair<String, String?>): ByteArray {
        val ns = """xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main""""
        val body = runs.joinToString("") { (text, lang) ->
            val rPr = lang?.let { """<w:rPr><w:lang w:val="$it"/></w:rPr>""" }.orEmpty()
            """<w:p><w:r>$rPr<w:t>$text</w:t></w:r></w:p>"""
        }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write("""<w:document $ns><w:body>$body</w:body></w:document>""".toByteArray())
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    @Test
    fun `Word's language tag is written only when the words can't tell`() {
        // "Demain matin, neuf heures": no stopwords, detection can't decide.
        val short = ScriptImport.fromDocx(ByteArrayInputStream(docx("Demain matin, neuf heures" to "fr-FR")), "Rappel")
        assertEquals("---\nlang: fr\n---\n\nDemain matin, neuf heures", short.body)
        assertEquals("fr", MarkdownParser.parse(short.body).overrides.lang)
        assertEquals("Rappel", short.title)

        // Clearly English words: detection decides, no frontmatter even if tagged French.
        val clear = ScriptImport.fromDocx(
            ByteArrayInputStream(docx("Thank you all for being here with us tonight" to "fr-FR")),
            null,
        )
        assertEquals("Thank you all for being here with us tonight", clear.body)
        assertEquals("Thank you all for being here with us tonight", clear.title)

        // No tag: nothing to add.
        val untagged = ScriptImport.fromDocx(ByteArrayInputStream(docx("Demain matin, neuf heures" to null)), "x")
        assertEquals("Demain matin, neuf heures", untagged.body)
    }

    @Test(expected = EmptyImportException::class)
    fun `an empty document is refused`() {
        ScriptImport.fromDocx(ByteArrayInputStream(docx()), "Empty")
    }
}
