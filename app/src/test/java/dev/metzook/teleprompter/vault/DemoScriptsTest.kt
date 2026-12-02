package dev.metzook.teleprompter.vault

import dev.metzook.teleprompter.follow.MatchLang
import dev.metzook.teleprompter.follow.ScriptIndex
import dev.metzook.teleprompter.follow.SpokenSegment
import dev.metzook.teleprompter.follow.TextNorm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The demo scripts are the parser's living fixture (idea: open-prompter's
 * `demo-everything.md` + `DemoMarkdownTests`). Golden expectations: any
 * change to the parser, the stage-direction rules or the demo text shows up
 * here. If a change is intended, update the goldens after reading the diff.
 */
class DemoScriptsTest {

    private fun index(md: String, lang: MatchLang): Pair<List<DisplaySegment>, ScriptIndex> {
        val segs = MarkdownParser.parse(md).toDisplaySegments()
        return segs to ScriptIndex.build(segs.map { SpokenSegment(it.text, it.spoken) }, lang)
    }

    /** Spoken tokens, one string per paragraph (ScriptIndex paragraph starts). */
    private fun spokenParagraphs(index: ScriptIndex): List<String> {
        val starts = index.paragraphStarts.toList() + index.tokens.size
        return (0 until starts.size - 1).map { k ->
            index.tokens.subList(starts[k], starts[k + 1]).joinToString(" ") { it.norm }
        }
    }

    /** Text rendered but never spoken, other than headings, separators and markers. */
    private fun dimmed(segs: List<DisplaySegment>): List<String> =
        segs.filter { it.stage || (it.kind == ParaKind.CALLOUT && !it.marker) }.map { it.text }

    private fun outline(md: String): List<String> =
        MarkdownParser.parse(md).paragraphs.map {
            buildString {
                append(it.kind)
                if (it.level > 0) append(":").append(it.level)
                it.marker?.let { m -> append(" ").append(m) }
                if (it.startsList) append(" start")
            }
        }

    // Same structure in both languages: each demo exercises every rule once.
    private val expectedOutline = listOf(
        "HEADING:1", "BODY",
        "HEADING:2", "BODY", "BODY",
        "HEADING:2", "BODY", "BODY", "BODY",
        "HEADING:2", "BODY",
        "HEADING:2", "BODY",
        "HEADING:2", "BODY", "BODY",
        "BODY", "BODY", // whole-line cues: CUT TO / COUPE, (beat) / (silence)
        "BODY",
        "LIST_ITEM • start", "LIST_ITEM •", "LIST_ITEM:1 •", "LIST_ITEM •",
        "LIST_ITEM 1. start", "LIST_ITEM 2.", "LIST_ITEM 3.",
        "LIST_ITEM ☑ start", "LIST_ITEM ☐",
        "QUOTE",
        "CALLOUT", "QUOTE", "QUOTE •",
        "BODY", // footnote marker line (definition dropped)
        "BODY", // table, code fence and embed dropped after it
        "RULE",
        "BODY", // trailing Sources / Références section dropped
    )

    @Test
    fun `english demo outline`() = assertEquals(expectedOutline, outline(DemoScripts.EN))

    @Test
    fun `french demo outline`() = assertEquals(expectedOutline, outline(DemoScripts.FR))

    @Test
    fun `english demo dims exactly its stage directions`() {
        val (segs, _) = index(DemoScripts.EN, MatchLang.EN)
        assertEquals(
            listOf(
                "Smile, you are on camera",
                "(pause)",
                "Improvise a sentence or two",
                "Say \"Go back, go back\"",
                "look at the lens",
                "a private note",
                "(laughs)",
                "PUSH IN",
                "CUT TO: CLOSE-UP",
                "(beat)",
                "Callouts",
            ),
            dimmed(segs),
        )
    }

