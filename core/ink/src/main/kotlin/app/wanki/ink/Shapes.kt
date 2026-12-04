package app.wanki.ink

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/** What a stroke held at its end became. Stored by its ordinal ([InkCodec]): new kinds go to the end. */
enum class ShapeKind { LINE, ARROW, CIRCLE, ELLIPSE, RECTANGLE, SQUARE, TRIANGLE, RHOMBUS, PENTAGON, HEXAGON, TRAPEZOID, POLYGON }

/**
 * A clean shape. [points]: the two ends of a line or an arrow (its tip last), the centre of a circle or an ellipse
 * ([rx], [ry], [angle] radians clockwise on screen), the corners of the others. Pure.
 */
data class Shape(val kind: ShapeKind, val points: List<Vec>, val rx: Float = 0f, val ry: Float = 0f, val angle: Float = 0f) {
    private val round: Boolean get() = kind == ShapeKind.CIRCLE || kind == ShapeKind.ELLIPSE
    private val open: Boolean get() = kind == ShapeKind.LINE || kind == ShapeKind.ARROW

    /** What a drag turns and scales the shape about. */
    val center: Vec
        get() = when {
            open || round -> points.first()
            else -> Vec(points.map { it.x }.average().toFloat(), points.map { it.y }.average().toFloat())
        }

    /**
     * The shape while the pen that made it is still down: it was at [from] when the shape appeared and is at [to] now. The
     * end of a line or an arrow follows it; the others scale and turn about their centre (a small turn does nothing, so a
     * shape that stands straight keeps standing straight while it is resized).
     */
    fun dragged(from: Vec, to: Vec): Shape {
        if (open) return copy(points = listOf(points.first(), points.last() + (to - from)))
        val c = center
        val a = from - c
        val b = to - c
        if (a.length < 1e-3f) return this
        val k = max(b.length / a.length, MIN_DRAG)
        val turn = atan2(a cross b, a dot b)
        val free = if (abs(turn) <= FREE_TURN) 0f else turn - (if (turn > 0) FREE_TURN else -FREE_TURN)
        if (round) return copy(rx = rx * k, ry = ry * k, angle = if (kind == ShapeKind.CIRCLE) angle else angle + free)
        return copy(points = points.map { c + (it - c).turned(free) * k })
    }

    /** The line to draw, corner to corner (many points for a round one; a closed shape ends where it starts). */
    fun outline(brushSize: Float = 4f): List<Vec> = when {
        kind == ShapeKind.LINE -> points
        kind == ShapeKind.ARROW -> {
            val (a, b) = points
            val back = a - b
            val head = min(back.length * 0.4f, (back.length * 0.2f).coerceIn(HEAD_MIN, HEAD_MAX) + brushSize * 1.5f)
            val arm = if (back.length < 1e-3f) Vec(0f, 0f) else back * (head / back.length)
            listOf(a, b, b + arm.turned(HEAD_ANGLE), b, b + arm.turned(-HEAD_ANGLE))
        }
        round -> {
            val n = max(24, ceil(2 * PI.toFloat() * max(rx, ry) / ROUND_STEP).toInt())
            val c = points.first()
            List(n + 1) { i ->
                // ends exactly where it starts
                val t = 2 * PI.toFloat() * (i % n) / n
                c + Vec(rx * cos(t), ry * sin(t)).turned(angle)
            }
        }
        else -> points + points.first()
    }

