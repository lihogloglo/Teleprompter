package dev.metzook.teleprompter.vault

/**
 * Markdown → prompter model (SPEC §4.2). Pure Kotlin on purpose: this is the
 * first half of M3's ScriptModel (spoken tokens vs. display text), so it must
 * stay free of Android dependencies and fully unit-testable.
 *
 * Hand-written and line-based rather than a CommonMark library: the Obsidian
 * syntax we need (wikilinks, %%comments%%, ==highlight==, callouts, dimmed
 * stage directions) is outside CommonMark anyway, and the block structure a
 * script uses (headings, lists, quotes, fences, tables, footnotes) is all
 * decidable from line prefixes. SPEC §4.2 lists the supported subset.
 */

data class ScriptOverrides(
    val wpm: Int? = null,
    val fontScale: Float? = null,
    val mirror: Boolean? = null,
    val lang: String? = null,
)

enum class ParaKind {
    BODY,
    HEADING,
    RULE,

    /** A list item; [Paragraph.level] = nesting depth, [Paragraph.marker] = bullet/number. */
    LIST_ITEM,

    /** A blockquote or callout body paragraph (spoken). */
    QUOTE,

    /** An Obsidian callout header (`> [!note] Title`): a label, never spoken. */
    CALLOUT,
}

/** Paragraph kinds whose non-stage text is read aloud. */
val SPOKEN_KINDS = setOf(ParaKind.BODY, ParaKind.LIST_ITEM, ParaKind.QUOTE)

data class Inline(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val highlight: Boolean = false,
    /** Stage direction ([bracketed], %%comment%%, (pause), CUT TO:): rendered dimmed, never spoken. */
    val stage: Boolean = false,
)

data class Paragraph(
    val kind: ParaKind,
    val level: Int = 0,
    val inlines: List<Inline> = emptyList(),
    /** Shown before the text, never spoken: "•", "2.", "☐"/"☑" (list items, list lines in quotes). */
    val marker: String? = null,
    /** First item of a list (CommonMark: a new list, or a change of bullet type). */
    val startsList: Boolean = false,
)

data class ParsedScript(
    val paragraphs: List<Paragraph>,
    val spokenWordCount: Int,
    val overrides: ScriptOverrides,
)

object MarkdownParser {

    private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
    private val RULE = Regex("^([-*_])(?:\\s*\\1){2,}$")
    private val LIST_ITEM = Regex("^([-*+]|(\\d{1,9})[.)])\\s+(\\S.*)$")
    private val TASK = Regex("^\\[([ xX])\\]\\s+(.*)$")
    private val CALLOUT = Regex("^\\[!([^\\]]+)\\][+-]?\\s*(.*)$")
    private val FOOTNOTE_DEF = Regex("^\\[\\^[^\\]]+\\]:")
    private val TABLE_DELIM = Regex("^\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?$")

    /**
     * Headings that open a research/scaffolding section, dropped with
     * everything under them until a heading of the same or a higher level.
     * Idea and English list from open-prompter (MIT, Leland Dutcher),
     * https://github.com/lelanddutcher/open-prompter @ 45778ea, `OpenPrompter/Parsing/
     * StrippingRules.swift` (`droppedSectionHeading`) and `MarkdownCleaner.swift`;
     * French added. Whole heading text only, so "Notes on the launch" stays.
     */
    private val DROPPED_SECTION = Regex(
        "(?iu)^(?:sources?|references?|r[ée]f[ée]rences?|notes?|footnotes|" +
            "notes de bas de page|bibliography|bibliographie|related|see also|voir aussi|" +
            "further reading|links|liens)\\s*:?$",
    )

