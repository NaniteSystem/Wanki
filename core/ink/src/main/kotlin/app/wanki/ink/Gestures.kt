package app.wanki.ink

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pen gestures on handwritten pages (as in Nebo / MyScript Notes): scribbling back and forth
 * over strokes erases them, so there is no need to switch to the eraser. Pure.
 */
object Gestures {
    /** The least number of times a scratch-out turns back. */
    const val MIN_REVERSALS = 3
    /** Swings up and down look like «шшш»: they have to be more and denser than swings to the sides. */
    private const val MIN_REVERSALS_STEEP = 5
    /** A direction at least this much along the line of writing (the cosine) is a swing to the side. */
    private const val SIDEWAYS = 0.5f
    /** The distance between neighbouring swings, as a share of their length. */
    private const val DENSE_SIDEWAYS = 0.4f
    private const val DENSE_STEEP = 0.2f
    /** A turn back counts once the pen has gone back this share of the zigzag's length. */
    private const val TURN = 0.3f
    /** The path may be this much longer than its swings: loops and letters wander more. */
    private const val STRAIGHTNESS = 1.4f
    /** A swing of a quick zigzag takes no longer. */
    private const val SWING_MS = 400f
    private const val MIN_POINTS = 12
    private const val MIN_EXTENT = 8f
    /** A stroke goes when this share of its points is under the zigzag. */
    private const val COVERED = 0.6f
    /** This share of the zigzag must lie over what it erases: a small thing inside a big drawing stays. */
    private const val OVER = 0.3f

    /** A zigzag: the strip it covers ([hull], convex) and how far around it things count as covered. */
    private class Scratch(val hull: List<Vec>, val pad: Float, val reach: Float)

    /**
     * A scratch-out is a quick, dense zigzag: the pen turns back at least [MIN_REVERSALS] times, in swings of about the same
     * line, close to each other.
     */
    fun isScratchOut(stroke: InkStroke): Boolean = scratch(stroke) != null

    private fun scratch(stroke: InkStroke): Scratch? {
        val pts = stroke.points
        if (pts.size < MIN_POINTS) return null
        // the line of the swings: the mean of the directions, where there and back are the same direction
        var c2 = 0f
        var s2 = 0f
        var length = 0f
        for (i in 1 until pts.size) {
            val dx = pts[i].x - pts[i - 1].x
            val dy = pts[i].y - pts[i - 1].y
            val d = hypot(dx, dy)
            if (d == 0f) continue
            val a = 2 * atan2(dy, dx)
            c2 += d * cos(a)
            s2 += d * sin(a)
            length += d
        }
        val axis = atan2(s2, c2) / 2
        val ux = cos(axis)
        val uy = sin(axis)
        val u = FloatArray(pts.size) { pts[it].x * ux + pts[it].y * uy }
        val v = FloatArray(pts.size) { pts[it].y * ux - pts[it].x * uy }
        val along = u.max() - u.min()
        val across = v.max() - v.min()
        if (along < MIN_EXTENT) return null
        // swings: from one farthest point to the next
        var turns = 0
        var dir = 0
        var far = u[0]
        var swings = 0f
        var from = u[0]
        for (x in u) {
            when {
                dir == 0 -> if (abs(x - from) >= TURN * along) { dir = if (x > from) 1 else -1; far = x }
                (x - far) * dir > 0 -> far = x
                (far - x) * dir >= TURN * along -> {
                    turns++
                    swings += abs(far - from)
                    from = far
                    dir = -dir
                    far = x
                }
            }
        }
        swings += abs(far - from)
        val sideways = abs(ux) >= SIDEWAYS
        if (turns < if (sideways) MIN_REVERSALS else MIN_REVERSALS_STEEP) return null
        val spacing = across / (turns + 1)
        if (spacing > (swings / (turns + 1)) * if (sideways) DENSE_SIDEWAYS else DENSE_STEEP) return null
        if (length > swings * STRAIGHTNESS) return null
        if ((stroke.endTimeMs - stroke.startTimeMs) / (turns + 1f) > SWING_MS) return null
        val thin = min(along, across)
        return Scratch(Hull.of(pts.map { Vec(it.x, it.y) }), max(max(MIN_PAD, spacing / 2), thin * 0.15f), max(MIN_PAD, thin * 0.35f))
    }

    private const val MIN_PAD = 3f

    /** Strokes the scratch-out covers (indices into [strokes]); none when it lies mostly beside them. */
    fun scratchedStrokes(scratch: InkStroke, strokes: List<InkStroke>): List<Int> {
        val s = scratch(scratch) ?: return emptyList()
        val hit = strokes.indices.filter { i ->
            val t = strokes[i]
            if (t === scratch || t.points.isEmpty()) return@filter false
            t.points.count { Hull.near(s.hull, it.x, it.y, s.pad) } >= t.points.size * COVERED
        }
        val boxes = hit.mapNotNull { strokes[it].bounds() }
        val over = scratch.points.count { p ->
            boxes.any { p.x in it.left - s.reach..it.right + s.reach && p.y in it.top - s.reach..it.bottom + s.reach }
        }
        return if (over < scratch.points.size * OVER) emptyList() else hit
    }
}

/** Convex hulls. Pure. */
internal object Hull {
    /** The convex hull of [points] (the monotone chain), in order around. */
    fun of(points: List<Vec>): List<Vec> {
        val p = points.distinct().sortedWith(compareBy({ it.x }, { it.y }))
        if (p.size < 3) return p
        fun half(list: List<Vec>): ArrayList<Vec> {
            val h = ArrayList<Vec>()
            for (q in list) {
                while (h.size >= 2 && cross(h[h.size - 2], h[h.size - 1], q) <= 0f) h.removeAt(h.lastIndex)
                h += q
            }
            h.removeAt(h.lastIndex)
            return h
        }
        return half(p) + half(p.asReversed())
    }

    private fun cross(a: Vec, b: Vec, c: Vec) = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)

    /** Whether ([x], [y]) is inside [hull] or within [pad] of it. */
    fun near(hull: List<Vec>, x: Float, y: Float, pad: Float): Boolean {
        if (hull.isEmpty()) return false
        val p = Vec(x, y)
        var inside = hull.size >= 3
        for (i in hull.indices) {
            val a = hull[i]
            val b = hull[(i + 1) % hull.size]
            if (p.toSegment(a, b) <= pad) return true
            if (cross(a, b, p) < 0f) inside = false
        }
        return inside
    }
}