    /** The stroke [source] as this shape: its pen and mean pressure, the time spread over the outline until [endMs]. */
    fun stroke(source: InkStroke, endMs: Long): InkStroke {
        val first = source.points.first()
        val pressures = source.points.map { it.pressure }.filter { !it.isNaN() }
        val pressure = if (pressures.isEmpty()) Float.NaN else pressures.average().toFloat()
        val line = outline(source.brush.size)
        val at = ArrayList<Vec>()
        at += line.first()
        for (i in 1 until line.size) {
            val a = line[i - 1]
            val b = line[i]
            val d = (b - a).length
            if (d < 1e-3f) continue
            // the pen slows down at a corner, or the smoothing of the renderer would cut it
            val near = if (round || kind == ShapeKind.LINE) emptyList() else CORNER_STEPS.filter { it < d / 2 }
            for (s in near) at += a + (b - a) * (s / d)
            val n = ceil(d / StraightLine.STEP).toInt()
            for (k in 1 until n) (d * k / n).let { s -> if (near.isEmpty() || (s > near.last() && s < d - near.last())) at += a + (b - a) * (s / d) }
            for (s in near.asReversed()) at += a + (b - a) * ((d - s) / d)
            at += b
        }
        if (at.size == 1) at += line.last()
        val time = max(endMs, first.timeMs) - first.timeMs
        val points = at.mapIndexed { i, p -> InkPoint(p.x, p.y, first.timeMs + time * i / (at.size - 1), pressure) }
        return InkStroke(points, source.tool, source.brush, kind)
    }

    private companion object {
        const val MIN_DRAG = 0.1f
        /** 6°. */
        const val FREE_TURN = 0.105f
        const val HEAD_ANGLE = 0.5f
        const val HEAD_MIN = 10f
        const val HEAD_MAX = 36f
        const val ROUND_STEP = 6f
        val CORNER_STEPS = listOf(0.5f, 1f, 2f, 4f)
    }
}

/**
 * Recognises the shape a hand-drawn stroke was meant to be. Everything is measured against the size of the drawing, so a
 * shape is recognised at any zoom. Pure.
 */
object Shapes {
    /** A straight line may bow this much of its length, and wander this much longer than it. */
    private const val LINE_BOW = 0.15f
    private const val LINE_LENGTH = 1.4f
    /** The gap between the ends of a closed shape, as a share of its outline. */
    private const val CLOSED_GAP = 0.12f
    /** Corners: how far (of the drawing's diagonal) a stroke bends away before there is one, and how sharp it is. */
    private const val CORNER_BEND = 0.07f
    private const val CORNER_TURN = 25f
    /** Root mean square distances from the fitted shape, as a share of the square root of its area. */
    private const val ELLIPSE_ERROR = 0.09f
    private const val POLYGON_ERROR = 0.06f
    /** A drawing this much narrower than long encloses nothing. */
    private const val MIN_AREA = 0.02f
    private const val SNAP = 8f

    /** The shape of [points], null when there is none. [slop]: how far a pen held still wanders; smaller than [minExtent] is writing. */
    fun recognize(points: List<InkPoint>, slop: Float, minExtent: Float): Shape? {
        val path = withoutRest(points, slop)
        if (path.size < 3) return if (path.size == 2 && (path[1] - path[0]).length >= minExtent) Shape(ShapeKind.LINE, path) else null
        val length = length(path)
        val diag = diagonal(path)
        if (diag < minExtent) return null
        val closing = if (length < 1.6f * diag) null else closed(path, length)
        if (closing != null) closedShape(resample(closing, 128).dropLast(1), diag)?.let { return it }
        return line(path, length) ?: arrow(path, diag)
    }

    /** The stroke without the place where the pen was held still at its end. */
    private fun withoutRest(points: List<InkPoint>, slop: Float): List<Vec> {
        val last = points.lastOrNull()?.let { Vec(it.x, it.y) } ?: return emptyList()
        var start = points.lastIndex
        while (start > 0 && (Vec(points[start - 1].x, points[start - 1].y) - last).length <= slop) start--
        val out = ArrayList<Vec>()
        for (i in 0 until start) Vec(points[i].x, points[i].y).let { if (it != out.lastOrNull()) out += it }
        if (last != out.lastOrNull()) out += last
        return out
    }

    private fun length(p: List<Vec>): Float = (1 until p.size).sumOf { (p[it] - p[it - 1]).length.toDouble() }.toFloat()

