package dev.metzook.teleprompter.vault.importing

import dev.metzook.teleprompter.follow.LangDetect
import dev.metzook.teleprompter.vault.MarkdownParser
import dev.metzook.teleprompter.vault.toDisplaySegments
import java.io.InputStream

/** A script ready for ScriptStore: its title (the file name) and Markdown body. */
data class ImportedScript(val title: String, val body: String)

/** Nothing to import: the text or document holds no words. */
class EmptyImportException : Exception("No text to import")

/**
 * Entry points for every import route (paste, share, file). Each one produces
 * the same Markdown a script written in the app has, so it renders, indexes
 * and picks its speech model like any other.
 *
 * Language: the prompter picks the model from frontmatter `lang:`, else from
 * the script's spoken words (LangDetect), else the default model. Imports keep
 * the words as words (headings stay headings, nothing becomes a stage
 * direction), so detection sees what a typed script would give it. Only when
 * the words don't settle it and the source says what language it is in (Word
 * tags runs with `w:lang`) does the import write `lang:` into frontmatter.
 */
object ScriptImport {

    private const val FALLBACK_TITLE = "Script"

    /** Pasted or shared text. [title] (a share subject) wins over the first line. */
    fun fromText(text: String, title: String? = null): ImportedScript =
        build(TextImport.normalize(text), title, language = null)

    /**
     * A .txt or .md file's bytes. [title] is usually the file name without its
     * extension. [unescape] for Markdown exported by another app (Google Docs).
     */
    fun fromTextFile(bytes: ByteArray, title: String?, unescape: Boolean = false): ImportedScript =
        build(TextImport.normalize(TextImport.decode(bytes), unescape), title, language = null)

    /** A .docx stream. */
    fun fromDocx(input: InputStream, title: String?): ImportedScript {
        val doc = DocxImport.convert(input)
        return build(doc.markdown, title, doc.taggedLanguage)
    }

    private fun build(body: String, title: String?, language: String?): ImportedScript {
        if (body.none { it.isLetterOrDigit() }) throw EmptyImportException()
        val name = TextImport.cleanTitle(title) ?: TextImport.deriveTitle(body) ?: FALLBACK_TITLE
        return ImportedScript(name, withLanguage(body, language))
    }

    /** [body] with `lang: <language>` frontmatter when its words alone don't tell the language. */
    fun withLanguage(body: String, language: String?): String {
        if (language == null || !language.matches(Regex("[a-z]{2,3}"))) return body
        val parsed = MarkdownParser.parse(body)
        if (parsed.overrides.lang != null) return body
        val spoken = parsed.toDisplaySegments().filter { it.spoken }.joinToString(" ") { it.text }
        if (LangDetect.detect(spoken) != null) return body
        return "---\nlang: $language\n---\n\n$body"
    }
}
