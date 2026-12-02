package dev.metzook.teleprompter.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun `frontmatter is parsed and stripped`() {
        val parsed = MarkdownParser.parse(
            """
            ---
            wpm: 160
            font-scale: 1.2
            mirror: true
            lang: fr
            ---
            Hello world.
            """.trimIndent(),
        )
        assertEquals(160, parsed.overrides.wpm)
        assertEquals(1.2f, parsed.overrides.fontScale!!, 0.001f)
        assertEquals(true, parsed.overrides.mirror)
        assertEquals("fr", parsed.overrides.lang)
        assertEquals(1, parsed.paragraphs.size)
        assertEquals("Hello world.", parsed.paragraphs[0].inlines.single().text)
    }

    @Test
    fun `no frontmatter means no overrides`() {
        val parsed = MarkdownParser.parse("Just text.")
        assertNull(parsed.overrides.wpm)
        assertEquals(2, parsed.spokenWordCount)
    }

    @Test
    fun `headings are separate paragraphs and not spoken`() {
        val parsed = MarkdownParser.parse("# Intro\n\nOne two three.\n\n## Part two\n\nFour five.")
        val kinds = parsed.paragraphs.map { it.kind }
        assertEquals(
            listOf(ParaKind.HEADING, ParaKind.BODY, ParaKind.HEADING, ParaKind.BODY),
            kinds,
        )
        assertEquals(1, parsed.paragraphs[0].level)
        assertEquals(2, parsed.paragraphs[2].level)
        assertEquals(5, parsed.spokenWordCount)
    }

    @Test
    fun `stage directions are dimmed and excluded from spoken count`() {
        val parsed = MarkdownParser.parse("Hello [pause here] world %%don't read this%% again.")
        val body = parsed.paragraphs.single()
        val stages = body.inlines.filter { it.stage }
        assertEquals(listOf("pause here", "don't read this"), stages.map { it.text })
        // spoken: Hello world again. = 3
        assertEquals(3, parsed.spokenWordCount)
    }

    @Test
    fun `links keep their text and embeds vanish`() {
        val parsed = MarkdownParser.parse(
            "See [[Some Note|the plan]] and [[OtherNote]] plus [docs](https://x.dev) here. ![[image.png]]",
        )
        val text = parsed.paragraphs.single().inlines.joinToString("") { it.text }
        assertEquals("See the plan and OtherNote plus docs here. ", text.trimEnd() + " ")
        assertFalse(text.contains("image.png"))
        assertFalse(text.contains("https://"))
    }

    @Test
    fun `bold italic and highlight map to span flags`() {
        val parsed = MarkdownParser.parse("Say **this loudly** and *this softly* and ==remember this==.")
        val inlines = parsed.paragraphs.single().inlines
        assertTrue(inlines.first { it.text == "this loudly" }.bold)
        assertTrue(inlines.first { it.text == "this softly" }.italic)
        assertTrue(inlines.first { it.text == "remember this" }.highlight)
        assertEquals(10, parsed.spokenWordCount)
    }

    @Test
    fun `code fences are stripped`() {
        val parsed = MarkdownParser.parse("Before.\n\n```kotlin\nval x = 1\n```\n\nAfter.")
        assertEquals(2, parsed.paragraphs.size)
        assertEquals(2, parsed.spokenWordCount)
    }

    @Test
    fun `horizontal rule becomes a RULE paragraph not frontmatter`() {
        val parsed = MarkdownParser.parse("First part.\n\n---\n\nSecond part.")
        assertEquals(
            listOf(ParaKind.BODY, ParaKind.RULE, ParaKind.BODY),
            parsed.paragraphs.map { it.kind },
        )
    }

    @Test
    fun `soft-wrapped lines join into one paragraph`() {
        val parsed = MarkdownParser.parse("Line one\nline two\nline three.")
        assertEquals(1, parsed.paragraphs.size)
        assertEquals("Line one line two line three.", parsed.paragraphs[0].inlines.single().text)
        assertEquals(6, parsed.spokenWordCount)
    }

    @Test
    fun `empty and blank input yields no paragraphs`() {
        assertTrue(MarkdownParser.parse("").paragraphs.isEmpty())
        assertTrue(MarkdownParser.parse("\n\n  \n").paragraphs.isEmpty())
        assertEquals(0, MarkdownParser.parse("").spokenWordCount)
    }

    // --- Stage directions (rules ported from open-prompter StrippingRules.swift) ---

    /** Spoken text and dimmed (stage) text of a one-paragraph script. */
    private fun split(md: String): Pair<String, List<String>> {
        val inlines = MarkdownParser.parse(md).paragraphs.flatMap { it.inlines }
        return inlines.filterNot { it.stage }.joinToString("") { it.text } to
            inlines.filter { it.stage }.map { it.text }
    }

    @Test
    fun `performance parentheticals are dimmed in english and french`() {
        val cues = listOf(
            "(pause)", "(beat)", "(laughs)", "(to camera)", "(cont'd)", "(sotto voce)",
            "(whispering)", "(pause for effect)", "(laughs, nods)", "(V.O.)",
            "(rire)", "(rires)", "(silence)", "(soupir)", "(un temps)", "(face caméra)",
            "(sourire en coin)", "(pause dramatique)", "(hoche la tête)", "(clin d’œil)",
        )
        for (cue in cues) {
            val (spoken, stage) = split("Before $cue after.")
            assertEquals(cue, listOf(cue), stage)
            assertEquals(cue, "Before  after.", spoken)
        }
    }

    @Test
    fun `ordinary parentheticals stay spoken`() {
        val asides = listOf(
            "(and that's the point)", "(see figure 2)", "(about 30 dollars)", "(2020)",
            "(my favorite)", "(aside from cost)", "(points are awarded)", "(beat the odds)",
            "(breath of fresh air)", "(smiles are contagious, they say)", "(point taken)",
            "(et c'est tout l'intérêt)", "(voir plus haut)", "(suite à la réunion)",
            "(silence est d'or)", "(à part ça)", "(temps fort)",
        )
        for (aside in asides) {
            val (spoken, stage) = split("Before $aside after.")
            assertEquals(aside, emptyList<String>(), stage)
            assertEquals(aside, "Before $aside after.", spoken)
        }
    }

    @Test
    fun `all-caps camera cues are dimmed, emphatic caps and acronyms are not`() {
        val cues = mapOf(
            "and then CUT TO: THE DESK we go" to "CUT TO: THE DESK",
            "a WIDE SHOT sets the place" to "WIDE SHOT",
            "we FADE IN on the scene" to "FADE IN",
            "PAN LEFT across the room" to "PAN LEFT",
            "un PLAN LARGE sur la ville" to "PLAN LARGE",
            "puis GROS PLAN sur le visage" to "GROS PLAN",
            "et FONDU AU NOIR pour finir" to "FONDU AU NOIR",
            "on parle, COUPE : PLAN SERRÉ puis on reprend" to "COUPE : PLAN SERRÉ",
            "and CUT: NEXT then the line" to "CUT: NEXT",
        )
        for ((line, cue) in cues) {
            assertEquals(line, listOf(cue), split(line).second)
        }
        val prose = listOf(
            "the NASA team landed", "I said NO to that", "this is FREE forever",
            "INSERTED the key", "a WIDE range of options", "la COUPE du monde",
            "l'équipe de la SNCF", "il a FONDU en larmes", "le CUT est parfait",
        )
        for (line in prose) {
            val (spoken, stage) = split(line)
            assertEquals(line, emptyList<String>(), stage)
            assertEquals(line, line, spoken)
        }
    }

    @Test
    fun `a line that is only a cue is dimmed whole`() {
        for (line in listOf("WIDE SHOT", "Cut to: the anchor desk", "fade in", "COUPE : GROS PLAN",
            "Plan large", "(laughs, then serious again)", "(pause. Look at the lens.)")) {
            val p = MarkdownParser.parse(line).paragraphs.single()
            assertTrue(line, p.inlines.all { it.stage })
            assertEquals(line, 0, MarkdownParser.parse(line).spokenWordCount)
        }
        // A spoken aside on its own line stays spoken; so does prose with a cue word.
        for (line in listOf("(and that's the point)", "welcome to the show", "a wide range of options",
            "the camera loves you", "Zoom in on what matters, my friends")) {
            assertTrue(line, MarkdownParser.parse(line).paragraphs.single().inlines.none { it.stage })
        }
    }

    @Test
    fun `a cue line does not swallow the soft-wrapped line after it`() {
        val p = MarkdownParser.parse("Cut to: the desk\nWelcome back everyone.").paragraphs.single()
        assertEquals(listOf("Cut to: the desk"), p.inlines.filter { it.stage }.map { it.text })
        assertEquals("Welcome back everyone.", p.inlines.filterNot { it.stage }.joinToString("") { it.text }.trim())
    }

    // --- Markdown structure ---

    private fun spokenText(p: Paragraph) = p.inlines.filterNot { it.stage }.joinToString("") { it.text }

    @Test
    fun `lists render item text with a marker that is not spoken`() {
        val parsed = MarkdownParser.parse(
            "Intro:\n\n- one\n- two\n  - nested\n* three\n\n1. first\n2. second\n\n- [ ] todo\n- [x] done",
        )
        val items = parsed.paragraphs.filter { it.kind == ParaKind.LIST_ITEM }
        assertEquals(
            listOf("•" to "one", "•" to "two", "•" to "nested", "•" to "three",
                "1." to "first", "2." to "second", "☐" to "todo", "☑" to "done"),
            items.map { it.marker to spokenText(it) },
        )
        assertEquals(listOf(0, 0, 1, 0, 0, 0, 0, 0), items.map { it.level })
        // "*" after "-" and "1." after bullets start new lists (CommonMark).
        assertEquals(listOf(true, false, false, true, true, false, true, false), items.map { it.startsList })
        assertEquals(1 + 8, parsed.spokenWordCount)
        val text = parsed.toDisplaySegments().joinToString("") { it.text }
        assertTrue(text.contains("• one\n• two\n"))
        assertFalse(text.contains("- one"))
    }

    @Test
    fun `an ordered marker not starting at one does not interrupt a paragraph`() {
        val parsed = MarkdownParser.parse("We met in\n2024. That year was busy.")
        assertEquals(listOf(ParaKind.BODY), parsed.paragraphs.map { it.kind })
        assertEquals("We met in 2024. That year was busy.", spokenText(parsed.paragraphs[0]))
    }

    @Test
    fun `list items continue lazily and across indented paragraphs`() {
        val parsed = MarkdownParser.parse("- first line\n  wraps here\n\n  second paragraph\n\nAfter the list.")
        assertEquals(
            listOf(ParaKind.LIST_ITEM, ParaKind.LIST_ITEM, ParaKind.BODY),
            parsed.paragraphs.map { it.kind },
        )
        assertEquals("first line wraps here", spokenText(parsed.paragraphs[0]))
        assertNull(parsed.paragraphs[1].marker)
        assertEquals("second paragraph", spokenText(parsed.paragraphs[1]))
    }

    @Test
    fun `blockquotes are spoken without the angle brackets`() {
        val parsed = MarkdownParser.parse("> To be or\n> not to be.\n>\n> > Nested too.\n\nAfter.")
        assertEquals(
            listOf(ParaKind.QUOTE, ParaKind.QUOTE, ParaKind.BODY),
            parsed.paragraphs.map { it.kind },
        )
        assertEquals("To be or not to be.", spokenText(parsed.paragraphs[0]))
        assertEquals("Nested too.", spokenText(parsed.paragraphs[1]))
        assertEquals(9, parsed.spokenWordCount)
        val text = parsed.toDisplaySegments().joinToString("") { it.text }
        assertFalse(text.contains(">"))
        assertTrue(text.startsWith(QUOTE_BAR))
    }

    @Test
    fun `callout header is a label, its body is spoken`() {
        val parsed = MarkdownParser.parse("> [!warning] Mind the gap\n> Read this part.\n> - and this item\n\n> [!note]\n> Body.")
        assertEquals(
            listOf(ParaKind.CALLOUT, ParaKind.QUOTE, ParaKind.QUOTE, ParaKind.CALLOUT, ParaKind.QUOTE),
            parsed.paragraphs.map { it.kind },
        )
        assertEquals("Mind the gap", parsed.paragraphs[0].inlines.joinToString("") { it.text })
        assertEquals("•", parsed.paragraphs[2].marker)
        assertEquals("Note", parsed.paragraphs[3].inlines.joinToString("") { it.text })
        // Read this part. + and this item + Body. — the titles are not counted.
        assertEquals(7, parsed.spokenWordCount)
        val segs = parsed.toDisplaySegments()
        assertTrue(segs.filter { it.kind == ParaKind.CALLOUT }.none { it.spoken })
        assertFalse(segs.joinToString("") { it.text }.contains("[!"))
    }

    @Test
    fun `footnote markers and definitions are dropped`() {
        val parsed = MarkdownParser.parse(
            "A claim[^1] and another[^note].\n\n[^1]: The source.\n    still the footnote\n\n" +
                "[^note]: Second one,\nlazily continued.\n\n    indented continuation\n\nBack to the script.",
        )
        assertEquals(
            listOf("A claim and another.", "Back to the script."),
            parsed.paragraphs.map { spokenText(it) },
        )
        assertTrue(parsed.paragraphs.flatMap { it.inlines }.none { it.stage })
    }

    @Test
    fun `tables are dropped`() {
        val parsed = MarkdownParser.parse(
            "Before.\n\n| Shot | Length |\n| --- | ---: |\n| Wide | 5 s |\n\nMiddle.\n\nName | Role\n--- | ---\nAda | Host\n\nAfter.",
        )
        assertEquals(listOf("Before.", "Middle.", "After."), parsed.paragraphs.map { spokenText(it) })
        assertEquals(3, parsed.spokenWordCount)
    }

    @Test
    fun `trailing research sections are dropped, english and french`() {
        for (heading in listOf("## Sources", "## References", "## Notes", "## Références", "## Voir aussi", "## Sources:")) {
            val parsed = MarkdownParser.parse(
                "# Talk\n\nSpoken part.\n\n$heading\n\n- [a link](https://x.dev)\n\n### Sub heading\n\nStill dropped.\n\n# Next part\n\nSpoken again.",
            )
            assertEquals(
                heading,
                listOf(ParaKind.HEADING, ParaKind.BODY, ParaKind.HEADING, ParaKind.BODY),
                parsed.paragraphs.map { it.kind },
            )
            assertEquals(heading, 4, parsed.spokenWordCount)
        }
        // Only the whole heading text triggers it.
        val kept = MarkdownParser.parse("## Notes on the launch\n\nSpoken.")
        assertEquals(2, kept.paragraphs.size)
    }

    @Test
    fun `tilde fences and spaced rules`() {
        val parsed = MarkdownParser.parse("One.\n\n~~~\n# not a heading\n~~~\n\n* * *\n\nTwo.")
        assertEquals(listOf(ParaKind.BODY, ParaKind.RULE, ParaKind.BODY), parsed.paragraphs.map { it.kind })
    }
}