    private fun diagonal(p: List<Vec>): Float = Vec(p.maxOf { it.x } - p.minOf { it.x }, p.maxOf { it.y } - p.minOf { it.y }).length

    // --- open shapes

    private fun line(p: List<Vec>, length: Float): Shape? {
        val a = p.first()
        val b = p.last()
        val chord = (b - a).length
        if (chord < 1e-3f || length > chord * LINE_LENGTH || p.any { it.toSegment(a, b) > chord * LINE_BOW }) return null
        return Shape(ShapeKind.LINE, listOf(a, b))
    }

    /** A shaft and a head in one stroke: tail, tip, one barb, (back over the tip,) the other. */
    private fun arrow(p: List<Vec>, diag: Float): Shape? {
        val v = simplify(p, 0.04f * diag)
        if (v.size !in 4..5) return null
        val tail = v[0]
        val tip = v[1]
        val shaft = tip - tail
        if (shaft.length < 0.4f * diag) return null
        // the shaft is straight
        val end = p.indices.minBy { (p[it] - tip).length }
        if (p.subList(0, end + 1).any { it.toSegment(tail, tip) > 0.1f * shaft.length }) return null
        if (v.size == 5 && (v[3] - tip).length > 0.2f * shaft.length) return null
        val barbs = listOf(v[2], v.last()).map { it - tip }
        if (barbs.any { it.length < 0.08f * shaft.length || it.length > 0.65f * shaft.length }) return null
        // both point back, on either side of the shaft
        val back = shaft * -1f
        if (barbs.any { angleBetween(it, back) !in 8f..80f }) return null
        if ((back cross barbs[0]) * (back cross barbs[1]) >= 0f) return null
        return Shape(ShapeKind.ARROW, listOf(tail, tip))
    }

    // --- closed shapes

    /** The closed outline of a stroke whose ends meet (a tail drawn past the start is cut off), else null. */
    private fun closed(p: List<Vec>, length: Float): List<Vec>? {
        var run = 0f
        var best = p.lastIndex
        for (i in 1 until p.size) {
            run += (p[i] - p[i - 1]).length
            if (run >= 0.75f * length && (p[i] - p[0]).length < (p[best] - p[0]).length) best = i
        }
        if ((p[best] - p[0]).length > CLOSED_GAP * length) return null
        return p.subList(0, best + 1) + p[0]
    }

    /** [n] + 1 points at equal distances along [p]. */
    private fun resample(p: List<Vec>, n: Int): List<Vec> {
        val step = length(p) / n
        val out = ArrayList<Vec>()
        out += p.first()
        var i = 1
        var at = p.first()
        var left = step
        while (i < p.size && out.size < n) {
            val d = (p[i] - at).length
            if (d < left || d == 0f) {
                left -= d
                at = p[i++]
            } else {
                at += (p[i] - at) * (left / d)
                out += at
                left = step
            }
        }
        while (out.size <= n) out += p.last()
        return out
    }

    private class Oval(val center: Vec, val rx: Float, val ry: Float, val angle: Float, val area: Float) {
        /** The root mean square distance of [p] from it, about. */
        fun error(p: List<Vec>): Float {
            var sum = 0f
            for (q in p) {
                val d = (q - center).turned(-angle)
                val r = sqrt((d.x / rx) * (d.x / rx) + (d.y / ry) * (d.y / ry))
                val e = (r - 1) * d.length / max(r, 1e-3f)
                sum += e * e
            }
            return sqrt(sum / p.size)
        }
    }

