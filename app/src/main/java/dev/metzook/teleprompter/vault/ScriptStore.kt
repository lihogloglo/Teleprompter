package dev.metzook.teleprompter.vault

import dev.metzook.teleprompter.vault.importing.ScriptNames
import java.io.File
import java.util.Locale

data class ScriptMeta(
    val id: String,
    val title: String,
    val wordCount: Int,
    val modifiedAt: Long,
)

data class Script(
    val id: String,
    val title: String,
    val body: String,
)

/**
 * M0 storage: scripts are plain .md files in the app's private files dir,
 * filename = title. Deliberately the same shape as the Obsidian vault folder
 * that replaces this in M1 — only the directory (and SAF access) will change.
 */
class ScriptStore(
    private val dir: File,
    /** Picks the seeded demo's language (DemoScripts); the device locale by default. */
    private val demoLang: String = Locale.getDefault().language,
) {

    init {
        if (!dir.exists()) {
            dir.mkdirs()
            File(dir, DemoScripts.fileName(demoLang)).writeText(DemoScripts.forLanguage(demoLang))
        } else {
            // Installs seeded before v0.9.6 got a sample that predates follow
            // voice ("Soon, this prompter will listen…"). Swap it for the demo
            // only while it is still that untouched sample.
            val old = File(dir, "Welcome.md")
            if (old.isFile && old.readText().let { it.startsWith(OLD_SAMPLE_START) && OLD_SAMPLE_MARK in it }) {
                old.delete()
                File(dir, DemoScripts.fileName(demoLang)).writeText(DemoScripts.forLanguage(demoLang))
            }
        }
    }

    /**
     * The demo for [lang], written back if it was deleted; an edited copy is
     * kept as is. Returns its file name (the local script id).
     */
    fun ensureDemo(lang: String?): String {
        val file = File(dir, DemoScripts.fileName(lang))
        if (!file.isFile) {
            dir.mkdirs()
            file.writeText(DemoScripts.forLanguage(lang))
        }
        return file.name
    }

    fun list(): List<ScriptMeta> =
        (dir.listFiles { f -> f.isFile && f.extension == "md" } ?: emptyArray())
            .map { f ->
                ScriptMeta(
                    id = f.name,
                    title = f.nameWithoutExtension,
                    wordCount = countWords(f.readText()),
                    modifiedAt = f.lastModified(),
                )
            }
            .sortedByDescending { it.modifiedAt }

    fun load(id: String): Script? {
        val f = File(dir, id)
        if (!f.isFile) return null
        return Script(id = id, title = f.nameWithoutExtension, body = f.readText())
    }

    /** Saves and returns the (possibly new) id. Renames the file when the title changed. */
    fun save(id: String?, title: String, body: String): String {
        val fallback = body.lineSequence().firstOrNull { it.isNotBlank() }?.take(40).orEmpty()
        val base = sanitize(title.ifBlank { fallback }).ifBlank { "Script" }

        if (id != null) {
            val existing = File(dir, id)
            if (existing.isFile && existing.nameWithoutExtension == base) {
                existing.writeText(body)
                return id
            }
            existing.delete()
        }

        val name = ScriptNames.unique(base) { File(dir, it).exists() }
        File(dir, name).writeText(body)
        return name
    }

    /** Adds a new script (an import); never overwrites one. Returns its id. */
    fun add(title: String, body: String): String {
        dir.mkdirs()
        return save(null, title, body)
    }

    fun delete(id: String) {
        File(dir, id).delete()
    }

    private fun sanitize(name: String): String = ScriptNames.safeBase(name)

    companion object {
        fun countWords(text: String): Int =
            text.split(Regex("\\s+")).count { it.isNotBlank() }
    }
}

// The pre-v0.9.6 seeded sample, recognised by its first line and its stale promise.
private const val OLD_SAMPLE_START = "Welcome! This is your teleprompter."
private const val OLD_SAMPLE_MARK = "Soon, this prompter will listen while you speak."
