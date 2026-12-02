package dev.metzook.teleprompter.ui.prompter

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import dev.metzook.teleprompter.vault.ParaKind
import dev.metzook.teleprompter.vault.ParsedScript
import dev.metzook.teleprompter.vault.toDisplaySegments

private val StageColor = Color(0xFF8F8F8F)
/** Headings are grey and smaller: the reading surface carries no colour but the eyeline. */
private val HeadingColor = Color(0xFF7A7A7A)
private val HighlightBackground = Color(0x40FFE14A)

/**
 * Maps the parsed script to prompter-styled text (rendering rules in SPEC §4.2).
 * Walks [toDisplaySegments] so the produced string is char-for-char identical
 * to the one follow/'s ScriptIndex indexes.
 */
fun ParsedScript.toAnnotatedString(): AnnotatedString = buildAnnotatedString {
    toDisplaySegments().forEach { seg ->
        // List bullets/numbers, task boxes and quote bars: dimmed, never spoken.
        if (seg.marker) {
            withStyle(SpanStyle(color = StageColor)) { append(seg.text) }
            return@forEach
        }
        when (seg.kind) {
            ParaKind.RULE -> withStyle(SpanStyle(color = StageColor)) { append(seg.text) }
            ParaKind.HEADING -> {
                // Below body size, grey and semibold: a heading labels what
                // follows and is never read aloud. A big heading could fill
                // the screen below the eyeline and hide the next words to read
                // (device report).
                val size = when (seg.level) {
                    1 -> 0.8f
                    else -> 0.72f
                }.em
                withStyle(
                    SpanStyle(fontSize = size, fontWeight = FontWeight.SemiBold, color = HeadingColor),
                ) {
                    append(seg.text)
                }
            }
            // Callout title (`> [!tip] Title`): a dimmed label, never spoken.
            ParaKind.CALLOUT -> withStyle(
                SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, color = StageColor),
            ) {
                append(seg.text)
            }
            ParaKind.BODY, ParaKind.LIST_ITEM, ParaKind.QUOTE -> withStyle(
                SpanStyle(
                    fontWeight = if (seg.bold) FontWeight.Bold else null,
                    fontStyle = if (seg.italic) FontStyle.Italic else null,
                    color = if (seg.stage) StageColor else Color.Unspecified,
                    background = if (seg.highlight) HighlightBackground else Color.Unspecified,
                ),
            ) {
                append(seg.text)
            }
        }
    }
}
