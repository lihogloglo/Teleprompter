package dev.metzook.teleprompter.vault.importing

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/** A .docx that can't be read: not a zip, no document part, broken XML, too big. */
class DocxException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Word (.docx) to script Markdown, with no library: a .docx is a zip, the text
 * is in `word/document.xml`, heading and list meaning in `word/styles.xml` and
 * `word/numbering.xml`. Read with SAX (javax.xml.parsers), which both the JVM
 * and Android ship.
 *
 * Kept: paragraphs, headings (styles named "heading 1".."heading 6" and
 * "Title", or an outline level; the style *name* is used because localized
 * Word writes ids like "Titre1"), bulleted and numbered list items with
 * nesting, bold and italic runs, line breaks, tables as one paragraph per cell.
 * Dropped: deleted and moved-from revisions, hidden text, field instructions,
 * images, footnote bodies, comments.
 *
 * Element rules follow mammoth (BSD-2-Clause, Copyright (c) 2013 Michael
 * Williamson), https://github.com/mwilliamson/mammoth.js @ 5171a90,
 * `lib/docx/body-reader.js` and `lib/docx/numbering-xml.js`: which elements
 * carry text, which to ignore (`w:del`, `w:moveFrom`), reading
 * `mc:AlternateContent` through its `mc:Fallback`, boolean properties
 * (`w:val` "false"/"0" means off), list levels from `w:numPr` or from the
 * paragraph style, "bullet" numFmt meaning unordered. Written fresh in Kotlin
 * for SAX; no code was copied.
 */
object DocxImport {

    class Result(
        val markdown: String,
        /**
         * The language most of the text is tagged with in Word (`w:lang` on
         * runs), as a primary subtag ("fr"); null when runs carry none.
         */
        val taggedLanguage: String?,
    )

    /** Uncompressed cap per part: a script is kilobytes, this stops zip bombs. */
    private const val MAX_PART_BYTES = 40L * 1024 * 1024

    fun convert(input: InputStream): Result {
        val parts = readParts(input)
        val document = parts["word/document.xml"]
            ?: parts.entries.firstOrNull { it.key.matches(Regex("word/document\\d*\\.xml")) }?.value
            ?: throw DocxException("No word/document.xml: not a Word document")
        val styles = parts["word/styles.xml"]?.let { Styles.read(it) } ?: Styles.EMPTY
        val numbering = parts["word/numbering.xml"]?.let { Numbering.read(it) } ?: Numbering.EMPTY
        val body = BodyHandler(styles, numbering)
        parseXml(document, body)
        return Result(TextImport.normalize(body.markdown()), body.majorityLanguage())
    }

