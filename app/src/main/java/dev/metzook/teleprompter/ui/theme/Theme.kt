package dev.metzook.teleprompter.ui.theme

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.metzook.teleprompter.R

/*
 * "Marker" (docs/design/round2, direction B): ink on white or warm charcoal,
 * soft tinted panels instead of outlines, and one highlighter yellow that
 * marks only what is on or selected. Yellow never colours body text.
 * The prompter's reading surface has its own fixed palette ([Prompter]):
 * pure black in both themes.
 */

@Immutable
data class MarkerColors(
    val bg: Color,
    val fg: Color,
    val mute: Color,
    val rule: Color,
    val soft: Color,
    val hi: Color,
    val onHi: Color,
    val button: Color,
    val onButton: Color,
    val dark: Boolean,
)

val LightMarker = MarkerColors(
    bg = Color(0xFFFFFFFF),
    fg = Color(0xFF1C1B17),
    mute = Color(0xFF76726A),
    rule = Color(0xFFE8E6DF),
    soft = Color(0xFFF4F3EE),
    hi = Color(0xFFFFE14A),
    onHi = Color(0xFF1C1B17),
    button = Color(0xFF1C1B17),
    onButton = Color(0xFFFFFFFF),
    dark = false,
)

val DarkMarker = MarkerColors(
    bg = Color(0xFF1A1915),
    fg = Color(0xFFF3F1EA),
    mute = Color(0xFFA29D92),
    rule = Color(0xFF2E2D28),
    soft = Color(0xFF25241F),
    hi = Color(0xFFFFE14A),
    onHi = Color(0xFF1C1B17),
    button = Color(0xFFF3F1EA),
    onButton = Color(0xFF1A1915),
    dark = true,
)

/** The prompter: black glass in both themes, so the paused panel never flashes a rig. */
object Prompter {
    val Black = Color(0xFF000000)
    val Text = Color(0xFFFFFFFF)
    /** Read text above the eyeline. */
    val Dim = Color(0xFF5C5C5C)
    val Heading = Color(0xFF7A7A7A)
    val Mute = Color(0xFF8A8A8A)
    val Label = Color(0xFFD8D8D8)
    val Panel = Color(0xFF1F1E1A)
    val Track = Color(0xFF34332D)
    val Tick = Color(0xFF6A6A6A)
    val Tile = Color(0xFF2C2B26)
    val Rule = Color(0xFF34332D)
    /** Unlit kana of the listening light. */
    val KanaOff = Color(0xFF4A4A4A)
    /** The eyeline, the listening light and the play button: nothing else. */
    val Hi = Color(0xFFFFE14A)
    val OnHi = Color(0xFF1C1B17)
}

private val LocalMarker = staticCompositionLocalOf { LightMarker }

/** Marker tokens for the current theme. */
object Marker {
    val colors: MarkerColors
        @Composable @ReadOnlyComposable
        get() = LocalMarker.current
}

/** Interface face: rounded, with the kana in the same family (SIL OFL). */
val ZenMaru = FontFamily(
    Font(R.font.zen_maru_gothic_medium, FontWeight.Normal),
    Font(R.font.zen_maru_gothic_medium, FontWeight.Medium),
    Font(R.font.zen_maru_gothic_bold, FontWeight.SemiBold),
    Font(R.font.zen_maru_gothic_bold, FontWeight.Bold),
    Font(R.font.zen_maru_gothic_black, FontWeight.Black),
)

