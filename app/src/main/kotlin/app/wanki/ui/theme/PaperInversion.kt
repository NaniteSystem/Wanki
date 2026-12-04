package app.wanki.ui.theme

import kotlin.math.roundToInt

/** How pages look in the dark theme: light paper as in the light theme, or inverted (dark paper, light ink). */
enum class DarkPaper(val label: String) {
    LIGHT("Светлая"), INVERTED("Инвертированная");

    companion object {
        fun of(name: String): DarkPaper = entries.firstOrNull { it.name == name } ?: LIGHT
    }
}

/**
 * The «inverted» paper: lightness is turned over and hues are kept (blue ink stays blue, only lighter), as a «smart invert» does:
 * the colours are inverted, then their hue is turned by 180°. White paper becomes [DARK] grey, black ink [LIGHT] grey, so neither
 * glares. Pages are drawn as stored and through [MATRIX] (a colour filter of the canvas); the stroke being written, drawn by its
 * own surface past that filter, takes [invert] of its colour.
 */
object PaperInversion {
    /** What white paper becomes. */
    const val DARK = 0x1C
    /** What black ink becomes. */
    const val LIGHT = 0xEE

    // the hue rotation by 180° (feColorMatrix hueRotate, cos = -1, sin = 0); every row sums to 1, so grey stays grey
    private val hue = floatArrayOf(
        -0.574f, 1.430f, 0.144f,
        0.426f, 0.430f, 0.144f,
        0.426f, 1.430f, -0.856f,
    )

    /** A 4×5 colour matrix (android.graphics.ColorMatrix order, offsets in 0..255): out = LIGHT − k · hue · in. */
    val MATRIX: FloatArray = FloatArray(20).also { m ->
        val k = (LIGHT - DARK) / 255f
        for (r in 0 until 3) {
            for (c in 0 until 3) m[r * 5 + c] = -k * hue[r * 3 + c]
            m[r * 5 + 4] = LIGHT.toFloat()
        }
        m[18] = 1f
    }

    /** [argb] as [MATRIX] draws it; alpha is kept. */
    fun invert(argb: Int): Int {
        val a = argb ushr 24
        val rgb = intArrayOf(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF)
        val out = IntArray(3) { r ->
            (MATRIX[r * 5] * rgb[0] + MATRIX[r * 5 + 1] * rgb[1] + MATRIX[r * 5 + 2] * rgb[2] + MATRIX[r * 5 + 4]).roundToInt().coerceIn(0, 255)
        }
        return (a shl 24) or (out[0] shl 16) or (out[1] shl 8) or out[2]
    }

    /** Whether pages are drawn inverted: only in the dark theme, when chosen. */
    fun applies(dark: Boolean, paper: DarkPaper): Boolean = dark && paper == DarkPaper.INVERTED
}