    @Test
    fun `french demo dims exactly its stage directions`() {
        val (segs, _) = index(DemoScripts.FR, MatchLang.FR)
        assertEquals(
            listOf(
                "Souriez, vous êtes à l'image",
                "(pause)",
                "Improvisez une phrase ou deux",
                "Dites « Retour retour »",
                "regardez l'objectif",
                "une note privée",
                "(rire)",
                "PLAN LARGE",
                "COUPE : GROS PLAN",
                "(silence)",
                "Note",
            ),
            dimmed(segs),
        )
    }

    @Test
    fun `english demo spoken token stream`() {
        val (_, index) = index(DemoScripts.EN, MatchLang.EN)
        assertEquals(
            listOf(
                "this script teaches the app while you read it out loud anything dimmed is a stage direction it stays on the glass for you and the prompter never waits for you to say it",
                "tap the screen to pause then tap the follow voice chip if the speech model for your language is not on the phone yet that tap downloads it the first time you turn it on the app asks for the microphone everything runs on the phone",
                "now read at your own pace the text moves when you speak and waits when you stop slow down or speed up and the text keeps pace",
                "now go off script for a moment and tell the camera what you had for breakfast",
                "the scroll holds still while you talk when you come back to these words it finds you and carries on",
                "stumbled on a line ask for the page back try it once now the page jumps back one screen and tracking picks up from the eyeline read on from there and when you get back here carry on past the cue",
                "if the prompter ever loses you put a finger on the text and drag the line you are reading onto the eyeline when you let go it follows you from that line",
                "your scripts are plain markdown files so you can write them in obsidian or any notes app headings like the one above mark sections you see them but you never say them bold italic and highlighted words are read as usual and a link like this one or the guide shows only its words",
                "stage directions come in a few shapes square brackets and obsidian comments are dimmed so are short cues in parentheses and camera directions in capitals like this one a parenthesis you actually say and that s the point stays in the text and so does an acronym like the nasa team",
                "lists show their bullets but you only say the words",
                "write the script in markdown",
                "read it at your own pace",
                "pause whenever you like",
                "ask for the page back if you stumble",
                "open a script",
                "tap to start",
                "read",
                "download a speech model",
                "record your first take",
                "a quote is read like any other paragraph",
                "the title is a label not a line the body is read as usual",
                "and so are its bullet points",
                "footnotes stay off the glass the marker disappears and so does the note",
                "tables code blocks and images are dropped so nothing appears between this line and the next one",
                "that s everything open your own script and break a leg",
            ),
            spokenParagraphs(index),
        )
    }

