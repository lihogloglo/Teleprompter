package dev.metzook.teleprompter.vault.importing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextImportTest {

    @Test
    fun `decode honours BOMs, prefers UTF-8 and falls back to Windows-1252`() {
        val text = "Déjà vu — “quoted”"
        assertEquals(text, TextImport.decode(text.toByteArray(Charsets.UTF_8)))
        assertEquals(text, TextImport.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray()))
        assertEquals(text, TextImport.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)))
        assertEquals(text, TextImport.decode(byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + text.toByteArray(Charsets.UTF_16BE)))
        // "Déjà" saved by old Notepad: é = 0xE9, à = 0xE0, invalid as UTF-8.
        assertEquals("Déjà", TextImport.decode(byteArrayOf(0x44, 0xE9.toByte(), 0x6A, 0xE0.toByte())))
    }

    @Test
    fun `normalize unifies line endings and blank lines and trims`() {
        val raw = "﻿\r\n  \r\nTitle  \r\nline two\r\rpara next\n\n\n\n\nend \t\n\n"
        assertEquals("Title\nline two\n\npara\nnext\n\nend", TextImport.normalize(raw))
    }

    @Test
    fun `normalize strips control and zero-width characters but keeps no-break spaces`() {
        assertEquals("a :b c", TextImport.normalize("a :​b\u0007\tc"))
    }

    @Test
    fun `bullet glyphs become Markdown items, dialogue dashes stay`() {
        assertEquals(
            "- one\n  - two\n- three\n— Bonjour, dit-il.",
            TextImport.normalize("• one\n  ◦ two\n● three\n— Bonjour, dit-il."),
        )
    }

    @Test
    fun `unescape drops CommonMark backslash escapes only when asked`() {
        val exported = "Price \\*not\\* final \\- see \\#3\\."
        assertEquals("Price *not* final - see #3.", TextImport.normalize(exported, unescape = true))
        assertEquals(exported, TextImport.normalize(exported))
    }

    @Test
    fun `title from the first heading or line, without Markdown marks`() {
        assertEquals("Launch talk", TextImport.deriveTitle("\n\n# Launch talk\n\nHello"))
        assertEquals("Hello there", TextImport.deriveTitle("**Hello** _there_\nsecond"))
        assertEquals("First point", TextImport.deriveTitle("- [ ] First point"))
        assertEquals("Read this", TextImport.deriveTitle("> [Read this](https://x.y)"))
        assertEquals("Note", TextImport.deriveTitle("[[folder/x|Note]]"))
        assertEquals("Real start", TextImport.deriveTitle("---\nlang: fr\n---\n\nReal start"))
        assertEquals("Skips symbol lines", TextImport.deriveTitle("* * *\n---\nSkips symbol lines"))
        assertNull(TextImport.deriveTitle("\n  \n***\n"))
    }

    @Test
    fun `long titles cut at a word boundary`() {
        val line = "Good evening everyone and thank you for coming out tonight to the launch"
        val title = TextImport.deriveTitle(line)!!
        assertEquals("Good evening everyone and thank you for coming out", title)
        // One long word: hard cut.
        assertEquals("x".repeat(50), TextImport.cleanTitle("x".repeat(80)))
    }

    @Test
    fun `cleanTitle collapses whitespace and rejects symbol-only input`() {
        assertEquals("Quarterly update", TextImport.cleanTitle("  Quarterly\n\tupdate "))
        assertNull(TextImport.cleanTitle("  -- ** "))
        assertNull(TextImport.cleanTitle(null))
    }
}
