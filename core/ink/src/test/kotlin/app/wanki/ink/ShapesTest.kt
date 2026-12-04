package app.wanki.ink

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShapesTest {
    /** A hand going along [path] with a tremor, held at the end. */
    private fun draw(path: List<Vec>, wobble: Float = 0f, seed: Int = 1, step: Float = 4f): List<InkPoint> {
        val r = Random(seed)
        val out = ArrayList<InkPoint>()
        var ox = 0f
        var oy = 0f
        fun add(p: Vec) {
            // a slow wander rather than noise
            ox = ox * 0.9f + (r.nextFloat() - 0.5f) * wobble
            oy = oy * 0.9f + (r.nextFloat() - 0.5f) * wobble
            out += InkPoint(p.x + ox, p.y + oy, out.size * 8L, 0.5f)
        }
        add(path.first())
        for (i in 1 until path.size) {
            val d = path[i] - path[i - 1]
            val n = (d.length / step).toInt().coerceAtLeast(1)
            for (k in 1..n) add(path[i - 1] + d * (k.toFloat() / n))
        }
        val last = out.last()
        repeat(40) { out += InkPoint(last.x + (it % 2) * 1.5f, last.y - (it % 3), out.size * 8L, 0.5f) }
        return out
    }

    private fun closed(vararg p: Pair<Int, Int>): List<Vec> = p.map { Vec(it.first.toFloat(), it.second.toFloat()) }.let { it + it.first() }
    private fun turned(p: List<Vec>, deg: Float): List<Vec> = Math.toRadians(deg.toDouble()).toFloat().let { a -> p.map { it.turnedAbout(Vec(150f, 150f), a) } }
    private fun oval(rx: Float, ry: Float, from: Float = 0f, to: Float = 2 * PI.toFloat()) =
        (0..120).map { (from + (to - from) * it / 120).let { a -> Vec(150f + rx * cos(a), 150f + ry * sin(a)) } }
    private fun regular(n: Int, r: Float, phase: Float = 0f) =
        (0..n).map { Vec(150f + r * cos(phase + it * 2 * PI.toFloat() / n), 150f + r * sin(phase + it * 2 * PI.toFloat() / n)) }

    private fun recognize(p: List<InkPoint>) = Shapes.recognize(p, slop = 3f, minExtent = 24f)
    private fun kind(path: List<Vec>, wobble: Float = 0f, seed: Int = 1) = recognize(draw(path, wobble, seed))?.kind

    /** Recognised as [kind] from any corner, in both directions, with a steady and with a trembling hand. */
    private fun assertKind(kind: ShapeKind, path: List<Vec>, wobble: Float = 3f) {
        assertEquals(kind, kind(path), "steady")
        val ring = path.dropLast(1)
        for (start in ring.indices) {
            if (ring.size > 12 && start % 17 != 0) continue
            val from = ring.drop(start) + ring.take(start)
            for (seed in 1..4) {
                assertEquals(kind, kind(from + from.first(), wobble, seed), "from $start, hand $seed")
                assertEquals(kind, kind((from + from.first()).asReversed(), wobble, seed), "back from $start, hand $seed")
            }
        }
        // started in the middle of a side
        val m = (ring[0] + ring[1]) * 0.5f
        assertEquals(kind, kind(listOf(m) + ring.drop(1) + ring.first() + m, wobble), "from a side")
    }

    private fun assertLevel(a: Vec, b: Vec) = assertTrue(abs(a.y - b.y) < 0.05f || abs(a.x - b.x) < 0.05f, "$a – $b")

    // --- open

    @Test
    fun line() {
        val s = assertNotNull(recognize(draw(listOf(Vec(10f, 10f), Vec(250f, 90f)), 3f)))
        assertEquals(ShapeKind.LINE, s.kind)
        assertEquals(10f, s.points[0].x, 2f)
        assertEquals(250f, s.points[1].x, 6f)
    }

    @Test
    fun wavyLineIsStraightened() {
        val wave = (0..80).map { Vec(it * 6f, 100f + 36f * sin(it * PI.toFloat() / 20)) }
        assertEquals(ShapeKind.LINE, kind(wave))
    }

    @Test
    fun arrow() {
        val head = listOf(Vec(20f, 100f), Vec(220f, 100f), Vec(185f, 80f))
        assertEquals(ShapeKind.ARROW, kind(head + Vec(220f, 100f) + Vec(185f, 120f), 1.5f))
        assertEquals(ShapeKind.ARROW, kind(head + Vec(188f, 122f), 1.5f), "the head drawn across")
        val s = recognize(draw(turned(head + Vec(220f, 100f) + Vec(185f, 120f), 130f)))!!
        assertEquals(ShapeKind.ARROW, s.kind)
        val tip = Vec(220f, 100f).turnedAbout(Vec(150f, 150f), Math.toRadians(130.0).toFloat())
        assertTrue((s.points[1] - tip).length < 6f)
        // both barbs on one side: a hook, not an arrow
        assertNull(kind(head + Vec(220f, 100f) + Vec(190f, 70f)))
    }

    @Test
    fun openCurvesStayAsDrawn() {
        assertNull(kind(oval(80f, 80f, 0f, PI.toFloat() * 1.2f)))
        assertNull(kind(listOf(Vec(0f, 0f), Vec(0f, 100f), Vec(100f, 100f))))
        // «ω»
        assertNull(kind((0..60).map { Vec(it * 2f, 100f + 60f * abs(sin(it * PI.toFloat() / 30))) }))
    }

    @Test
    fun smallWritingIsNoShape() {
        assertNull(recognize(draw(oval(8f, 8f))))
        assertNull(recognize(draw(listOf(Vec(0f, 0f), Vec(10f, 0f)))))
        assertNull(recognize(listOf(InkPoint(0f, 0f, 0))))
        assertNull(recognize(emptyList()))
    }

    // --- round

    @Test
    fun circle() {
        for (seed in 1..6) {
            val s = assertNotNull(recognize(draw(oval(90f, 92f, seed * 1f, seed + 2 * PI.toFloat()), 4f, seed)))
            assertEquals(ShapeKind.CIRCLE, s.kind)
            assertEquals(91f, s.rx, 6f)
            assertEquals(s.rx, s.ry)
            assertTrue((s.center - Vec(150f, 150f)).length < 6f)
        }
        // not quite closed, and closed past its start
        assertEquals(ShapeKind.CIRCLE, kind(oval(90f, 90f, 0f, 6.0f)))
        assertEquals(ShapeKind.CIRCLE, kind(oval(90f, 90f, 0f, 6.9f)))
    }

    @Test
    fun ellipse() {
        for (seed in 1..6) {
            val s = assertNotNull(recognize(draw(oval(120f, 70f), 4f, seed)))
            assertEquals(ShapeKind.ELLIPSE, s.kind)
            assertEquals(120f, s.rx, 9f)
            assertEquals(70f, s.ry, 7f)
            assertEquals(0f, sin(s.angle), 1e-3f)
        }
        val t = recognize(draw(turned(oval(120f, 60f), 35f)))!!
        assertEquals(ShapeKind.ELLIPSE, t.kind)
        assertEquals(35f, Math.toDegrees(t.angle.toDouble()).toFloat(), 3f)
        assertEquals(ShapeKind.ELLIPSE, kind(turned(oval(60f, 110f), 4f)))
    }

    // --- polygons

    @Test
    fun rectangle() {
        val r = closed(50 to 60, 260 to 60, 260 to 180, 50 to 180)
        assertKind(ShapeKind.RECTANGLE, r)
        val s = recognize(draw(turned(r, 4f), 2f))!!
        for (i in 0..3) assertLevel(s.points[i], s.points[(i + 1) % 4])
        val t = recognize(draw(turned(r, 30f), 2f))!!
        assertEquals(ShapeKind.RECTANGLE, t.kind)
        assertEquals(0f, (t.points[1] - t.points[0]) dot (t.points[2] - t.points[1]), 1f)
    }

    @Test
    fun square() {
        val s = closed(50 to 60, 200 to 60, 200 to 205, 50 to 205)
        assertKind(ShapeKind.SQUARE, s)
        val p = recognize(draw(s, 2f))!!.points
        assertEquals((p[1] - p[0]).length, (p[2] - p[1]).length, 0.1f)
    }

    @Test
    fun triangle() {
        assertKind(ShapeKind.TRIANGLE, closed(150 to 40, 260 to 220, 40 to 220))
        assertKind(ShapeKind.TRIANGLE, closed(40 to 40, 260 to 220, 40 to 220))
        val s = recognize(draw(closed(150 to 40, 262 to 222, 40 to 216), 1f))!!
        assertTrue((0..2).any { i -> abs((s.points[i] - s.points[(i + 1) % 3]).y) < 0.05f })
    }

    @Test
    fun rhombus() {
        assertKind(ShapeKind.RHOMBUS, closed(150 to 40, 220 to 150, 150 to 260, 80 to 150))
        // a square on its corner
        assertKind(ShapeKind.RHOMBUS, closed(150 to 40, 260 to 150, 150 to 260, 40 to 150))
        val p = recognize(draw(closed(152 to 40, 220 to 150, 148 to 260, 80 to 150), 1f))!!.points
        assertLevel(p[0], p[2])
        assertLevel(p[1], p[3])
    }

    @Test
    fun trapezoid() {
        assertKind(ShapeKind.TRAPEZOID, closed(100 to 80, 200 to 80, 260 to 200, 40 to 200))
        val p = recognize(draw(closed(100 to 82, 200 to 78, 258 to 200, 42 to 202), 1f))!!.points
        assertEquals(0f, (p[1] - p[0]) cross (p[2] - p[3]), 2f)
    }

    @Test
    fun pentagonAndHexagon() {
        for (phase in listOf(0f, 0.3f, -PI.toFloat() / 2)) {
            assertKind(ShapeKind.PENTAGON, regular(5, 110f, phase))
            assertKind(ShapeKind.HEXAGON, regular(6, 110f, phase))
        }
        val p = recognize(draw(regular(6, 110f, 0.05f), 2f))!!.points
        val c = Vec(p.map { it.x }.average().toFloat(), p.map { it.y }.average().toFloat())
        val sides = p.indices.map { (p[(it + 1) % 6] - p[it]).length }
        assertTrue(sides.max() - sides.min() < 0.1f)
        assertTrue(p.all { abs((it - c).length - (p[0] - c).length) < 0.1f })
        assertTrue(p.indices.any { abs(p[it].y - p[(it + 1) % 6].y) < 0.05f })
    }

    @Test
    fun otherStraightShapesAreStraightened() {
        assertEquals(ShapeKind.POLYGON, kind(closed(90 to 60, 270 to 60, 210 to 160, 30 to 160), 2f))
        assertEquals(ShapeKind.POLYGON, kind(closed(40 to 40, 240 to 70, 190 to 240, 90 to 160), 1f))
    }

    @Test
    fun sizeDoesNotMatter() {
        for (k in listOf(0.2f, 1f, 8f)) {
            fun scaled(p: List<Vec>) = p.map { it * k }
            val draw = { p: List<Vec> -> Shapes.recognize(draw(scaled(p), 2f * k, step = 4f * k), 3f * k, 24f * k)?.kind }
            assertEquals(ShapeKind.RECTANGLE, draw(closed(50 to 60, 260 to 60, 260 to 180, 50 to 180)))
            assertEquals(ShapeKind.CIRCLE, draw(oval(90f, 90f)))
            assertEquals(ShapeKind.HEXAGON, draw(regular(6, 110f)))
        }
        // far down an endless page
        val far = oval(90f, 90f).map { it + Vec(0f, 60_000f) }
        assertEquals(ShapeKind.CIRCLE, kind(far))
    }

    // --- resizing while the pen is down

    @Test
    fun theEndOfALineFollowsThePen() {
        val s = Shape(ShapeKind.LINE, listOf(Vec(0f, 0f), Vec(100f, 0f))).dragged(Vec(102f, 1f), Vec(152f, 41f))
        assertEquals(listOf(Vec(0f, 0f), Vec(150f, 40f)), s.points)
    }

    @Test
    fun aDragScalesAndTurns() {
        val sq = Shape(ShapeKind.SQUARE, listOf(Vec(0f, 0f), Vec(100f, 0f), Vec(100f, 100f), Vec(0f, 100f)))
        val twice = sq.dragged(Vec(100f, 100f), Vec(150f, 150f))
        assertEquals(-50f, twice.points[0].x, 0.01f)
        assertEquals(150f, twice.points[2].y, 0.01f)
        // a little aside: it still stands straight
        assertEquals(0f, sq.dragged(Vec(100f, 100f), Vec(148f, 153f)).points.let { it[0].y - it[1].y }, 0.01f)
        val turned = sq.dragged(Vec(100f, 50f), Vec(50f, 100f))
        assertTrue(abs((turned.points[1] - turned.points[0]).y) > 80f)
        assertEquals(100f, (turned.points[1] - turned.points[0]).length, 0.1f)
        val c = Shape(ShapeKind.CIRCLE, listOf(Vec(0f, 0f)), 10f, 10f).dragged(Vec(10f, 0f), Vec(0f, 30f))
        assertEquals(30f, c.rx, 0.01f)
        assertEquals(30f, c.ry, 0.01f)
    }

    // --- the stroke

    @Test
    fun theStrokeFollowsTheOutline() {
        val source = InkStroke(listOf(InkPoint(0f, 0f, 100, 0.4f), InkPoint(1f, 1f, 200, 0.6f)), InkTool.STYLUS, InkBrush(size = 3f))
        val rect = listOf(Vec(0f, 0f), Vec(100f, 0f), Vec(100f, 60f), Vec(0f, 60f))
        val s = Shape(ShapeKind.RECTANGLE, rect).stroke(source, 900)
        assertEquals(ShapeKind.RECTANGLE, s.shape)
        assertEquals(InkTool.STYLUS, s.tool)
        assertEquals(source.brush, s.brush)
        assertEquals(s.points.first().x to s.points.first().y, s.points.last().x to s.points.last().y)
        assertEquals(100L, s.points.first().timeMs)
        assertEquals(900L, s.points.last().timeMs)
        assertTrue(s.points.zipWithNext().all { (a, b) -> hypot(b.x - a.x, b.y - a.y) in 0.1f..StraightLine.STEP + 0.01f })
        for (c in rect) assertTrue(s.points.any { it.x == c.x && it.y == c.y }, "$c")
        assertTrue(s.points.all { abs(it.pressure - 0.5f) < 1e-6f })
        assertTrue(s.points.all { p -> rect.indices.any { Vec(p.x, p.y).toSegment(rect[it], rect[(it + 1) % 4]) < 0.01f } })
        val o = Shape(ShapeKind.ELLIPSE, listOf(Vec(0f, 0f)), 50f, 20f).stroke(source, 900)
        assertTrue(o.points.all { abs(it.x * it.x / 2500 + it.y * it.y / 400 - 1) < 0.01f })
        val a = Shape(ShapeKind.ARROW, listOf(Vec(0f, 0f), Vec(100f, 0f))).stroke(source, 900)
        assertEquals(100f, a.bounds()!!.right)
        assertTrue(a.bounds()!!.let { it.top < -5f && it.bottom > 5f })
    }

    @Test
    fun theShapeIsStored() {
        val s = Shape(ShapeKind.TRAPEZOID, listOf(Vec(0f, 0f), Vec(10f, 0f), Vec(20f, 20f), Vec(-10f, 20f))).stroke(InkStroke(listOf(InkPoint(0f, 0f, 0))), 80)
        val plain = InkStroke(listOf(InkPoint(0f, 0f, 0), InkPoint(5f, 5f, 8)))
        val read = InkCodec.decode(InkCodec.encode(InkDrawing(listOf(s, plain)))).strokes
        assertEquals(ShapeKind.TRAPEZOID, read[0].shape)
        assertNull(read[1].shape)
        // a stroke without a shape keeps the bytes it always had
        assertTrue(InkCodec.encodeStroke(plain).size < InkCodec.encodeStroke(plain.copy(shape = ShapeKind.LINE)).size)
        assertEquals(ShapeKind.TRAPEZOID, InkAffine.translate(5f, 5f).apply(s).shape)
        assertTrue(StrokeEraser.cut(s, 10f, 0f, 10f, 0f, 1f)!!.all { it.shape == ShapeKind.TRAPEZOID })
    }
}
