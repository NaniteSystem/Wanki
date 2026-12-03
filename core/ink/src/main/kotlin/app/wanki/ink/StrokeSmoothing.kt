package app.wanki.ink

import kotlin.math.hypot

/** How much the hand's tremor is taken out of a stroke. [reach]: how far (dp on screen) a point may be moved for it. */
enum class Smoothing(internal val passes: Int, val reach: Float) {
    OFF(0, 0f), WEAK(3, 1f), MEDIUM(10, 2.5f), STRONG(30, 6f),
}

/** Smooths the points of a finished stroke. Pure. */
object StrokeSmoothing {
    /**
     * [points] with every inner point drawn towards its neighbours, several times over, and never farther than [limit] (in the
     * points' units) from where it was. The ends, the number of points and their times, tilt and orientation stay; the
     * pressure is smoothed the same way.
     */
    fun smooth(points: List<InkPoint>, level: Smoothing, limit: Float): List<InkPoint> {
        if (level == Smoothing.OFF || points.size < 3 || !(limit > 0f)) return points
        val n = points.size
        var x = FloatArray(n) { points[it].x }
        var y = FloatArray(n) { points[it].y }
        val hasPressure = points.none { it.pressure.isNaN() }
        var p = FloatArray(n) { points[it].pressure }
        repeat(level.passes) {
            x = pass(x)
            y = pass(y)
            if (hasPressure) p = pass(p)
        }
        return List(n) { i ->
            val o = points[i]
            var dx = x[i] - o.x
            var dy = y[i] - o.y
            val d = hypot(dx, dy)
            if (d > limit) {
                dx *= limit / d
                dy *= limit / d
            }
            o.copy(x = o.x + dx, y = o.y + dy, pressure = if (hasPressure) p[i].coerceIn(0f, 1f) else o.pressure)
        }
    }

    private fun pass(v: FloatArray): FloatArray =
        FloatArray(v.size) { i -> if (i == 0 || i == v.lastIndex) v[i] else v[i] / 2 + (v[i - 1] + v[i + 1]) / 4 }
}
