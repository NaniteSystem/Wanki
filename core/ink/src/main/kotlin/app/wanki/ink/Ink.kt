package app.wanki.ink

enum class InkTool { UNKNOWN, STYLUS, FINGER, MOUSE }

/**
 * One input sample. Coordinates are in the canvas' own units (usually px).
 * Optional channels use NaN when the device does not report them.
 */
data class InkPoint(
    val x: Float,
    val y: Float,
    /** Milliseconds since the start of the drawing (not of the stroke). */
    val timeMs: Long,
    /** 0..1 */
    val pressure: Float = Float.NaN,
    /** Radians from perpendicular, 0..π/2. */
    val tiltRadians: Float = Float.NaN,
    /** Radians, 0..2π. */
    val orientationRadians: Float = Float.NaN,
)

/**
 * What a stroke is drawn with. Stored by its ordinal ([InkCodec]): new kinds go to the end. [PEN] is the fountain pen (its
 * width follows the pressure), [BALLPOINT] an even line.
 */
enum class BrushKind { PEN, MARKER, HIGHLIGHTER, BALLPOINT, BRUSH, PENCIL, CALLIGRAPHY;

    /** Its width or shade follows the pressure, so the sensitivity to it can be set. */
    val feelsPressure: Boolean get() = this == PEN || this == BRUSH || this == PENCIL || this == CALLIGRAPHY
    /** Its ends can be pointed. */
    val hasSharpness: Boolean get() = this == PEN || this == BRUSH
}

/** Stored by its ordinal ([InkCodec]): new styles go to the end. */
enum class LineStyle { SOLID, DASHED, DOTTED }

data class InkBrush(
    val kind: BrushKind = BrushKind.PEN,
    /** ARGB */
    val color: Int = 0xFF1A1A1A.toInt(),
    /** Width in canvas units. */
    val size: Float = 4f,
    val style: LineStyle = LineStyle.SOLID,
    /** How much the pressure changes the line, 0 (not at all) ..1, in steps of 1/100. */
    val pressure: Float = DEFAULT_PRESSURE,
    /** How pointed the ends are, 0 (blunt) ..1, in steps of 1/100. */
    val sharpness: Float = 0f,
    /** The direction of a flat nib: degrees clockwise from horizontal, 0..179; [AUTO_ANGLE]: the kind's own. */
    val angle: Int = AUTO_ANGLE,
) {
    /** How far from its points the stroke may paint: half of the widest the line can get (not only [size]). */
    val reach: Float
        get() = size / 2 * when {
            style != LineStyle.SOLID -> 2.5f
            kind == BrushKind.PENCIL -> 3.2f
            kind == BrushKind.BRUSH -> 1.8f
            kind == BrushKind.PEN && pressure != DEFAULT_PRESSURE -> 1.6f
            kind == BrushKind.CALLIGRAPHY -> 1.2f
            else -> 1f
        }

    /** The brush on a page turned by [radians] (clockwise on screen). */
    fun turned(radians: Float): InkBrush {
        if (angle < 0 || radians == 0f) return this
        return copy(angle = Math.floorMod(angle + Math.round(Math.toDegrees(radians.toDouble())).toInt(), 180))
    }

    companion object {
        const val DEFAULT_PRESSURE = 0.5f
        const val AUTO_ANGLE = -1
        val DEFAULT = InkBrush()
    }
}

data class InkStroke(
    val points: List<InkPoint>,
    val tool: InkTool = InkTool.UNKNOWN,
    val brush: InkBrush = InkBrush.DEFAULT,
    /** The clean shape the stroke was turned into ([Shapes]); null: it is as it was written. */
    val shape: ShapeKind? = null,
) {
    val startTimeMs: Long get() = points.firstOrNull()?.timeMs ?: 0
    val endTimeMs: Long get() = points.lastOrNull()?.timeMs ?: 0

    fun bounds(): InkRect? {
        if (points.isEmpty()) return null
        var x0 = Float.POSITIVE_INFINITY; var y0 = Float.POSITIVE_INFINITY
        var x1 = Float.NEGATIVE_INFINITY; var y1 = Float.NEGATIVE_INFINITY
        for (p in points) {
            if (p.x < x0) x0 = p.x; if (p.x > x1) x1 = p.x
            if (p.y < y0) y0 = p.y; if (p.y > y1) y1 = p.y
        }
        return InkRect(x0, y0, x1, y1)
    }
}

data class InkRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2
    fun union(o: InkRect) = InkRect(minOf(left, o.left), minOf(top, o.top), maxOf(right, o.right), maxOf(bottom, o.bottom))
    fun intersects(o: InkRect) = left <= o.right && o.left <= right && top <= o.bottom && o.top <= bottom
}

data class InkDrawing(val strokes: List<InkStroke>) {
    val durationMs: Long
        get() = if (strokes.isEmpty()) 0 else strokes.maxOf { it.endTimeMs } - strokes.minOf { it.startTimeMs }

    companion object {
        val EMPTY = InkDrawing(emptyList())
    }
}