    /** The ellipse with the area, the centre and the second moments of the outline [p]. */
    private fun oval(p: List<Vec>): Oval? {
        // about the mean, or the moments of a far outline lose their precision
        val o = Vec(p.map { it.x }.average().toFloat(), p.map { it.y }.average().toFloat())
        var a = 0.0; var cx = 0.0; var cy = 0.0; var xx = 0.0; var yy = 0.0; var xy = 0.0
        for (i in p.indices) {
            val q = p[i] - o
            val r = p[(i + 1) % p.size] - o
            val c = (q.x * r.y - r.x * q.y).toDouble()
            a += c / 2
            cx += (q.x + r.x) * c / 6
            cy += (q.y + r.y) * c / 6
            xx += (q.x * q.x + q.x * r.x + r.x * r.x) * c / 12
            yy += (q.y * q.y + q.y * r.y + r.y * r.y) * c / 12
            xy += (q.x * r.y + 2 * q.x * q.y + 2 * r.x * r.y + r.x * q.y) * c / 24
        }
        if (abs(a) < 1e-6) return null
        cx /= a; cy /= a
        xx = xx / a - cx * cx; yy = yy / a - cy * cy; xy = xy / a - cx * cy
        val mean = (xx + yy) / 2
        val d = sqrt(((xx - yy) / 2) * ((xx - yy) / 2) + xy * xy)
        if (mean - d <= 0) return null
        return Oval(
            Vec(o.x + cx.toFloat(), o.y + cy.toFloat()), (2 * sqrt(mean + d)).toFloat(), (2 * sqrt(mean - d)).toFloat(),
            (atan2(2 * xy, xx - yy) / 2).toFloat(), abs(a).toFloat(),
        )
    }

    /** [p]: the outline, its last point is not the first one again. */
    private fun closedShape(p: List<Vec>, diag: Float): Shape? {
        val oval = oval(p) ?: return null
        if (oval.area < MIN_AREA * diag * diag) return null
        val size = sqrt(oval.area)
        val round = oval.error(p) / size
        val corners = corners(p, oval, diag)
        val polygon = if (corners.size in 3..6) sides(p, corners) else null
        val straight = polygon?.let { v -> sqrt(p.sumOf { q -> toOutline(q, v).let { (it * it).toDouble() } } / p.size).toFloat() / size }
        if (straight != null && straight < POLYGON_ERROR) {
            // many corners fit a wobbly circle too
            if (straight < round * (if (polygon.size <= 4) 1f else 0.8f)) return polygon(polygon)
        }
        return if (round < ELLIPSE_ERROR) ellipse(oval) else null
    }

    private fun ellipse(o: Oval): Shape {
        if (o.ry / o.rx > 0.85f) return sqrt(o.rx * o.ry).let { Shape(ShapeKind.CIRCLE, listOf(o.center), it, it) }
        return Shape(ShapeKind.ELLIPSE, listOf(o.center), o.rx, o.ry, o.angle + snap(deg(o.angle), 90f, 10f))
    }

    private fun toOutline(q: Vec, v: List<Vec>): Float = v.indices.minOf { q.toSegment(v[it], v[(it + 1) % v.size]) }

    /** Indices of the corners of the closed outline [p], in order. */
    private fun corners(p: List<Vec>, oval: Oval, diag: Float): List<Int> {
        // from the farthest point: it is a corner of anything that has corners
        val start = p.indices.maxBy { (p[it] - oval.center).length }
        val n = p.size
        val ring = List(n + 1) { p[(start + it) % n] }
        val found = ArrayList<Int>()
        split(ring, 0, n, CORNER_BEND * diag, found)
        var c = settled(p, (listOf(0) + found.sorted()).map { (start + it) % n })
        val close = 0.18f * sqrt(oval.area)
        while (c.size > 2) {
            // the flattest goes first
            val turns = c.indices.map { i -> turn(p[c[(i + c.size - 1) % c.size]], p[c[i]], p[c[(i + 1) % c.size]]) }
            val flat = turns.indices.minBy { turns[it] }
            if (turns[flat] < CORNER_TURN) {
                c = c - c[flat]
                continue
            }
            // a rounded corner is found twice: the sharper of the two stays
            val twin = c.indices.firstOrNull { (p[c[it]] - p[c[(it + 1) % c.size]]).length < close } ?: break
            val next = (twin + 1) % c.size
            c = c - c[if (turns[twin] < turns[next]) twin else next]
        }
        return settled(p, c)
    }

