package app.wanki.ink

import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GesturesTest {
    private fun stroke(vararg xy: Pair<Float, Float>) =
        InkStroke(xy.mapIndexed { i, (x, y) -> InkPoint(x, y, i * 8L) })

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, n: Int = 20) =
        InkStroke((0..n).map { k -> InkPoint(x0 + (x1 - x0) * k / n, y0 + (y1 - y0) * k / n, k * 8L) })

    /** Back and forth over [x0, x1] while slowly moving down — a typical scribble. */
    private fun zigzag(x0: Float, x1: Float, y0: Float, y1: Float, passes: Int): InkStroke {
        val pts = ArrayList<InkPoint>()
        var t = 0L
        for (p in 0 until passes) {
            val y = y0 + (y1 - y0) * p / passes
            for (k in 0..10) {
                val f = k / 10f
                val x = if (p % 2 == 0) x0 + (x1 - x0) * f else x1 - (x1 - x0) * f
                pts += InkPoint(x, y + 3 * sin(f * PI).toFloat(), t)
                t += 8
            }
        }
        return InkStroke(pts)
    }

    @Test
    fun `zigzag is a scratch-out, ordinary writing is not`() {
        assertTrue(Gestures.isScratchOut(zigzag(100f, 220f, 50f, 80f, 7)))
        assertFalse(Gestures.isScratchOut(line(0f, 0f, 200f, 0f)))
        // a written "m"/wave: some reversals but not a dense scribble
        assertFalse(Gestures.isScratchOut(stroke(0f to 40f, 10f to 0f, 20f to 40f, 30f to 0f, 40f to 40f, 50f to 0f, 60f to 40f, 70f to 0f, 80f to 40f, 90f to 0f, 100f to 40f, 110f to 0f, 120f to 40f)))
        // a 一 written slowly with jitter is not a scratch-out either
        val jitter = InkStroke((0..60).map { k -> InkPoint(k * 3f + if (k % 2 == 0) 0.5f else -0.5f, 10f, k * 8L) })
        assertFalse(Gestures.isScratchOut(jitter))
    }

    @Test
    fun `scratch-out picks the strokes it covers`() {
        val word = listOf(line(110f, 60f, 200f, 60f), line(120f, 50f, 120f, 75f)) // under the scratch
        val other = line(400f, 60f, 500f, 60f)
        val scratch = zigzag(100f, 220f, 45f, 80f, 8)
        val all = word + other + scratch
        assertEquals(listOf(0, 1), Gestures.scratchedStrokes(scratch, all))
    }

    private fun moved(s: InkStroke, dx: Float, dy: Float) = InkAffine.translate(dx, dy).apply(s)
    private fun slow(s: InkStroke, k: Int) = s.copy(points = s.points.map { it.copy(timeMs = it.timeMs * k) })

    @Test
    fun `three turns are enough to the sides`() {
        assertTrue(Gestures.isScratchOut(zigzag(0f, 80f, 0f, 30f, 4)))
        assertFalse(Gestures.isScratchOut(zigzag(0f, 80f, 0f, 30f, 3)), "two turns: a letter z")
        // far apart: the zigzag of a drawing
        assertFalse(Gestures.isScratchOut(zigzag(0f, 60f, 0f, 200f, 4)))
    }

    @Test
    fun `a tilted zigzag is one too`() {
        for (deg in listOf(-40, -20, 20, 40)) {
            val turned = InkAffine.rotateAbout(50f, 20f, Math.toRadians(deg.toDouble()).toFloat()).apply(zigzag(0f, 100f, 0f, 30f, 7))
            assertTrue(Gestures.isScratchOut(turned), "$deg°")
        }
    }

    @Test
    fun `upright swings have to be dense`() {
        fun steep(step: Float, n: Int): InkStroke {
            val pts = ArrayList<InkPoint>()
            for (i in 0 until n) for (k in 0..9) {
                val f = k / 10f
                pts += InkPoint(step * (i + f), if (i % 2 == 0) 40f * f else 40f * (1 - f), pts.size * 8L)
            }
            return InkStroke(pts)
        }
        assertTrue(Gestures.isScratchOut(steep(5f, 16)))
        // «шшш»
        assertFalse(Gestures.isScratchOut(steep(14f, 9)))
        assertFalse(Gestures.isScratchOut(steep(5f, 4)))
    }

    @Test
    fun `loops and slow shading are not scratch-outs`() {
        // «eeee»: loops forward
        val loops = InkStroke((0..160).map { k -> val a = k * 2 * PI.toFloat() / 20; InkPoint(k * 0.5f + 12 * kotlin.math.cos(a), 12 * sin(a), k * 8L) })
        assertFalse(Gestures.isScratchOut(loops))
        // a spiral scrawled in place
        val circles = InkStroke((0..120).map { k -> val a = k * 2 * PI.toFloat() / 20; InkPoint(20 * kotlin.math.cos(a), 20 * sin(a), k * 8L) })
        assertFalse(Gestures.isScratchOut(circles))
        assertFalse(Gestures.isScratchOut(slow(zigzag(0f, 120f, 0f, 30f, 7), 8)))
    }

    @Test
    fun `what is partly under the zigzag stays`() {
        val scratch = zigzag(100f, 220f, 45f, 80f, 8)
        val long = line(60f, 60f, 400f, 60f)
        assertEquals(emptyList(), Gestures.scratchedStrokes(scratch, listOf(long)))
        // beside it
        assertEquals(emptyList(), Gestures.scratchedStrokes(scratch, listOf(line(110f, 120f, 200f, 120f))))
        // a frame around it
        val frame = stroke(90f to 30f, 230f to 30f, 230f to 100f, 90f to 100f, 90f to 30f)
        assertEquals(emptyList(), Gestures.scratchedStrokes(scratch, listOf(frame)))
    }

    @Test
    fun `a small thing in the corner of a big zigzag stays`() {
        val scratch = zigzag(0f, 300f, 0f, 120f, 12)
        assertEquals(emptyList(), Gestures.scratchedStrokes(scratch, listOf(line(10f, 10f, 14f, 12f, 4))))
        assertEquals(listOf(0), Gestures.scratchedStrokes(moved(zigzag(0f, 14f, 0f, 8f, 5), 5f, 6f), listOf(line(10f, 10f, 14f, 12f, 4))))
    }

    @Test
    fun `an unfinished zigzag erases nothing`() = assertEquals(emptyList(), Gestures.scratchedStrokes(line(0f, 0f, 100f, 0f), listOf(line(10f, 0f, 90f, 0f))))
}