    private fun readParts(input: InputStream): Map<String, ByteArray> {
        val wanted = setOf("word/styles.xml", "word/numbering.xml")
        val out = HashMap<String, ByteArray>()
        var sawEntry = false
        try {
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    sawEntry = true
                    val name = entry.name.trimStart('/')
                    if (name in wanted || name.matches(Regex("word/document\\d*\\.xml"))) {
                        out[name] = readCapped(zip, name)
                    }
                }
            }
        } catch (e: DocxException) {
            throw e
        } catch (e: Exception) {
            throw DocxException("Not a readable .docx: ${e.message}", e)
        }
        if (!sawEntry) throw DocxException("Not a .docx (no zip entries)")
        return out
    }

    private fun readCapped(input: InputStream, name: String): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > MAX_PART_BYTES) throw DocxException("$name is too large")
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun parseXml(bytes: ByteArray, handler: DefaultHandler) {
        try {
            val factory = SAXParserFactory.newInstance()
            factory.isNamespaceAware = true
            // No DTDs, no external entities (XXE). Not every parser knows every
            // feature (Android's Expat-based one doesn't), hence runCatching;
            // the entity resolver below covers those.
            runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            val reader = factory.newSAXParser().xmlReader
            reader.contentHandler = handler
            reader.setEntityResolver { _, _ -> InputSource(StringReader("")) }
            reader.parse(InputSource(ByteArrayInputStream(bytes)))
        } catch (e: DocxException) {
            throw e
        } catch (e: Exception) {
            throw DocxException("Broken XML in the .docx: ${e.message}", e)
        }
    }

    // --- XML helpers -------------------------------------------------------

    private const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val W_STRICT = "http://purl.oclc.org/ooxml/wordprocessingml/main"
    private const val MC = "http://schemas.openxmlformats.org/markup-compatibility/2006"

    private fun isW(uri: String?) = uri == W || uri == W_STRICT

    private fun Attributes.w(name: String): String? =
        getValue(W, name) ?: getValue(W_STRICT, name) ?: getValue("w:$name")

    /** A toggle property (`<w:b/>`, `<w:b w:val="0"/>`): on unless "false"/"0"/"off". */
    private fun Attributes.on(): Boolean = w("val")?.lowercase() !in setOf("false", "0", "off", "none")

    // --- styles.xml --------------------------------------------------------

    private class Style(
        val name: String?,
        val basedOn: String?,
        val outlineLevel: Int?,
        val numId: String?,
        val numLevel: Int?,
        val bold: Boolean?,
        val italic: Boolean?,
    )

    private class Styles(private val byId: Map<String, Style>) {

        private fun chain(id: String?): Sequence<Style> = sequence {
            var current = id
            val seen = HashSet<String>()
            while (current != null && seen.add(current) && seen.size <= 10) {
                val s = byId[current] ?: break
                yield(s)
                current = s.basedOn
            }
        }

        /** 1..6 for heading styles (by name or outline level), else null. */
        fun headingLevel(styleId: String?): Int? {
            for (s in chain(styleId)) {
                val name = s.name?.trim()?.lowercase()
                if (name == "title") return 1
                HEADING_NAME.matchEntire(name.orEmpty())?.let { return it.groupValues[1].toInt().coerceIn(1, 6) }
                s.outlineLevel?.let { if (it in 0..5) return it + 1 }
            }
            return null
        }

        /**
         * A list style's numbering. Word's "List Bullet 2"/"List Number 3"
         * point at their own level-0 list that is just indented further; the
         * digit in the name gives the nesting the reader sees.
         */
        fun numbering(styleId: String?): Pair<String, Int>? {
            for (s in chain(styleId)) {
                if (s.numId != null) {
                    val byName = LIST_NAME.matchEntire(s.name?.trim()?.lowercase().orEmpty())
                        ?.groupValues?.get(1)?.toInt()?.minus(1)
                    return s.numId to (s.numLevel ?: byName ?: 0)
                }
            }
            return null
        }

        fun bold(styleId: String?): Boolean = chain(styleId).firstNotNullOfOrNull { it.bold } ?: false

        fun italic(styleId: String?): Boolean = chain(styleId).firstNotNullOfOrNull { it.italic } ?: false

        companion object {
            val EMPTY = Styles(emptyMap())
            private val HEADING_NAME = Regex("heading\\s*([1-9])")
            private val LIST_NAME = Regex("list(?: bullet| number)?\\s+([2-9])")

            fun read(bytes: ByteArray): Styles {
                val out = HashMap<String, Style>()
                parseXml(bytes, object : DefaultHandler() {
                    var id: String? = null
                    var name: String? = null
                    var basedOn: String? = null
                    var outline: Int? = null
                    var numId: String? = null
                    var numLevel: Int? = null
                    var bold: Boolean? = null
                    var italic: Boolean? = null
                    var inPPr = false

                    override fun startElement(uri: String?, localName: String, qName: String?, a: Attributes) {
                        if (!isW(uri)) return
                        when (localName) {
                            "style" -> {
                                id = a.w("styleId")
                                name = null; basedOn = null; outline = null
                                numId = null; numLevel = null; bold = null; italic = null
                            }
                            "name" -> if (id != null) name = a.w("val")
                            "basedOn" -> if (id != null) basedOn = a.w("val")
                            "pPr" -> inPPr = true
                            "outlineLvl" -> if (id != null) outline = a.w("val")?.toIntOrNull()
                            "numId" -> if (id != null && inPPr) numId = a.w("val")
                            "ilvl" -> if (id != null && inPPr) numLevel = a.w("val")?.toIntOrNull()
                            "b" -> if (id != null && !inPPr) bold = a.on()
                            "i" -> if (id != null && !inPPr) italic = a.on()
                        }
                    }

                    override fun endElement(uri: String?, localName: String, qName: String?) {
                        if (!isW(uri)) return
                        when (localName) {
                            "pPr" -> inPPr = false
                            "style" -> {
                                id?.let {
                                    out[it] = Style(
                                        name, basedOn, outline,
                                        numId?.takeIf { n -> n != "0" }, numLevel, bold, italic,
                                    )
                                }
                                id = null
                            }
                        }
                    }
                })
                return Styles(out)
            }
        }
    }

    // --- numbering.xml -----------------------------------------------------

    private class Numbering(
        private val abstractOf: Map<String, String>,
        /** abstractNumId → level → ordered? */
        private val ordered: Map<String, Map<Int, Boolean>>,
    ) {
        fun isOrdered(numId: String, level: Int): Boolean {
            val levels = ordered[abstractOf[numId]] ?: return false
            return levels[level] ?: levels[0] ?: false
        }

        companion object {
            val EMPTY = Numbering(emptyMap(), emptyMap())

            fun read(bytes: ByteArray): Numbering {
                val abstractOf = HashMap<String, String>()
                val ordered = HashMap<String, MutableMap<Int, Boolean>>()
                parseXml(bytes, object : DefaultHandler() {
                    var abstractId: String? = null
                    var level: Int? = null
                    var numId: String? = null

                    override fun startElement(uri: String?, localName: String, qName: String?, a: Attributes) {
                        if (!isW(uri)) return
                        when (localName) {
                            "abstractNum" -> abstractId = a.w("abstractNumId")
                            "lvl" -> level = a.w("ilvl")?.toIntOrNull() ?: 0
                            "numFmt" -> {
                                val abs = abstractId ?: return
                                val fmt = a.w("val")
                                ordered.getOrPut(abs) { HashMap() }[level ?: 0] = fmt != "bullet" && fmt != "none"
                            }
                            "num" -> numId = a.w("numId")
                            "abstractNumId" -> numId?.let { n -> a.w("val")?.let { abstractOf[n] = it } }
                        }
                    }

                    override fun endElement(uri: String?, localName: String, qName: String?) {
                        if (!isW(uri)) return
                        when (localName) {
                            "abstractNum" -> abstractId = null
                            "lvl" -> level = null
                            "num" -> numId = null
                        }
                    }
                })
                return Numbering(abstractOf, ordered)
            }
        }
    }

    // --- document.xml ------------------------------------------------------

    private class Run(val text: String, val bold: Boolean, val italic: Boolean)

    private class Para {
        var styleId: String? = null
        var outlineLevel: Int? = null
        var numId: String? = null
        var numLevel: Int? = null
        val runs = ArrayList<Run>()
    }

    private class Block(val text: String, val listItem: Boolean)

    private class BodyHandler(private val styles: Styles, private val numbering: Numbering) : DefaultHandler() {
        private val blocks = ArrayList<Block>()
        private val paras = ArrayDeque<Para>()
        private val counters = HashMap<String, IntArray>() // numId → item count per level
        private val langChars = HashMap<String, Int>()

        /** > 0 while inside an ignored subtree (deleted text, mc:Choice…). */
        private var skip = 0
        private var inPPr = false
        private var inRun = false
        private var inRPr = false
        private var inText = false
        private val text = StringBuilder()
        private var runStyle: String? = null
        private var bold: Boolean? = null
        private var italic: Boolean? = null
        private var hidden = false
        private var lang: String? = null

        override fun startElement(uri: String?, localName: String, qName: String?, a: Attributes) {
            if (skip > 0) {
                skip++
                return
            }
            if (uri == MC && localName == "Choice") {
                skip = 1
                return
            }
            if (!isW(uri)) return
            when (localName) {
                "del", "moveFrom", "instrText", "delText", "delInstrText", "footnoteReference",
                "endnoteReference", "commentReference",
                -> skip = 1
                "p" -> paras.addLast(Para())
                "pPr" -> inPPr = true
                "pStyle" -> if (inPPr) paras.lastOrNull()?.styleId = a.w("val")
                "outlineLvl" -> if (inPPr) paras.lastOrNull()?.outlineLevel = a.w("val")?.toIntOrNull()
                "numId" -> if (inPPr) paras.lastOrNull()?.numId = a.w("val")
                "ilvl" -> if (inPPr) paras.lastOrNull()?.numLevel = a.w("val")?.toIntOrNull()
                "r" -> {
                    inRun = true
                    text.setLength(0)
                    runStyle = null; bold = null; italic = null; hidden = false; lang = null
                }
                "rPr" -> if (inRun) inRPr = true
                "rStyle" -> if (inRPr) runStyle = a.w("val")
                "b" -> if (inRPr) bold = a.on()
                "i" -> if (inRPr) italic = a.on()
                "vanish" -> if (inRPr) hidden = a.on()
                "lang" -> if (inRPr) lang = a.w("val")
                "t" -> if (inRun) inText = true
                "tab", "ptab" -> if (inRun) text.append(' ')
                "br", "cr" -> if (inRun) text.append('\n')
                "noBreakHyphen" -> if (inRun) text.append('-')
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (skip == 0 && inText) text.appendRange(ch, start, start + length)
        }

        override fun endElement(uri: String?, localName: String, qName: String?) {
            if (skip > 0) {
                skip--
                return
            }
            if (!isW(uri)) return
            when (localName) {
                "pPr" -> inPPr = false
                "rPr" -> inRPr = false
                "t" -> inText = false
                "r" -> {
                    inRun = false
                    if (!hidden && text.isNotEmpty()) {
                        val s = text.toString()
                        paras.lastOrNull()?.runs?.add(
                            Run(s, bold ?: styles.bold(runStyle), italic ?: styles.italic(runStyle)),
                        )
                        lang?.lowercase()?.substringBefore('-')?.takeIf { it.isNotBlank() }?.let {
                            langChars[it] = (langChars[it] ?: 0) + s.count(Char::isLetter)
                        }
                    }
                    text.setLength(0)
                }
                "p" -> paras.removeLastOrNull()?.let(::emit)
            }
        }

        fun majorityLanguage(): String? = langChars.filterValues { it > 0 }.maxByOrNull { it.value }?.key

        private fun emit(p: Para) {
            val heading = p.outlineLevel?.takeIf { it in 0..5 }?.plus(1) ?: styles.headingLevel(p.styleId)
            val list = when {
                p.numId == "0" -> null // numbering explicitly removed
                p.numId != null -> p.numId!! to (p.numLevel ?: 0)
                else -> styles.numbering(p.styleId)
            }
            if (heading != null) {
                val plain = p.runs.joinToString("") { it.text }.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
                if (plain.isNotEmpty()) blocks += Block("#".repeat(heading) + " " + plain, listItem = false)
                return
            }
            val styled = inlineMarkdown(p.runs)
            if (styled.isBlank()) return
            if (list != null) {
                val (numId, rawLevel) = list
                val level = rawLevel.coerceIn(0, 8)
                val counts = counters.getOrPut(numId) { IntArray(9) }
                counts[level]++
                for (deeper in level + 1 until counts.size) counts[deeper] = 0
                val marker = if (numbering.isOrdered(numId, level)) "${counts[level]}." else "-"
                val indent = "  ".repeat(level)
                // Continuation lines (line breaks inside the item) line up under its text.
                val lines = styled.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
                val item = lines.mapIndexed { i, l -> if (i == 0) "$indent$marker $l" else "$indent  $l" }
                blocks += Block(item.joinToString("\n"), listItem = true)
            } else {
                blocks += Block(styled.split('\n').joinToString("\n") { it.trim() }.trim(), listItem = false)
            }
        }

        fun markdown(): String = buildString {
            blocks.forEachIndexed { i, b ->
                if (i > 0) append(if (b.listItem && blocks[i - 1].listItem) "\n" else "\n\n")
                append(b.text)
            }
        }
    }

    /**
     * Runs as Markdown: neighbours with the same style merge, then bold wraps
     * in `**`, italic in `*` (or `_`). The script parser has no escapes and no
     * bold-italic, so a span whose text holds the marker character stays plain,
     * and bold wins over italic. Spaces stay outside the markers.
     */
    private fun inlineMarkdown(runs: List<Run>): String {
        val merged = ArrayList<Run>()
        for (r in runs) {
            val last = merged.lastOrNull()
            if (last != null && last.bold == r.bold && last.italic == r.italic) {
                merged[merged.size - 1] = Run(last.text + r.text, r.bold, r.italic)
            } else {
                merged += r
            }
        }
        return buildString {
            for (r in merged) {
                val core = r.text.trim()
                if (core.isEmpty() || core.contains('\n') || (!r.bold && !r.italic)) {
                    append(r.text)
                    continue
                }
                val mark = when {
                    r.bold && '*' !in core -> "**"
                    r.italic && '*' !in core -> "*"
                    r.italic && '_' !in core -> "_"
                    else -> ""
                }
                append(r.text.takeWhile { it.isWhitespace() })
                append(mark).append(core).append(mark)
                append(r.text.takeLastWhile { it.isWhitespace() })
            }
        }
    }
}
