package app.wanki.ink

import kotlin.math.hypot

/** Holding the pen still at the end of a stroke turns it into a clean shape ([Shapes]). */
object StraightLine {
    const val HOLD_MS = 500L

    /** Distance between the points of a generated shape, world units. */
    const val STEP = 8f

    /**
     * True when the stroke is at least [minLength] long and the pen has stayed within [slop] of its last point
     * for [HOLD_MS] by [nowMs] (same clock as the points' times). A still pen sends no points, so the stillness
     * counts from the first point of the trailing run near the last one.
     */
    fun isHeld(points: List<InkPoint>, nowMs: Long, slop: Float, minLength: Float): Boolean {
        val last = points.lastOrNull() ?: return false
        var length = 0f
        for (i in 1 until points.size) length += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        if (length < minLength) return false
        var start = points.lastIndex
        while (start > 0 && hypot(points[start - 1].x - last.x, points[start - 1].y - last.y) <= slop) start--
        return nowMs - points[start].timeMs >= HOLD_MS
    }
}
