package dev.metzook.teleprompter.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.metzook.teleprompter.ui.theme.Marker

/*
 * The Marker building blocks. Screens use these instead of raw Material
 * widgets so the look lives here and in ui/theme. Grouping is a flat soft
 * panel, never an outline or a shadow; the main action is an ink pill.
 */

object Spacing {
    val screen = 24.dp
    val block = 20.dp
    val line = 8.dp
}

private val Pill = RoundedCornerShape(28.dp)
private val PanelShape = RoundedCornerShape(22.dp)

/** The name, set as a wordmark. */
@Composable
fun Wordmark(modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.headlineSmall) {
    Text("perapera", style = style, color = Marker.colors.fg, modifier = modifier)
}

/** Step position as a row of dashes; the steps done so far are inked. */
@Composable
fun StepBars(count: Int, index: Int, modifier: Modifier = Modifier) {
    val c = Marker.colors
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { i ->
            Box(
                Modifier
                    .height(4.dp)
                    .width(28.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (i <= index) c.fg else c.rule),
            )
        }
    }
}

@Composable
fun Headline(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.headlineLarge,
        color = Marker.colors.fg,
        modifier = modifier.padding(bottom = 16.dp),
    )
}

enum class Tone { Normal, Muted, Error }

@Composable
fun Line(
    text: String,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Muted,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
) {
    Text(
        text,
        style = style,
        color = when (tone) {
            Tone.Normal -> Marker.colors.fg
            Tone.Muted -> Marker.colors.mute
            Tone.Error -> MaterialTheme.colorScheme.error
        },
        modifier = modifier.padding(vertical = 4.dp),
    )
}

/** The screen's main action: a full-width ink pill, one per screen. */
@Composable
fun PrimaryAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val c = Marker.colors
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = Pill,
        colors = ButtonDefaults.buttonColors(
            containerColor = c.button,
            contentColor = c.onButton,
            disabledContainerColor = c.rule,
            disabledContentColor = c.mute,
        ),
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** An action inside the content, below the line it belongs to. */
@Composable
fun InlineAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Marker.colors
    Button(
        onClick = onClick,
        shape = Pill,
        colors = ButtonDefaults.buttonColors(containerColor = c.soft, contentColor = c.fg),
        modifier = modifier.padding(vertical = 6.dp).heightIn(min = 44.dp),
    ) { Text(text, style = MaterialTheme.typography.titleMedium) }
}

/** The quieter alternative to the primary action: plain ink text. */
@Composable
fun SecondaryAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = Marker.colors.fg)
    }
}

/**
 * A tappable option. With [checked] it shows a check (multi-select);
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
    val c = Marker.colors
    val on = checked == true
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (on) c.hi else c.soft)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked != null) {
            Icon(
                MarkerIcons.Check,
                contentDescription = null,
                tint = if (on) c.onHi else Color.Transparent,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = if (on) c.onHi else c.fg,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.bodyMedium, color = if (on) c.onHi else c.mute)
        }
    }
}

/** A thin bar: determinate when [fraction] is known, a short pulse-free stub otherwise. */
@Composable
fun Progress(fraction: Float?, modifier: Modifier = Modifier) {
    val c = Marker.colors
    Box(
        modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(c.rule)
            .drawBehind {
                if (fraction != null) {
                    drawRect(c.fg, size = Size(size.width * fraction.coerceIn(0f, 1f), size.height))
                }
            },
    )
}

/** "Français ……… 38 %" over a thin bar: a download in progress. */
@Composable
fun DownloadLine(label: String, value: String?, fraction: Float?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = Marker.colors.mute, modifier = Modifier.weight(1f))
            if (value != null) {
                Text(value, style = MaterialTheme.typography.bodyMedium, color = Marker.colors.mute)
            }
        }
        Progress(fraction)
    }
}

/** Groups a few lines and actions as one block with the standard gap below. */
@Composable
fun Block(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = Spacing.block)) { content() }
}

/**
 * On: an ink track in both themes (light ink on charcoal). Yellow stays for
 * the one selected thing per screen, and a settings page has many switches.
 */
@Composable
fun MarkerSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true) {
    val c = Marker.colors
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedTrackColor = c.fg,
            checkedThumbColor = c.bg,
            checkedBorderColor = Color.Transparent,
            uncheckedTrackColor = c.rule,
            uncheckedThumbColor = if (c.dark) c.mute else Color.White,
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

/** A small muted name above a [Panel]. */
@Composable
fun GroupLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = Marker.colors.mute,
        modifier = modifier.padding(start = 4.dp, top = 18.dp, bottom = 6.dp),
    )
}

/**
 * One flat soft panel; its rows are separated by inset hairlines. The rule
 * colour shows through 1 dp gaps between rows, so a row that isn't composed
 * leaves no stray divider.
 */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = Marker.colors
    Box(
        modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(c.soft)
            .padding(horizontal = 18.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().background(c.rule),
            verticalArrangement = Arrangement.spacedBy(1.dp),
            content = content,
        )
    }
}

/** A row in a [Panel]: label, an optional muted value, then any trailing control. */
@Composable
fun PanelRow(
    label: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    detail: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    val c = Marker.colors
    Row(
        modifier
            .fillMaxWidth()
            .background(c.soft)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 52.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = MaterialTheme.typography.titleMedium.lineHeight), color = c.fg)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = c.mute)
            }
        }
        if (value != null) {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = c.mute,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp).widthIn(max = 200.dp),
            )
        }
        trailing?.invoke(this)
    }
}

/**
 * Text with the highlighter stroke behind it, per line: the lower part of the
 * line on a light ground (a pen swipe), the whole line with ink text on dark,
 * where a half-band would sit under light text.
 */
@Composable
fun HighlightedText(
    text: String,
    style: TextStyle,
    on: Boolean,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    val c = Marker.colors
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text,
        style = style,
        color = if (on && c.dark) c.onHi else c.fg,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout = it },
        modifier = modifier.drawBehind {
            val l = layout
            if (!on || l == null) return@drawBehind
            val pad = (if (c.dark) 6 else 4).dp.toPx()
            for (i in 0 until l.lineCount) {
                val top = l.getLineTop(i)
                val h = l.getLineBottom(i) - top
                val left = l.getLineLeft(i) - pad
                val right = l.getLineRight(i) + pad
                if (c.dark) {
                    drawRoundRect(
                        c.hi,
                        topLeft = Offset(left, top + h * 0.04f),
                        size = Size(right - left, h * 0.92f),
                        cornerRadius = CornerRadius(6.dp.toPx()),
                    )
                } else {
                    drawRect(c.hi, topLeft = Offset(left, top + h * 0.38f), size = Size(right - left, h * 0.54f))
                }
            }
        },
    )
}

/** One way to add a script: an icon, what it does, and the one detail it needs. */
data class AddOption(
    val icon: ImageVector,
    val title: String,
    val detail: String? = null,
    val onClick: () -> Unit,
)

/** The ways to add a script, as one panel. Rows come from [scriptSources]. */
@Composable
fun OptionPanel(options: List<AddOption>, modifier: Modifier = Modifier) {
    val c = Marker.colors
    Panel(modifier) {
        for (o in options) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(c.soft)
                    .clickable(role = Role.Button, onClick = o.onClick)
                    .padding(vertical = 15.dp),
            ) {
                Icon(o.icon, contentDescription = null, tint = c.fg, modifier = Modifier.padding(top = 1.dp).size(24.dp))
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(o.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp, lineHeight = 25.sp), color = c.fg)
                    if (o.detail != null) {
                        Text(o.detail, style = MaterialTheme.typography.bodyMedium, color = c.mute, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}
