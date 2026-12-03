package app.wanki.ink

/** In which order strokes are painted: highlighters lie under all other ink, otherwise as written. Pure. */
object PaintOrder {
    /** [strokes] in that order; the same list when it already is. */
    fun of(strokes: List<InkStroke>): List<InkStroke> {
        var other = false
        for (s in strokes) {
            if (s.brush.kind != BrushKind.HIGHLIGHTER) other = true
            else if (other) {
                val (under, over) = strokes.partition { it.brush.kind == BrushKind.HIGHLIGHTER }
                return under + over
            }
        }
        return strokes
    }
}

/** The shade of a pencil held at a tilt: the flatter it lies, the paler (and wider) its line. Pure. */
object PencilShade {
    private const val UPRIGHT = 0.5f
    private const val FLAT = 1.1f
    private const val PALEST = 0.45f

    /** The share of the pencil's opacity left at [tiltRadians] (0 = upright); NaN: the device does not tell. */
    fun opacity(tiltRadians: Float): Float {
        if (tiltRadians.isNaN()) return 1f
        val f = ((tiltRadians - UPRIGHT) / (FLAT - UPRIGHT)).coerceIn(0f, 1f)
        return 1f - f * (1f - PALEST)
    }

    /** [color] as the pencil leaves it at [tiltRadians]. */
    fun color(color: Int, tiltRadians: Float): Int {
        val a = Math.round((color ushr 24) * opacity(tiltRadians)).coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (a shl 24)
    }
}
