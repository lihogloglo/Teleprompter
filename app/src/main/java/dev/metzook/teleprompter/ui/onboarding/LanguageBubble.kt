package dev.metzook.teleprompter.ui.onboarding

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.metzook.teleprompter.ui.theme.Marker

/*
 * The language step as two hand-drawn speech bubbles, staggered like a
 * conversation (docs/design/round2/index.html, `bubble()`): a wobbly pencil
 * outline traced twice, the second trace faint and offset, and a ragged
 * highlighter swipe under the greeting of each chosen language.
 */

/** One wobbly bubble in a 300 × 130 box, tail bottom-left. */
private const val BUBBLE =
    "M26 9 C92 4 208 6 272 10 C289 12 295 23 294 45 C293 69 295 84 291 96 C288 107 278 110 260 110 " +
        "L122 111 C101 111 82 110 68 111 L42 127 L50 111 C30 111 13 109 9 97 C4 80 5 51 7 31 C9 15 15 10 26 9 Z"
private const val BOX_W = 300f
private const val BOX_H = 130f

/** A ragged highlighter swipe; its bounds are x 10.5–186, y 22–62. */
private const val SWIPE =
    "M18 29 C50 24 120 26 170 22 C179 22 185 27 179 33 C186 38 183 46 177 49 C184 54 175 60 166 59 " +
        "C120 61 60 58 22 62 C13 62 11 56 16 52 C10 48 11 40 17 37 C11 34 12 29 18 29 Z"
private const val SWIPE_X0 = 10.5f
private const val SWIPE_X1 = 186f
private const val SWIPE_Y0 = 22f
private const val SWIPE_Y1 = 62f

private fun parse(d: String): Path = PathParser().parsePathString(d).toPath()

/**
 * A language as a speech bubble. [reply] mirrors the outline so the tail sits
 * bottom-right, like the other side of a conversation; the text stays put.
 */
@Composable
fun LanguageBubble(
    greeting: String,
    name: String,
    detail: String?,
    selected: Boolean,
    reply: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Marker.colors
    val bubble = remember { parse(BUBBLE) }
    val swipe = remember { parse(SWIPE) }
    Column(
        modifier
            .heightIn(min = 128.dp)
            .toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .drawBehind {
                // Scale the outline to the bubble's size, not its stroke.
                val m = Matrix()
                if (reply) {
                    m.translate(size.width, 0f)
                    m.scale(-size.width / BOX_W, size.height / BOX_H)
                } else {
                    m.scale(size.width / BOX_W, size.height / BOX_H)
                }
                val line = Path().apply { addPath(bubble) }.also { it.transform(m) }
                val ghost = Path().apply { addPath(bubble) }.also {
                    // Second pencil pass: 1.2 × 1 box units off the first.
                    it.transform(m)
                    it.translate(androidx.compose.ui.geometry.Offset(1.2f * size.width / BOX_W, size.height / BOX_H))
                }
                drawPath(
                    ghost,
                    c.fg.copy(alpha = 0.3f),
                    style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawPath(
                    line,
                    c.fg,
                    style = Stroke((if (selected) 2.8 else 2.2).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
            // Text box inside the outline: clear of the wobble and of the tail.
            .padding(start = 30.dp, end = 26.dp, top = 22.dp, bottom = 34.dp),
    ) {
        Text(
            greeting,
            style = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, lineHeight = 35.sp, letterSpacing = (-0.01).sp),
            color = if (selected) c.onHi else c.fg,
            modifier = Modifier.drawBehind {
                if (!selected) return@drawBehind
                // The swipe overshoots the word a little, as a pen stroke does.
                val left = -14.dp.toPx()
                val right = size.width + 18.dp.toPx()
                val top = -3.dp.toPx()
                val bottom = size.height + 3.dp.toPx()
                val sx = (right - left) / (SWIPE_X1 - SWIPE_X0)
                val sy = (bottom - top) / (SWIPE_Y1 - SWIPE_Y0)
                val m = Matrix().apply {
                    translate(left - SWIPE_X0 * sx, top - SWIPE_Y0 * sy)
                    scale(sx, sy)
                }
                val p = Path().apply { addPath(swipe) }.also { it.transform(m) }
                drawPath(p, c.hi)
            },
        )
        Row(Modifier.padding(top = 10.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, color = c.mute)
            if (detail != null) {
                Spacer(Modifier.width(14.dp))
                Text(detail, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = MaterialTheme.typography.titleSmall.lineHeight), color = c.mute)
            }
        }
    }
}

/** How each language says hello in its bubble. */
fun greetingFor(lang: String, fallback: String): String = when (lang) {
    "fr" -> "Bonjour !"
    "en" -> "Hello!"
    else -> fallback
}