@OptIn(ExperimentalTextApi::class)
private fun atkinson(weight: Int, italic: Boolean) = Font(
    if (italic) R.font.atkinson_hyperlegible_next_italic else R.font.atkinson_hyperlegible_next,
    FontWeight(weight),
    if (italic) FontStyle.Italic else FontStyle.Normal,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/**
 * Reading face: Atkinson Hyperlegible Next (SIL OFL), drawn for low-vision
 * readers; it keeps 1/l/I and 0/O apart at 2 m. A variable font, pinned per weight.
 */
val Atkinson = FontFamily(
    listOf(400, 500, 600, 700, 800).flatMap { w -> listOf(atkinson(w, false), atkinson(w, true)) },
)

private fun zen(size: Int, weight: FontWeight, line: Float = 1.3f, track: Float = 0f) = TextStyle(
    fontFamily = ZenMaru,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = (size * line).sp,
    letterSpacing = track.em,
)

private val MarkerType = Typography(
    displayLarge = zen(64, FontWeight.Black, 1f, -0.02f),
    displayMedium = zen(44, FontWeight.Black, 1.05f, -0.02f),
    displaySmall = zen(36, FontWeight.Black, 1.1f, -0.01f),
    headlineLarge = zen(32, FontWeight.Black, 1.2f),
    headlineMedium = zen(28, FontWeight.Black, 1.2f),
    headlineSmall = zen(26, FontWeight.Black, 1f, -0.01f),
    titleLarge = zen(21, FontWeight.Bold, 1.3f),
    titleMedium = zen(17, FontWeight.Bold, 1.35f),
    titleSmall = zen(15, FontWeight.Bold, 1.35f),
    bodyLarge = zen(17, FontWeight.Medium, 1.5f),
    bodyMedium = zen(15, FontWeight.Medium, 1.45f),
    bodySmall = zen(14, FontWeight.Medium, 1.4f),
    labelLarge = zen(17, FontWeight.Bold, 1.2f),
    labelMedium = zen(15, FontWeight.Medium, 1.2f),
    labelSmall = zen(13, FontWeight.Bold, 1.2f),
)

private fun MarkerColors.toMaterial() = if (dark) {
    darkColorScheme(
        primary = button, onPrimary = onButton,
        primaryContainer = soft, onPrimaryContainer = fg,
        secondary = mute, onSecondary = bg,
        secondaryContainer = rule, onSecondaryContainer = fg,
        tertiary = hi, onTertiary = onHi,
        background = bg, onBackground = fg,
        surface = bg, onSurface = fg,
        surfaceVariant = soft, onSurfaceVariant = mute,
        surfaceContainerLowest = bg, surfaceContainerLow = soft,
        surfaceContainer = soft, surfaceContainerHigh = soft, surfaceContainerHighest = rule,
        surfaceBright = soft, surfaceDim = bg,
        outline = mute, outlineVariant = rule,
        inverseSurface = fg, inverseOnSurface = bg,
        error = Color(0xFFFF8A7A), onError = Color(0xFF1C1B17),
    )
} else {
    lightColorScheme(
        primary = button, onPrimary = onButton,
        primaryContainer = soft, onPrimaryContainer = fg,
        secondary = mute, onSecondary = bg,
        secondaryContainer = rule, onSecondaryContainer = fg,
        tertiary = hi, onTertiary = onHi,
        background = bg, onBackground = fg,
        surface = bg, onSurface = fg,
        surfaceVariant = soft, onSurfaceVariant = mute,
        surfaceContainerLowest = bg, surfaceContainerLow = soft,
        surfaceContainer = soft, surfaceContainerHigh = bg, surfaceContainerHighest = rule,
        surfaceBright = bg, surfaceDim = soft,
        outline = mute, outlineVariant = rule,
        inverseSurface = fg, inverseOnSurface = bg,
        error = Color(0xFFB3261E), onError = Color.White,
    )
}

/** Follows the system light/dark setting. */
@Composable
fun TeleprompterTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) DarkMarker else LightMarker
    // System-bar icons follow the theme, also when the system switches it
    // while the app runs (uiMode is a handled config change, so the activity
    // isn't recreated and its edge-to-edge setup doesn't run again).
    val activity = LocalActivity.current
    val view = LocalView.current
    DisposableEffect(colors.dark, activity) {
        activity?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !colors.dark
                isAppearanceLightNavigationBars = !colors.dark
            }
        }
        onDispose { }
    }
    CompositionLocalProvider(LocalMarker provides colors) {
        MaterialTheme(colorScheme = colors.toMaterial(), typography = MarkerType, content = content)
    }
}
