package dev.metzook.teleprompter.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/*
 * Line icons from the Marker mockup (docs/design/round2/index.html, `P`):
 * 24 × 24, 1.8 stroke, round caps. Drawn in black and tinted by Icon, so
 * they take the content colour like Material icons do.
 */

private fun circle(cx: Float, cy: Float, r: Float) =
    "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float) =
    "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 ${-r} ${r}" +
        "h${-(w - 2 * r)}a$r $r 0 0 1 ${-r} ${-r}v${-(h - 2 * r)}a$r $r 0 0 1 $r ${-r}z"

private fun icon(name: String, vararg paths: String, filled: Boolean = false): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        for (d in paths) {
            val nodes = PathParser().parsePathString(d).toNodes()
            if (filled) {
                addPath(nodes, fill = SolidColor(Color.Black))
            } else {
                addPath(
                    nodes,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }
    }.build()

object MarkerIcons {
    val Gear = icon(
        "gear",
        circle(12f, 12f, 3f),
        "M12 2.8v2.4M12 18.8v2.4M2.8 12h2.4M18.8 12h2.4M5.5 5.5l1.7 1.7M16.8 16.8l1.7 1.7" +
            "M5.5 18.5l1.7-1.7M16.8 7.2l1.7-1.7",
        circle(12f, 12f, 6.6f),
    )
    val Plus = icon("plus", "M12 5v14M5 12h14")
    val Paste = icon("paste", rect(5.5f, 4.5f, 13f, 16.5f, 2f), "M9 3.5h6v3H9z")
    val File = icon("file", "M7 3h7l4 4v14H7z", "M14 3v4h4")
    val Folder = icon("folder", "M3 7a1 1 0 0 1 1-1h5l2 2h9a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1z")
    val Pen = icon("pen", "M4 20l4.2-1L19 8.2 15.8 5 5 15.8z")
    val Mic = icon("mic", rect(9f, 3f, 6f, 11f, 3f), "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21")
    val Restart = icon("restart", "M4.5 12a7.5 7.5 0 1 0 2.2-5.3", "M4.5 4.5v4h4")
    val Close = icon("close", "M6 6l12 12M18 6L6 18")
    /** Left-right mirror; the mockup's dashed axis as short strokes. */
    val Mirror = icon("mirror", "M12 3v2M12 8v2M12 13v2M12 18v2", "M9 7l-5 5 5 5zM15 7l5 5-5 5z")
    /** Upside-down flip: [Mirror] turned a quarter. */
    val Flip = icon("flip", "M3 12h2M8 12h2M13 12h2M18 12h2", "M7 9l5-5 5 5zM7 15l5 5 5-5z")
    val Frame = icon("frame", "M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5")
    val Rotate = icon("rotate", rect(3f, 8f, 13f, 13f, 2f), "M13 3.5a7 7 0 0 1 7 7M20 10.5l1.5-2M20 10.5l-2.2-1")
    val Timer = icon("timer", circle(12f, 13.5f, 7f), "M12 10v3.5l2.5 2M10 3h4")
    val Back = icon("back", "M15 5l-7 7 7 7")
    val Check = icon("check", "M5 12.5l4.5 4.5L19 7.5")
    val Play = icon("play", "M7 4.5v15L19.5 12z", filled = true)
}
