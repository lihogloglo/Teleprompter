package dev.metzook.teleprompter.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/*
 * Small building blocks for the setup screens (and any screen that wants
 * them). They read colours, type and shapes from MaterialTheme only, so the
 * coming visual redesign restyles them here and in ui/theme, not per screen.
 */

object Spacing {
    val screen = 24.dp
    val block = 20.dp
    val line = 8.dp
}

private val ChoiceShape = RoundedCornerShape(12.dp)

/** Step position as a row of short bars; the current one is longer. */
@Composable
fun StepBars(count: Int, index: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { i ->
            Box(
                Modifier
                    .height(4.dp)
                    .width(if (i == index) 24.dp else 12.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        if (i <= index) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant,
                    ),
            )
        }
    }
}

@Composable
fun Headline(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.padding(bottom = Spacing.block),
    )
}

enum class Tone { Normal, Muted, Error }

@Composable
fun Line(text: String, modifier: Modifier = Modifier, tone: Tone = Tone.Muted) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = when (tone) {
            Tone.Normal -> MaterialTheme.colorScheme.onBackground
            Tone.Muted -> MaterialTheme.colorScheme.onSurfaceVariant
            Tone.Error -> MaterialTheme.colorScheme.error
        },
        modifier = modifier.padding(vertical = 4.dp),
    )
}

/** The screen's main action: full width, one per screen. */
@Composable
fun PrimaryAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) { Text(text) }
}

/** An action inside the content, below the line it belongs to. */
@Composable
fun InlineAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = onClick, modifier = modifier.padding(vertical = 4.dp)) { Text(text) }
}

/** The quieter alternative to the primary action. */
@Composable
fun SecondaryAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = onClick, modifier = modifier) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A tappable option. With [checked] it shows a checkbox (multi-select);
 * without, it's a plain choice that acts when tapped.
 */
@Composable
fun ChoiceRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    checked: Boolean? = null,
    trailing: String? = null,
    enabled: Boolean = true,
) {
    val selected = checked == true
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(ChoiceShape)
            .background(
                if (selected) MaterialTheme.colorScheme.surfaceVariant
                else MaterialTheme.colorScheme.surface,
            )
            .border(
                BorderStroke(
                    if (selected) 2.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceVariant,
                ),
                ChoiceShape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked != null) {
            Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
            Spacer(Modifier.width(12.dp))
        }
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(
                trailing,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Determinate when [fraction] is known, indeterminate otherwise. */
@Composable
fun Progress(fraction: Float?, modifier: Modifier = Modifier) {
    if (fraction == null) {
        LinearProgressIndicator(modifier.fillMaxWidth().padding(vertical = 6.dp))
    } else {
        LinearProgressIndicator(
            progress = { fraction },
            modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
        )
    }
}

/** Groups a few lines and actions as one block with the standard gap below. */
@Composable
fun Block(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = Spacing.block)) { content() }
}
