package app.wanki.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.pow

private fun linear(channel: Float): Double {
    val c = channel.toDouble()
    return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
}

/** WCAG relative luminance of an opaque sRGB colour, 0 (black) … 1 (white). */
fun relativeLuminance(c: Color): Double = 0.2126 * linear(c.red) + 0.7152 * linear(c.green) + 0.0722 * linear(c.blue)

/** WCAG contrast ratio, 1 … 21; body text needs at least 4.5. */
fun contrastRatio(a: Color, b: Color): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}