    fun parse(raw: String): ParsedScript {
        var lines = raw.replace("\r\n", "\n").replace('\r', '\n').split("\n")
        var overrides = ScriptOverrides()

        if (lines.isNotEmpty() && lines[0].trim() == "---") {
            val end = lines.drop(1).indexOfFirst { it.trim() == "---" }
            if (end >= 0) {
                overrides = parseFrontmatter(lines.subList(1, end + 1))
                lines = lines.drop(end + 2)
            }
        }

        val paragraphs = mutableListOf<Paragraph>()

        // The open paragraph: its source lines, joined at flush.
        val buf = mutableListOf<String>()
        var bufKind = ParaKind.BODY
        var bufLevel = 0
        var bufMarker: String? = null
        var bufStartsList = false

        var fence: String? = null
        var dropLevel = 0 // > 0: inside a dropped section opened by a heading of this level
        var inFootnote = false
        var footnoteBlank = false
        var lastBlank = true
        val listIndents = ArrayList<Int>() // indent of each open list level
        var listType = "" // bullet char or ordered delimiter of the open top-level list

        fun flush() {
            if (buf.isNotEmpty()) {
                val inlines = paragraphInlines(buf)
                if (inlines.isNotEmpty()) {
                    paragraphs += Paragraph(
                        bufKind,
                        level = bufLevel,
                        inlines = inlines,
                        marker = bufMarker,
                        startsList = bufStartsList,
                    )
                }
            }
            buf.clear()
            bufKind = ParaKind.BODY
            bufLevel = 0
            bufMarker = null
            bufStartsList = false
        }

        fun open(kind: ParaKind, level: Int, marker: String?, text: String) {
            flush()
            bufKind = kind
            bufLevel = level
            bufMarker = marker
            buf += text
        }

        fun listDepth(indent: Int, push: Boolean): Int {
            while (listIndents.isNotEmpty() && listIndents[listIndents.size - 1] > indent) {
                listIndents.removeAt(listIndents.size - 1)
            }
            if (push && (listIndents.isEmpty() || listIndents[listIndents.size - 1] < indent)) {
                listIndents += indent
            }
            return (listIndents.size - 1).coerceAtLeast(0)
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i++]
            val trimmed = line.trim()

            // Code fences: everything inside is dropped.
            if (fence != null) {
                if (trimmed.startsWith(fence)) fence = null
                continue
            }
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                flush()
                fence = trimmed.take(3)
                continue
            }

            val heading = HEADING.find(trimmed)
            if (dropLevel > 0) {
                if (heading != null && heading.groupValues[1].length <= dropLevel) dropLevel = 0 else continue
            }

            // Footnote definitions: the line, its lazy continuation, and
            // indented paragraphs after a blank line are all dropped.
            if (inFootnote) {
                if (trimmed.isEmpty()) {
                    footnoteBlank = true
                    continue
                }
                val indented = line.startsWith("    ") || line.startsWith("\t")
                val blockStart = heading != null || RULE.matches(trimmed)
                if (!blockStart && (indented || !footnoteBlank)) continue
                inFootnote = false
            }

            if (trimmed.isEmpty()) {
                flush()
                lastBlank = true
                continue
            }
            val wasBlank = lastBlank
            lastBlank = false

