package dev.metzook.teleprompter.ui.prompter

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.metzook.teleprompter.ui.theme.Prompter
import kotlin.math.exp
import kotlinx.coroutines.flow.StateFlow

/** Rise fast enough to catch a syllable, fall slowly enough not to flicker. */
private const val ATTACK_SEC = 0.06f
private const val RELEASE_SEC = 0.45f

/**
 * ぺらぺら as the listening light: grey kana that fill with yellow from the
 * left as the mic level rises. The engine reports a level per 100 ms chunk;
 * here it is smoothed per frame with a fast attack and a slow release, so the
 * fill moves like a meter needle instead of stepping 10 times a second.
 * Only the draw phase reads the smoothed value, so it never recomposes.
 */
@Composable
fun ListeningKana(level: StateFlow<Float>, modifier: Modifier = Modifier) {
    var shown by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(level) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1e9f).coerceIn(0f, 0.1f)
            last = now
            val target = level.value
            val tau = if (target > shown) ATTACK_SEC else RELEASE_SEC
            shown += (target - shown) * (1f - exp(-dt / tau))
        }
    }
    val style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, letterSpacing = 0.08.em)
    Box(modifier.semantics { contentDescription = "Listening" }) {
        Text("ぺらぺら", style = style, color = Prompter.KanaOff)
        Text(
            "ぺらぺら",
            style = style,
            color = Prompter.Hi,
            modifier = Modifier.drawWithContent {
                clipRect(right = size.width * shown) { this@drawWithContent.drawContent() }
            },
        )
    }
}