    /** Each corner of [c] where the path between its neighbours bends most: a side seen from afar hides which of its ends is the corner. */
    private fun settled(p: List<Vec>, c: List<Int>): List<Int> {
        if (c.size < 3) return c
        val n = p.size
        val out = c.toMutableList()
        repeat(3) {
            for (i in out.indices) {
                val a = out[(i + out.size - 1) % out.size]
                val b = out[(i + 1) % out.size]
                val count = Math.floorMod(b - a, n)
                if (count > 1) out[i] = (1 until count).map { (a + it) % n }.maxBy { p[it].toSegment(p[a], p[b]) }
            }
        }
        return out
    }

    /** How much (degrees) the path turns at [b]. */
    private fun turn(a: Vec, b: Vec, c: Vec): Float = angleBetween(b - a, c - b)

    private fun split(p: List<Vec>, from: Int, to: Int, eps: Float, out: MutableList<Int>) {
        if (to - from < 2) return
        val i = (from + 1 until to).maxBy { p[it].toSegment(p[from], p[to]) }
        if (p[i].toSegment(p[from], p[to]) <= eps) return
        out += i
        split(p, from, i, eps, out)
        split(p, i, to, eps, out)
    }

    private fun simplify(p: List<Vec>, eps: Float): List<Vec> {
        val keep = ArrayList<Int>()
        split(p, 0, p.lastIndex, eps, keep)
        return (listOf(0) + keep.sorted() + p.lastIndex).map { p[it] }
    }

    /** The corners where the straight sides between the corners [c] of [p] meet. */
    private fun sides(p: List<Vec>, c: List<Int>): List<Vec> {
        val n = p.size
        // each side as a point on it and its direction, fitted to its middle
        val fits = c.indices.map { i ->
            val a = c[i]
            val count = Math.floorMod(c[(i + 1) % c.size] - a, n)
            val cut = (count * 0.15f).toInt()
            val part = (cut..count - cut).map { p[(a + it) % n] }
            val m = Vec(part.map { it.x }.average().toFloat(), part.map { it.y }.average().toFloat())
            var xx = 0f; var yy = 0f; var xy = 0f
            for (q in part) (q - m).let { xx += it.x * it.x; yy += it.y * it.y; xy += it.x * it.y }
            m to Vec.direction(atan2(2 * xy, xx - yy) / 2)
        }
        return c.indices.map { i ->
            val (m1, d1) = fits[(i + c.size - 1) % c.size]
            val (m2, d2) = fits[i]
            val k = d1 cross d2
            val raw = p[c[i]]
            if (abs(k) < 0.2f) raw
            else (m1 + d1 * (((m2 - m1) cross d2) / k)).let { if ((it - raw).length > 0.25f * (m1 - m2).length + 1f) raw else it }
        }
    }

    // --- polygons made regular

    private fun polygon(v: List<Vec>): Shape = when (v.size) {
        3 -> Shape(ShapeKind.TRIANGLE, triangle(v))
        4 -> quadrilateral(v)
        else -> Shape(if (v.size == 5) ShapeKind.PENTAGON else ShapeKind.HEXAGON, regular(v) ?: v)
    }

    private fun mean(v: List<Vec>) = Vec(v.map { it.x }.average().toFloat(), v.map { it.y }.average().toFloat())
    private fun sideLengths(v: List<Vec>) = v.indices.map { (v[(it + 1) % v.size] - v[it]).length }

