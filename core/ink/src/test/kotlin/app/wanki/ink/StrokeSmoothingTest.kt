package app.wanki.ink

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class StrokeSmoothingTest {
    private val random = Random(7)
    private val shaky = List(120) { i -> InkPoint(i * 2f, 100f + random.nextFloat() * 4f - 2f, i * 4L, 0.5f + random.nextFloat() * 0.1f, 0.3f, 1f) }

    /** How much the line turns, in all. */
    private fun roughness(p: List<InkPoint>) = (1 until p.lastIndex).sumOf { abs(p[it - 1].y - 2 * p[it].y + p[it + 1].y).toDouble() }

    @Test fun offAndShortStrokesStay() {
        assertSame(shaky, StrokeSmoothing.smooth(shaky, Smoothing.OFF, 10f))
        val two = shaky.take(2)
        assertSame(two, StrokeSmoothing.smooth(two, Smoothing.STRONG, 10f))
    }

    @Test fun eachLevelIsSmootherThanTheOneBefore() {
        val r = Smoothing.entries.map { roughness(StrokeSmoothing.smooth(shaky, it, 10f)) }
        assertEquals(r.sortedDescending(), r)
        assertTrue(r.last() < r.first() / 10, "$r")
    }

    @Test fun endsTimesAndAnglesStay() {
        val out = StrokeSmoothing.smooth(shaky, Smoothing.STRONG, 10f)
        assertEquals(shaky.first(), out.first())
        assertEquals(shaky.last(), out.last())
        assertEquals(shaky.map { it.timeMs }, out.map { it.timeMs })
        assertTrue(out.all { it.tiltRadians == 0.3f && it.orientationRadians == 1f && it.pressure in 0f..1f })
    }

    @Test fun noPointGoesFartherThanTheLimit() {
        // a sharp corner
        val corner = List(20) { InkPoint(it * 5f, 0f, it * 4L) } + List(20) { InkPoint(95f, it * 5f + 5f, 80 + it * 4L) }
        val out = StrokeSmoothing.smooth(corner, Smoothing.STRONG, 1.5f)
        corner.zip(out).forEach { (a, b) -> assertTrue(hypot(a.x - b.x, a.y - b.y) <= 1.5f + 1e-3f) }
        assertTrue(out[19].x < 95f)
    }

    @Test fun anEvenLineStays() {
        val line = List(30) { InkPoint(it * 3f, it * 1f, it * 4L) }
        StrokeSmoothing.smooth(line, Smoothing.STRONG, 10f).zip(line).forEach { (a, b) -> assertEquals(b.x, a.x, 1e-2f); assertEquals(b.y, a.y, 1e-2f) }
    }

    @Test fun unknownPressureStaysUnknown() {
        val finger = shaky.map { it.copy(pressure = Float.NaN) }
        assertTrue(StrokeSmoothing.smooth(finger, Smoothing.MEDIUM, 10f).all { it.pressure.isNaN() })
    }
}
