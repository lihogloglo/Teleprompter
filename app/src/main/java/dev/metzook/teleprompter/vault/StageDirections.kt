package dev.metzook.teleprompter.vault

/**
 * Stage-direction classifier for script text (SPEC §4.2): short performance
 * parentheticals `(pause)`, ALL-CAPS shot/transition cues `CUT TO:`, and lines
 * that are only a cue. A match is rendered dimmed and excluded from matching;
 * it is never stripped (the reader may want the cue on glass).
 *
 * Ported and adapted from open-prompter (MIT, Copyright (c) 2026 Leland Dutcher),
 * https://github.com/lelanddutcher/open-prompter, file
 * `OpenPrompter/Parsing/StrippingRules.swift` @ 45778ea: `cuePhrases`,
 * `parenDirectionWords`, `makeStageDirectionParen`, `makeStageDirectionCaps`,
 * `makeStageDirectionLine`. Notice in THIRD_PARTY_NOTICES.md. Our changes:
 * - French vocabulary next to theirs;
 * - parentheticals are classified in code, with two guards their regex lacks:
 *   words that are ordinary prose openers only count when alone ("(beat)" yes,
 *   "(aside from cost)" no), and a cue word followed by a verb/relative
 *   ("(points are awarded)") is prose;
 * - a lone parenthetical line is a cue only when it starts with a cue word
 *   (theirs: any parenthetical line), so a spoken aside such as
 *   "(and that's the point)" on its own line stays spoken;
 * - single-word French/English caps cues (`COUPE`, `CUT`, `FONDU`, `INSERT`)
 *   count inline only when followed by a colon ("la COUPE du monde" stays).
 */
internal object StageDirections {

    /** Cue words that may open a parenthetical followed by up to 3 more words. */
    private val PAREN_HEADS = listOf(
        // English (theirs)
        "pause", "pauses", "breath", "breathe", "breathes", "laugh", "laughs", "laughing",
        "chuckle", "chuckles", "sigh", "sighs", "smile", "smiles", "smiling",
        "whisper", "whispers", "whispering", "shout", "shouts", "shouting",
        "to camera", "to cam", "cont'd", "contd", "sotto", "off-screen", "off screen",
        "offscreen", "v.o.", "o.s.", "voice-over", "voice over", "voiceover",
        "gesture", "gestures", "nod", "nods", "shrug", "shrugs", "wink", "winks",
        // French
        "pause", "silence", "un temps", "rire", "rires", "rit", "sourire", "sourit",
        "souriant", "soupir", "soupirs", "soupire", "respire", "respiration", "inspire",
        "chuchote", "chuchotant", "murmure", "murmurant", "crie", "criant", "aparté",
        "face caméra", "face cam", "regard caméra", "à la caméra", "hors champ",
        "hors-champ", "voix off", "désigne", "hoche la tête", "hausse les épaules",
        "haussement d'épaules", "clin d'œil", "clin d'oeil", "tousse", "applaudissements",
    )

    /** Cue words that are also common prose openers: a cue only when alone. */
    private val PAREN_ALONE = setOf(
        "beat", "aside", "continued", "point", "points",
        "suite", "off", "temps", "toux", "musique", "geste", "à part",
    )

    /** A word after the head that makes the parenthetical a sentence, not a cue. */
    private val PROSE_GUARD = setOf(
        "is", "are", "was", "were", "be", "been", "being", "has", "have", "had",
        "will", "would", "can", "could", "should", "of", "that", "which",
        "est", "sont", "était", "étaient", "sera", "seront", "ont", "avait", "qui", "que", "dont",
    )

    private val PAREN = Regex("\\(([^()\\n]{1,80})\\)")
    private val INLINE_PAREN_CHARS = Regex("[\\p{L}'’.,\\- ]+")
    private val WORD_SPLIT = Regex("[\\s,]+")

    private const val NOT_WORD_BEFORE = "(?<![\\p{L}\\p{N}])"
    private const val NOT_WORD_AFTER = "(?![\\p{L}\\p{N}])"

    /** Optional ": DETAIL" written in caps (`CUT TO: THE DESK`); whole caps words only. */
    private const val CAPS_DETAIL = "(?:\\s*:(?:\\s*[\\p{Lu}0-9'’.,\\-]+$NOT_WORD_AFTER)*)"

    // Case-sensitive on purpose (theirs too): only ALL-CAPS runs, so "the NASA
    // team" or "I said NO" never match. Longest alternatives first.
    private val CAPS_PHRASES = listOf(
        // English (theirs)
        "SMASH CUT TO", "MATCH CUT TO", "JUMP CUT TO", "HARD CUT TO", "CUT TO",
        "FADE TO BLACK", "FADE IN", "FADE OUT", "FADE TO", "DISSOLVE TO", "CROSS[- ]?DISSOLVE",
        "EXTREME CLOSE[- ]?UP", "WIDE SHOT", "WIDE ON", "MEDIUM SHOT", "CLOSE[- ]?UP",
        "CLOSE ON", "TIGHT ON", "TWO[- ]?SHOT", "OVER[- ]?THE[- ]?SHOULDER",
        "ESTABLISHING SHOT", "SPLIT SCREEN", "ANGLE ON", "NEW ANGLE", "REVERSE ANGLE",
        "PUSH IN", "PULL OUT", "ZOOM IN", "ZOOM OUT", "PAN (?:LEFT|RIGHT|UP|DOWN)",
        "TILT (?:UP|DOWN)",
        // French
        "PLAN (?:TR[ÈE]S )?LARGE", "PLAN MOYEN", "PLAN SERR[ÉE]", "PLAN RAPPROCH[ÉE]",
        "PLAN AM[ÉE]RICAIN", "PLAN DE COUPE", "PLAN D['’]ENSEMBLE", "PLAN[- ]S[ÉE]QUENCE",
        "(?:TR[ÈE]S )?GROS PLAN", "CHAMP[- ]CONTRE[- ]?CHAMP", "FONDU AU NOIR",
        "FONDU AU BLANC", "FONDU ENCHA[ÎI]N[ÉE]", "COUPE FRANCHE", "COUPE SUR", "CUT SUR",
        "ZOOM AVANT", "ZOOM ARRI[ÈE]RE", "TRAVELLING (?:AVANT|ARRI[ÈE]RE|LAT[ÉE]RAL)",
        "PANORAMIQUE (?:VERS LA )?(?:GAUCHE|DROITE)", "VOIX OFF", "HORS[- ]CHAMP",
        "[ÉE]CRAN NOIR", "OUVERTURE AU NOIR", "FERMETURE AU NOIR",
    )