            when {
                FOOTNOTE_DEF.containsMatchIn(trimmed) -> {
                    flush()
                    inFootnote = true
                    footnoteBlank = false
                }

                // Tables are dropped (SPEC §4.2): a pipe-led row, or a header
                // row followed by a |---|---| delimiter row; the table runs
                // until a blank line or a line without a pipe.
                trimmed.startsWith("|") ||
                    (trimmed.contains('|') && lines.getOrNull(i)?.trim()?.let(::isTableDelimiter) == true) -> {
                    flush()
                    listIndents.clear()
                    while (i < lines.size && lines[i].trim().let { it.isNotEmpty() && it.contains('|') }) i++
                }

                RULE.matches(trimmed) -> {
                    flush()
                    listIndents.clear()
                    paragraphs += Paragraph(ParaKind.RULE)
                }

                heading != null -> {
                    flush()
                    listIndents.clear()
                    val level = heading.groupValues[1].length
                    val inlines = parseInlines(heading.groupValues[2])
                    if (DROPPED_SECTION.matches(inlines.joinToString("") { it.text }.trim())) {
                        dropLevel = level
                    } else {
                        paragraphs += Paragraph(ParaKind.HEADING, level = level, inlines = inlines)
                    }
                }

                trimmed.startsWith(">") -> {
                    listIndents.clear()
                    var content = trimmed
                    while (content.startsWith(">")) content = content.drop(1).trimStart()
                    val callout = CALLOUT.find(content)
                    val item = LIST_ITEM.find(content)
                    when {
                        // "> " alone: paragraph break inside the quote.
                        content.isEmpty() -> flush()
                        callout != null -> {
                            flush()
                            val title = callout.groupValues[2].ifBlank {
                                callout.groupValues[1].trim().replaceFirstChar { it.uppercaseChar() }
                            }
                            val inlines = parseInlines(title)
                            if (inlines.isNotEmpty()) paragraphs += Paragraph(ParaKind.CALLOUT, inlines = inlines)
                        }
                        item != null -> {
                            val (marker, text) = listMarker(item)
                            open(ParaKind.QUOTE, 0, marker, text)
                        }
                        bufKind == ParaKind.QUOTE && buf.isNotEmpty() -> buf += content
                        else -> open(ParaKind.QUOTE, 0, null, content)
                    }
                }

                LIST_ITEM.matches(line.trimStart()) -> {
                    val item = LIST_ITEM.find(line.trimStart())!!
                    val number = item.groupValues[2]
                    // CommonMark: only an ordered list starting at 1 may
                    // interrupt a paragraph ("2024. That year…" is text).
                    if (buf.isNotEmpty() && bufKind == ParaKind.BODY && number.isNotEmpty() && number != "1") {
                        buf += trimmed
                    } else {
                        val fresh = listIndents.isEmpty()
                        val depth = listDepth(indentOf(line), push = true)
                        val type = item.groupValues[1].takeLast(1)
                        val (marker, text) = listMarker(item)
                        open(ParaKind.LIST_ITEM, depth, marker, text)
                        if (depth == 0) {
                            bufStartsList = fresh || type != listType
                            listType = type
                        }
                    }
                }

                // Lazy continuation of the open paragraph (body, quote, list item).
                buf.isNotEmpty() -> buf += trimmed

                // An indented paragraph after a blank line inside a list
                // continues the item: same depth, no marker.
                listIndents.isNotEmpty() && wasBlank && indentOf(line) > 0 ->
                    open(ParaKind.LIST_ITEM, listDepth(indentOf(line), push = false), null, trimmed)

                else -> {
                    listIndents.clear()
                    open(ParaKind.BODY, 0, null, trimmed)
                }
            }
        }
        flush()

        val spoken = paragraphs
            .filter { it.kind in SPOKEN_KINDS }
            .sumOf { p -> p.inlines.filterNot { it.stage }.sumOf { countWords(it.text) } }

        return ParsedScript(paragraphs, spoken, overrides)
    }

    private fun isTableDelimiter(line: String): Boolean = line.contains('|') && TABLE_DELIM.matches(line)

    private fun indentOf(line: String): Int {
        var cols = 0
        for (c in line) {
            when (c) {
                ' ' -> cols++
                '\t' -> cols += 4
                else -> return cols
            }
        }
        return cols
    }

    /** Display marker and item text; task boxes replace the bullet. */
    private fun listMarker(item: MatchResult): Pair<String, String> {
        val bullet = item.groupValues[1]
        val text = item.groupValues[3]
        val task = TASK.find(text)
        return when {
            task != null -> (if (task.groupValues[1] == " ") "☐" else "☑") to task.groupValues[2]
            item.groupValues[2].isNotEmpty() -> bullet to text
            else -> "•" to text
        }
    }

    /**
     * Inlines of one paragraph. Source lines that are only a stage direction
     * ("WIDE SHOT", "Cut to: the desk", "(laughs, then serious)") are dimmed
     * as a whole; they are classified per line so a cue line can't swallow
     * the soft-wrapped text after it.
     */
    private fun paragraphInlines(lines: List<String>): List<Inline> {
        val out = mutableListOf<Inline>()
        val group = mutableListOf<String>()
        fun emit(inlines: List<Inline>) {
            if (inlines.isEmpty()) return
            if (out.isNotEmpty()) out += Inline(" ")
            out += inlines
        }
        fun emitGroup() {
            if (group.isNotEmpty()) emit(parseInlines(group.joinToString(" ")))
            group.clear()
        }
        for (l in lines) {
            val inlines = parseInlines(l)
            if (StageDirections.isCueLine(inlines.joinToString("") { it.text })) {
                emitGroup()
                emit(inlines.map { if (it.stage) it else it.copy(stage = true, italic = true) })
            } else {
                group += l
            }
        }
        emitGroup()
        return out
    }

    private fun parseFrontmatter(lines: List<String>): ScriptOverrides {
        var overrides = ScriptOverrides()
        for (line in lines) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val key = line.take(idx).trim().lowercase()
            val value = line.drop(idx + 1).trim().removeSurrounding("\"")
            overrides = when (key) {
                "wpm" -> overrides.copy(wpm = value.toIntOrNull())
                "font-scale", "fontscale" -> overrides.copy(fontScale = value.toFloatOrNull())
                "mirror" -> overrides.copy(mirror = value.lowercase().toBooleanStrictOrNull())
                "lang" -> overrides.copy(lang = value.ifBlank { null })
                else -> overrides
            }
        }
        return overrides
    }

    /**
     * Inline tokens, earliest-match-wins; ties broken by list order. Links keep
     * their visible text, embeds and footnote markers vanish, comments and
     * [brackets] become stage directions, style markers map to spans.
     */
    private val tokens: List<Pair<Regex, (MatchResult) -> Inline?>> = listOf(
        Regex("%%(.*?)%%") to { m -> stage(m.groupValues[1]) },
        Regex("!\\[\\[[^\\]]*\\]\\]") to { _ -> null },
        Regex("!\\[[^\\]]*\\]\\([^)]*\\)") to { _ -> null },
        Regex("\\[\\[([^\\]|]*)\\|([^\\]]*)\\]\\]") to { m -> plain(m.groupValues[2]) },
        Regex("\\[\\[([^\\]]*)\\]\\]") to { m -> plain(m.groupValues[1]) },
        Regex("\\[([^\\]]*)\\]\\(([^)]*)\\)") to { m -> plain(m.groupValues[1]) },
        Regex("\\[\\^[^\\]\\s]+\\]") to { _ -> null },
        Regex("\\[([^\\]]*)\\]") to { m -> stage(m.groupValues[1]) },
        Regex("==([^=]+)==") to { m -> Inline(m.groupValues[1], highlight = true) },
        Regex("\\*\\*([^*]+)\\*\\*") to { m -> Inline(m.groupValues[1], bold = true) },
        Regex("\\*([^*]+)\\*") to { m -> Inline(m.groupValues[1], italic = true) },
        Regex("_([^_]+)_") to { m -> Inline(m.groupValues[1], italic = true) },
        Regex("`([^`]+)`") to { m -> plain(m.groupValues[1]) },
    )

    private fun plain(text: String): Inline? = text.takeIf { it.isNotEmpty() }?.let { Inline(it) }

    private fun stage(text: String): Inline? =
        text.trim().takeIf { it.isNotEmpty() }?.let { Inline(it, italic = true, stage = true) }

    fun parseInlines(text: String): List<Inline> {
        val out = mutableListOf<Inline>()
        var pos = 0
        while (pos < text.length) {
            var best: MatchResult? = null
            var bestHandler: ((MatchResult) -> Inline?)? = null
            for ((re, handler) in tokens) {
                val m = re.find(text, pos) ?: continue
                if (best == null || m.range.first < best.range.first) {
                    best = m
                    bestHandler = handler
                }
            }
            if (best == null) {
                addText(out, text.substring(pos))
                break
            }
            if (best.range.first > pos) addText(out, text.substring(pos, best.range.first))
            bestHandler!!(best)?.let { if (it.text.isNotEmpty()) out += it }
            pos = best.range.last + 1
        }
        return out.flatMap(::splitCues)
    }

    /** Splits (pause)-style and CUT TO:-style cues out of a spoken inline as stage spans. */
    private fun splitCues(inline: Inline): List<Inline> {
        if (inline.stage) return listOf(inline)
        val spans = StageDirections.spans(inline.text)
        if (spans.isEmpty()) return listOf(inline)
        val out = ArrayList<Inline>()
        var pos = 0
        for (r in spans) {
            if (r.first > pos) out += inline.copy(text = inline.text.substring(pos, r.first))
            out += inline.copy(text = inline.text.substring(r.first, r.last + 1), italic = true, stage = true)
            pos = r.last + 1
        }
        if (pos < inline.text.length) out += inline.copy(text = inline.text.substring(pos))
        return out
    }

    private fun addText(out: MutableList<Inline>, text: String) {
        if (text.isNotEmpty()) out += Inline(text)
    }

    fun countWords(text: String): Int = text.split(Regex("\\s+")).count { it.isNotBlank() }
}
