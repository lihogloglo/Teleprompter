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
private val AccentColor = Color(0xFFFFC24B)
private val HighlightBackground = Color(0x40FFC24B)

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
                // Barely above body size: the accent colour and weight mark a
                // heading. A big heading could fill the screen below the
                // eyeline and hide the next words to read (device report).
                val size = when (seg.level) {
                    1 -> 1.15f
                    2 -> 1.08f
                    else -> 1f
                }.em
                withStyle(
                    SpanStyle(fontSize = size, fontWeight = FontWeight.Bold, color = AccentColor),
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
