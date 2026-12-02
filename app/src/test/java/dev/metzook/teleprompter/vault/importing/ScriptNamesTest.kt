package dev.metzook.teleprompter.vault.importing

import dev.metzook.teleprompter.vault.ScriptStore
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptNamesTest {

    @Test
    fun `unsafe characters, hidden-file dots and trailing dots go`() {
        assertEquals("a b c d", ScriptNames.safeBase("a/b\\c:d"))
        assertEquals("What now", ScriptNames.safeBase("What now?"))
        assertEquals("hidden", ScriptNames.safeBase("...hidden"))
        assertEquals("Ends here", ScriptNames.safeBase("Ends here. . ."))
        assertEquals("tab and newline", ScriptNames.safeBase("tab\tand\nnewline\u0000"))
        assertEquals("", ScriptNames.safeBase(" ./ "))
        assertEquals("CON script", ScriptNames.safeBase("CON"))
    }

    @Test
    fun `length is capped without splitting an emoji`() {
        val long = "x".repeat(59) + "🎤🎤"
        val base = ScriptNames.safeBase(long)
        assertEquals("x".repeat(59), base)
        assertTrue(ScriptNames.safeBase("y".repeat(200)).length == ScriptNames.MAX_LENGTH)
    }

    @Test
    fun `safeBase is stable, so the editor never renames an imported script`() {
        for (t in listOf("Ma présentation : version 2", "  ...weird?? title//  ", "z".repeat(90) + ".", "Ünïcödé 🎤 talk")) {
            val once = ScriptNames.safeBase(t)
            assertEquals(once, ScriptNames.safeBase(once))
        }
    }

    @Test
    fun `unique numbers duplicates and keeps the limit`() {
        val taken = mutableSetOf("Talk.md", "Talk 2.md")
        assertEquals("Talk 3.md", ScriptNames.unique("Talk") { it in taken })
        assertEquals("Fresh.md", ScriptNames.unique("Fresh") { it in taken })
        val long = "w".repeat(ScriptNames.MAX_LENGTH)
        val second = ScriptNames.unique(long) { it == "$long.md" }
        assertEquals("${"w".repeat(ScriptNames.MAX_LENGTH - 2)} 2.md", second)
    }

    @Test
    fun `ScriptStore add never overwrites and lists the import like any script`() {
        val dir = Files.createTempDirectory("scripts").toFile()
        try {
            val store = ScriptStore(File(dir, "s"), demoLang = "en")
            val a = store.add("Keynote: draft?", "Hello world")
            val b = store.add("Keynote: draft?", "Second")
            assertEquals("Keynote draft.md", a)
            assertEquals("Keynote draft 2.md", b)
            assertEquals("Hello world", store.load(a)!!.body)
            assertEquals("Second", store.load(b)!!.body)
            assertTrue(store.list().any { it.id == b && it.title == "Keynote draft 2" && it.wordCount == 1 })
            // The editor saving it unchanged keeps the same file.
            assertEquals(b, store.save(b, store.load(b)!!.title, "Second, edited"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
