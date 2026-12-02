package dev.metzook.teleprompter.vault.importing

/**
 * Script file names. A local script's file name is its title (ScriptStore),
 * so a title from outside (a share subject, a document's first line, a file
 * name) has to become a name that is safe on any filesystem the folder may be
 * synced to, and must not overwrite an existing script.
 */
object ScriptNames {

    const val MAX_LENGTH = 60
    const val EXTENSION = "md"

    // Path separators, characters Windows/FAT/Android's sdcardfs refuse, control characters.
    private val FORBIDDEN = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F\\u007F]")
    private val RESERVED = Regex("(?i)^(con|prn|aux|nul|com[0-9]|lpt[0-9])$")

    /**
     * [title] as a file base name (no extension): forbidden characters become
     * spaces, runs of spaces one, no leading dots (hidden files) or trailing
     * dots/spaces (dropped by Windows), at most [MAX_LENGTH] characters, never
     * a reserved device name. Empty when nothing usable is left.
     *
     * The result is stable: feeding it back returns it unchanged, so a script
     * opened in the editor keeps its file on save.
     */
    fun safeBase(title: String): String {
        var s = title.replace(FORBIDDEN, " ").replace(Regex("\\s+"), " ").trim()
        s = s.trimStart('.', ' ')
        s = takeChars(s, MAX_LENGTH).trimEnd('.', ' ')
        if (RESERVED.matches(s)) s = "$s script"
        return s
    }

    /**
     * "<base>.md", or "<base> 2.md", "<base> 3.md"… for the first name
     * [exists] says is free. The number never pushes the name past the limit.
     */
    fun unique(base: String, exists: (String) -> Boolean): String {
        val first = "$base.$EXTENSION"
        if (!exists(first)) return first
        var n = 2
        while (true) {
            val suffix = " $n"
            val name = "${takeChars(base, MAX_LENGTH - suffix.length).trimEnd('.', ' ')}$suffix.$EXTENSION"
            if (!exists(name)) return name
            n++
        }
    }

    /** First [max] characters without splitting a surrogate pair (an emoji). */
    private fun takeChars(s: String, max: Int): String {
        if (s.length <= max) return s
        val end = if (Character.isHighSurrogate(s[max - 1])) max - 1 else max
        return s.substring(0, end)
    }
}