    private fun triangle(v: List<Vec>): List<Vec> {
        val l = sideLengths(v)
        if (l.max() / l.min() <= 1.2f) regular(v)?.let { return it }
        // the side nearest to level lies level (or upright)
        val at = v.indices.minBy { i -> abs(snap(angle(v[(i + 1) % 3] - v[i]), 90f, 45f)) }
        val t = turnAll(v, snap(angle(v[(at + 1) % 3] - v[at]), 90f, SNAP))
        // two sides about as long: exactly as long
        val apex = t.indices.minBy { i -> t.let { (it[(i + 1) % 3] - it[i]).length / (it[(i + 2) % 3] - it[i]).length }.let { r -> max(r, 1 / r) } }
        val b = t[(apex + 1) % 3]
        val c = t[(apex + 2) % 3]
        val r = (b - t[apex]).length / (c - t[apex]).length
        if (max(r, 1 / r) > 1.12f) return t
        val m = (b + c) * 0.5f
        val d = c - b
        val normal = Vec(-d.y, d.x) * (1 / d.length)
        return t.toMutableList().also { it[apex] = m + normal * ((t[apex] - m) dot normal) }
    }

    /** The regular polygon nearest to [v]; null when it is not near one. */
    private fun regular(v: List<Vec>): List<Vec>? {
        val n = v.size
        val c = mean(v)
        val radii = v.map { (it - c).length }
        val l = sideLengths(v)
        if (l.max() / l.min() > 1.5f || radii.max() / radii.min() > 1.35f) return null
        val step = 2 * PI.toFloat() / n
        val way = if (v.indices.sumOf { ((v[it] - c) cross (v[(it + 1) % n] - c)).toDouble() } > 0) 1 else -1
        // the mean of how far each corner is turned from its place
        var s = 0f
        var k = 0f
        v.forEachIndexed { i, p ->
            val d = atan2(p.y - c.y, p.x - c.x) - way * i * step
            s += sin(d); k += cos(d)
        }
        var phase = atan2(s, k)
        // some side lies level or stands upright
        val off = (0 until n).map { snap(deg(phase) + way * (it + 0.5f) * 360f / n, 90f, SNAP) }.filter { it != 0f }.minByOrNull { abs(it) }
        val level = (0 until n).any { abs(snap(deg(phase) + way * (it + 0.5f) * 360f / n, 90f, 45f)) < 1e-4f }
        if (off != null && !level) phase += off
        val r = radii.average().toFloat()
        return List(n) { c + Vec.direction(phase + way * it * step) * r }
    }

    private fun quadrilateral(v: List<Vec>): Shape {
        val c = mean(v)
        val edges = v.indices.map { v[(it + 1) % 4] - v[it] }
        val inner = v.indices.map { 180f - angleBetween(edges[(it + 3) % 4], edges[it]) }
        val l = edges.map { it.length }
        val w = (l[0] + l[2]) / 2
        val h = (l[1] + l[3]) / 2
        val even = min(w, h) / max(w, h)
        if (inner.all { it in 70f..110f }) {
            // the mean direction of the sides, where all four count as one
            var s = 0f
            var k = 0f
            for (e in edges) (4 * atan2(e.y, e.x)).let { s += e.length * sin(it); k += e.length * cos(it) }
            val turn = atan2(s, k) / 4
            val square = even >= 0.87f
            if (square && abs(abs(deg(turn)) - 45f) <= 14f) return rhombus(c, v[2] - v[0], v[3] - v[1], equal = true)
            val a = turn + snap(deg(turn), 90f, SNAP)
            // the first side lies along the turned axes one way or the other
            val along = round((atan2(edges[0].y, edges[0].x) - a) / HALF_PI) * HALF_PI + a
            val x = Vec.direction(along)
            val y = (Vec(-x.y, x.x)).let { if ((it dot edges[1]) < 0) it * -1f else it }
            val (a2, b2) = if (square) sqrt(w * h).let { it / 2 to it / 2 } else w / 2 to h / 2
            return Shape(
                if (square) ShapeKind.SQUARE else ShapeKind.RECTANGLE,
                listOf(c - x * a2 - y * b2, c + x * a2 - y * b2, c + x * a2 + y * b2, c - x * a2 + y * b2),
            )
        }
        val ab = parallel(edges[0], edges[2])
        val bc = parallel(edges[1], edges[3])
        if (l.max() / l.min() <= 1.3f && ab && bc) return rhombus(c, v[2] - v[0], v[3] - v[1], equal = false)
        if (ab && bc) {
            // a parallelogram: opposite corners are equally far from the centre
            val p = (v[0] - v[2]) * 0.5f
            val q = (v[1] - v[3]) * 0.5f
            return Shape(ShapeKind.POLYGON, listOf(c + p, c + q, c - p, c - q))
        }
        if (ab) return trapezoid(v)
        if (bc) return trapezoid(v.drop(1) + v.first())
        return Shape(ShapeKind.POLYGON, v)
    }

