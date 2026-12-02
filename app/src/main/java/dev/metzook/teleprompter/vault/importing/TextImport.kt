package dev.metzook.teleprompter.vault.importing

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Plain text and Markdown coming in from the clipboard, a share or a file,
 * cleaned into the script Markdown that ScriptStore keeps. Pure Kotlin
 * (docs/import-research.md); the Android side only reads bytes and strings.
 */
object TextImport {

    /**
     * Bytes of a .txt/.md file as text: a BOM decides UTF-8/UTF-16, otherwise
     * strict UTF-8, otherwise Windows-1252 (old Notepad files in French or
     * English are almost always that, and it never fails to decode).
     */
    fun decode(bytes: ByteArray): String {
        fun startsWith(vararg b: Int) = bytes.size >= b.size && b.indices.all { bytes[it] == b[it].toByte() }
        return when {
            startsWith(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            startsWith(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            startsWith(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            else -> try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
            } catch (_: CharacterCodingException) {
                String(bytes, Charset.forName("windows-1252"))
            }
        }
    }

    private val BULLET_LINE = Regex("^(\\s*)[•●○◦▪▫■□‣⁃]\\s+")
    private val CONTROL = Regex("[\\u0000-\\u0008\\u000E-\\u001F\\u007F\\u200B\\u200C\\u200D\\u2060\\uFEFF]")
    private val MD_ESCAPE = Regex("\\\\([!-/:-@\\[-`{-~])")

    /**
     * Line endings to \n, stray control and zero-width characters out, trailing
     * spaces off, at most one blank line in a row, no blank edges. Bullet
     * glyphs that word processors put in plain-text exports ("•", "●")
     * become Markdown "- " items so they render as a list. Dashes stay: a
     * leading "—" is French dialogue, not a bullet.
     *
     * [unescape] drops CommonMark backslash escapes (`\*`, `\#`), for Markdown
     * exported by other apps: the script parser has no escapes, so the
     * backslashes would show on screen.
     */
    fun normalize(text: String, unescape: Boolean = false): String {
        val unified = text
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace('\u000B', '\n') // Word's manual line break in text exports
            .replace('\u000C', '\n') // form feed: page break
            .replace(' ', '\n')
            .replace(' ', '\n')
            .replace('\t', ' ')
            .replace(CONTROL, "")
        val out = StringBuilder()
        var blank = 0
        for (raw in unified.split('\n')) {
            var line = raw.trimEnd()
            if (unescape) line = MD_ESCAPE.replace(line, "$1")
            line = BULLET_LINE.replace(line) { m -> "${m.groupValues[1]}- " }
            if (line.isBlank()) {
                blank++
                continue
            }
            if (out.isNotEmpty()) out.append(if (blank > 0) "\n\n" else "\n")
            blank = 0
            out.append(line)
        }
        return out.toString()
    }

    private val FRONTMATTER_FENCE = Regex("^---\\s*$")
    private val HEADING = Regex("^#{1,6}\\s+")
    private val LIST_OR_QUOTE = Regex("^(?:>\\s*)*(?:[-*+]\\s+|\\d{1,9}[.)]\\s+)?(?:\\[[ xX]\\]\\s+)?")
    private val LINK = Regex("\\[([^\\]]*)\\]\\([^)]*\\)")
    private val WIKILINK = Regex("\\[\\[(?:[^\\]|]*\\|)?([^\\]]*)\\]\\]")
    private val STYLE_MARKS = Regex("\\*\\*|==|[*_`~]")

    /**
     * A title from the script's first line with text: the heading or the
     * line's words, without Markdown marks, cut at a word boundary to fit
     * [maxLength]. Frontmatter is skipped. Null when there is no text.
     */
    fun deriveTitle(markdown: String, maxLength: Int = 50): String? {
        val lines = markdown.lines()
        var start = 0
        if (lines.firstOrNull()?.let { FRONTMATTER_FENCE.matches(it.trim()) } == true) {
            val end = lines.drop(1).indexOfFirst { FRONTMATTER_FENCE.matches(it.trim()) }
            if (end >= 0) start = end + 2
        }
        for (line in lines.drop(start)) {
            val text = cleanTitle(stripLineMarks(line.trim()), maxLength)
            if (text != null) return text
        }
        return null
    }

    /**
     * [raw] (a share subject, a file name, a first line) as a title: one line,
     * single spaces, at most [maxLength] characters cut at a word boundary.
     */
    fun cleanTitle(raw: String?, maxLength: Int = 50): String? {
        val one = raw?.replace(CONTROL, "")?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        if (one.isEmpty() || one.none { it.isLetterOrDigit() }) return null
        if (one.length <= maxLength) return one
        val cut = one.take(maxLength + 1)
        val space = cut.lastIndexOf(' ')
        val words = if (space >= maxLength / 2) cut.take(space) else one.take(maxLength)
        return words.trimEnd(' ', ',', ';', ':', '-', '–', '—')
    }

    private fun stripLineMarks(line: String): String {
        var s = HEADING.replace(line, "")
        s = LIST_OR_QUOTE.replace(s, "")
        s = WIKILINK.replace(s) { it.groupValues[1] }
        s = LINK.replace(s) { it.groupValues[1] }
        s = STYLE_MARKS.replace(s, "")
        return s.trim()
    }
}