    /** Single caps words that are cues only when a colon follows (`COUPE :`). */
    private val CAPS_COLON_ONLY = listOf(
        "CUT", "COUPE", "FONDU", "INSERT", "CONTRE[- ]?CHAMP", "TRANSITION", "SFX",
    )

    private val CAPS = Regex(
        NOT_WORD_BEFORE + "(?:" +
            "(?:" + CAPS_PHRASES.joinToString("|") + ")" + NOT_WORD_AFTER + CAPS_DETAIL + "?" +
            "|(?:" + CAPS_COLON_ONLY.joinToString("|") + ")" + NOT_WORD_AFTER +
            "\\s*:(?:\\s*[\\p{Lu}0-9'’.,\\-]+$NOT_WORD_AFTER)*" +
            ")",
    )

    /** Distinctive cue phrases that make a whole line a cue, any case (theirs + French). */
    private val LINE_PHRASES = listOf(
        "b[- ]?roll", "screen[- ]?record", "text on screen", "lower third",
        "smash cut to", "match cut to", "jump cut to", "hard cut to", "cut to", "cutaway",
        "fade to black", "fade in", "fade out", "fade to", "dissolve to", "cross[- ]?dissolve",
        "wipe to", "iris in", "iris out",
        "extreme close[- ]?up", "wide shot", "wide on", "medium shot", "close[- ]?up",
        "close on", "tight on", "two[- ]?shot", "over[- ]?the[- ]?shoulder",
        "intercut", "split screen", "establishing shot",
        "push in", "pull out", "pan (?:left|right|up|down)", "tilt (?:up|down)",
        "zoom in", "zoom out", "dolly (?:in|out)",
        "angle on", "new angle", "reverse angle", "title card",
        // French
        "plan (?:très )?large", "plan moyen", "plan serré", "plan rapproché",
        "plan américain", "plan de coupe", "plan d['’]ensemble", "plan[- ]séquence",
        "(?:très )?gros plan", "champ[- ]contre[- ]?champ", "contre[- ]?champ",
        "fondu au noir", "fondu au blanc", "fondu enchaîné", "fondu", "coupe franche",
        "coupe sur", "coupe", "cut sur", "cut", "insert", "zoom avant", "zoom arrière",
        "travelling (?:avant|arrière|latéral)", "panoramique(?: vers la)?(?: gauche| droite)?",
        "voix off", "hors[- ]champ", "écran noir", "ouverture au noir", "fermeture au noir",
    )

    private val LINE = Regex(
        "(?iu)^(?:" + LINE_PHRASES.joinToString("|") + ")" + NOT_WORD_AFTER + "(?:\\s*:.*)?$",
    )

    /**
     * Char ranges of inline cues in [text] (parentheticals and caps cues),
     * ascending and non-overlapping.
     */
    fun spans(text: String): List<IntRange> {
        val found = ArrayList<IntRange>()
        for (m in PAREN.findAll(text)) {
            if (isParenCue(m.groupValues[1], wholeLine = false)) found += m.range
        }
        for (m in CAPS.findAll(text)) {
            if (found.none { it.first <= m.range.last && m.range.first <= it.last }) found += m.range
        }
        return found.sortedBy { it.first }
    }

    /** True when [line] (one source line, markup already resolved) is only a cue. */
    fun isCueLine(line: String): Boolean {
        val t = line.trim()
        if (t.isEmpty()) return false
        if (LINE.matches(t)) return true
        if (t.startsWith("(") && t.endsWith(")") && t.count { it == '(' } == 1 && t.count { it == ')' } == 1) {
            return isParenCue(t.substring(1, t.length - 1), wholeLine = true)
        }
        val caps = CAPS.find(t)
        return caps != null && caps.range.first == 0 && caps.range.last == t.length - 1
    }

    /**
     * A parenthetical is a cue when it opens with a cue word. Inline it must
     * also be short (≤ 4 words) with no digits or sentence punctuation (their
     * rule); a whole line may be longer ("(laughs, then serious again)").
     */
    fun isParenCue(content: String, wholeLine: Boolean): Boolean {
        val c = content.trim().replace('’', '\'').lowercase()
        if (c.isEmpty()) return false
        if (!wholeLine) {
            if (!INLINE_PAREN_CHARS.matches(c)) return false
            if (c.split(WORD_SPLIT).count { it.isNotBlank() } > 4) return false
        }
        val bare = c.trimEnd('.', ',', '!', '?', ';', ':', ' ')
        if (bare in PAREN_ALONE) return true
        val head = PAREN_HEADS.firstOrNull { h ->
            c.startsWith(h) && (c.length == h.length || !c[h.length].isLetterOrDigit())
        } ?: return false
        val next = c.substring(head.length).split(WORD_SPLIT).firstOrNull { it.isNotBlank() }
        return next == null || next.trimEnd('.', '!', '?', ';', ':') !in PROSE_GUARD
    }
}