    private fun parallel(a: Vec, b: Vec): Boolean = angleBetween(a, b * -1f) <= 14f

    /** With the diagonals [d1] and [d2] exactly across each other. */
    private fun rhombus(c: Vec, d1: Vec, d2: Vec, equal: Boolean): Shape {
        val across = d2.turned(-HALF_PI).let { if ((it dot d1) < 0) it * -1f else it }
        val mean = angle(d1 * (1 / d1.length) + across * (1 / across.length))
        val x = Vec.direction(rad(mean) + snap(mean, 90f, if (equal) 14f else 10f))
        val y = Vec(-x.y, x.x).let { if ((it dot d2) < 0) it * -1f else it }
        val (a, b) = if (equal) ((d1.length + d2.length) / 4).let { it to it } else d1.length / 2 to d2.length / 2
        return Shape(ShapeKind.RHOMBUS, listOf(c - x * a, c - y * b, c + x * a, c + y * b))
    }

    /** The sides 0–1 and 2–3 of [v] become parallel. */
    private fun trapezoid(v: List<Vec>): Shape {
        val p = v[1] - v[0]
        val q = v[2] - v[3]
        val mean = angle(p * (1 / p.length) + q * (1 / q.length))
        val x = Vec.direction(rad(mean) + snap(mean, 90f, SNAP))
        val m1 = (v[0] + v[1]) * 0.5f
        var m2 = (v[2] + v[3]) * 0.5f
        // legs that lean alike lean the same
        val lean = { a: Vec, b: Vec -> angleBetween(b - a, x) }
        if (abs(lean(v[0], v[3]) - (180f - lean(v[1], v[2]))) <= 14f) m2 -= x * ((m2 - m1) dot x)
        val h1 = x * (p.length / 2)
        val h2 = x * (q.length / 2)
        return Shape(ShapeKind.TRAPEZOID, listOf(m1 - h1, m1 + h1, m2 + h2, m2 - h2))
    }

    private fun turnAll(v: List<Vec>, radians: Float): List<Vec> = if (radians == 0f) v else mean(v).let { c -> v.map { it.turnedAbout(c, radians) } }

    // --- angles

    private const val HALF_PI = (PI / 2).toFloat()
    private fun deg(r: Float) = Math.toDegrees(r.toDouble()).toFloat()
    private fun rad(d: Float) = Math.toRadians(d.toDouble()).toFloat()
    private fun angle(v: Vec) = deg(atan2(v.y, v.x))

    /** 0..180°. */
    private fun angleBetween(a: Vec, b: Vec): Float {
        val l = a.length * b.length
        return if (l < 1e-6f) 0f else deg(acos(((a dot b) / l).coerceIn(-1f, 1f)))
    }

    /** What to turn by (radians) so that [degrees] becomes a multiple of [step]; 0 when that is more than [most] away. */
    private fun snap(degrees: Float, step: Float, most: Float): Float {
        val off = round(degrees / step) * step - degrees
        return if (abs(off) > most) 0f else rad(off)
    }
}