    @Test
    fun `french demo spoken token stream`() {
        val (_, index) = index(DemoScripts.FR, MatchLang.FR)
        assertEquals(
            listOf(
                "ce texte vous apprend a utiliser l application pendant que vous le lisez a voix haute tout ce qui est grise est une indication de jeu elle reste a l ecran pour vous et le prompteur n attend jamais que vous la disiez",
                "touchez l ecran pour faire une pause puis touchez la puce follow voice si le modele de reconnaissance de votre langue n est pas encore sur le telephone ce geste le telecharge la premiere fois que vous l activez l application demande l acces au micro tout reste sur le telephone",
                "lisez maintenant a votre rythme le texte avance quand vous parlez et attend quand vous vous taisez ralentissez ou accelerez il s adapte",
                "sortez du texte un instant et racontez a la camera ce que vous avez mange ce matin",
                "le defilement reste immobile pendant que vous parlez quand vous revenez a ces mots il vous retrouve et repart",
                "vous avez bute sur une phrase demandez la page precedente essayez une fois maintenant la page remonte d un ecran et le suivi reprend a la ligne de lecture relisez a partir de la et quand vous revenez ici continuez apres l indication",
                "si le prompteur vous perd posez un doigt sur le texte et faites glisser la ligne que vous lisez jusqu a la ligne de lecture quand vous lachez il vous suit a partir de cette ligne",
                "vos textes sont de simples fichiers markdown ecrivez les dans obsidian ou dans n importe quelle application de notes les titres comme celui du dessus marquent les sections vous les voyez mais vous ne les dites jamais les mots en gras en italique ou surlignes se lisent normalement et un lien comme celui ci ou le guide n affiche que ses mots",
                "les indications de jeu prennent plusieurs formes les crochets et les commentaires obsidian sont grises tout comme les courtes indications entre parentheses et les indications de camera en capitales comme celle ci une parenthese que vous dites vraiment et c est tout l interet reste dans le texte tout comme un sigle comme l equipe de la sncf",
                "les listes affichent leurs puces mais vous ne dites que les mots",
                "ecrivez le texte en markdown",
                "lisez le a votre rythme",
                "faites des pauses quand vous voulez",
                "demandez la page precedente si vous butez",
                "ouvrez un texte",
                "touchez pour demarrer",
                "lisez",
                "telecharger un modele de reconnaissance",
                "enregistrer une premiere prise",
                "une citation se lit comme n importe quel paragraphe",
                "le titre d un encadre est une etiquette pas une phrase son contenu se lit normalement",
                "tout comme ses puces",
                "les notes de bas de page restent hors de l ecran l appel disparait et la note aussi",
                "les tableaux les blocs de code et les images sont retires rien n apparait entre cette ligne et la suivante",
                "c est tout ouvrez votre propre texte et bonne prise",
            ),
            spokenParagraphs(index),
        )
    }

    @Test
    fun `no markdown syntax leaks into the rendered text`() {
        for ((md, lang) in listOf(DemoScripts.EN to MatchLang.EN, DemoScripts.FR to MatchLang.FR)) {
            val text = MarkdownParser.parse(md).toDisplaySegments().joinToString("") { it.text }
            for (leak in listOf("|", "[^", "**", "==", "%%", "[[", "](", "```", "![", "> ", "lang:", "#")) {
                assertFalse("'$leak' leaked into the display text", text.contains(leak))
            }
            // Dropped blocks: table cells, code, footnote definition, sources section.
            for (gone in listOf("Wide", "Large", "print", "never shown", "jamais affichée", "research", "recherche")) {
                assertFalse("'$gone' should be dropped", text.contains(gone))
            }
        }
    }

    @Test
    fun `every demo token points at its own word in the rendered text`() {
        for ((md, lang) in listOf(DemoScripts.EN to MatchLang.EN, DemoScripts.FR to MatchLang.FR)) {
            val (segs, index) = index(md, lang)
            val text = segs.joinToString("") { it.text }
            // Char ranges of spoken segments: every token must sit inside one.
            val spokenRanges = ArrayList<IntRange>()
            var offset = 0
            for (s in segs) {
                if (s.spoken) spokenRanges += offset until offset + s.text.length
                offset += s.text.length
            }
            assertTrue(index.tokens.isNotEmpty())
            for (t in index.tokens) {
                assertTrue(spokenRanges.any { t.charStart in it && t.charEnd - 1 in it })
                val raw = text.substring(t.charStart, t.charEnd)
                assertTrue("$raw → ${t.norm}", t.norm in TextNorm.matchTokens(raw, lang))
            }
        }
    }

    @Test
    fun `demo language follows the locale`() {
        assertEquals(DemoScripts.FR, DemoScripts.forLanguage("fr"))
        assertEquals(DemoScripts.FR, DemoScripts.forLanguage("fr-CA"))
        assertEquals(DemoScripts.EN, DemoScripts.forLanguage("en"))
        assertEquals(DemoScripts.EN, DemoScripts.forLanguage("de"))
        assertEquals(DemoScripts.EN, DemoScripts.forLanguage(null))
        assertEquals("Bienvenue.md", DemoScripts.fileName("fr"))
        assertEquals("Welcome.md", DemoScripts.fileName("en"))
    }
}
