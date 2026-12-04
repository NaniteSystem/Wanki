package app.wanki.ink

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A point or a direction on the page. */
data class Vec(val x: Float, val y: Float) {
    operator fun plus(o: Vec) = Vec(x + o.x, y + o.y)
    operator fun minus(o: Vec) = Vec(x - o.x, y - o.y)
    operator fun times(k: Float) = Vec(x * k, y * k)
    val length: Float get() = hypot(x, y)
    infix fun dot(o: Vec): Float = x * o.x + y * o.y
    infix fun cross(o: Vec): Float = x * o.y - y * o.x

    fun turned(radians: Float): Vec {
        val c = cos(radians)
        val s = sin(radians)
        return Vec(c * x - s * y, s * x + c * y)
    }

    fun turnedAbout(c: Vec, radians: Float): Vec = c + (this - c).turned(radians)

    /** The distance to the segment [a]–[b]. */
    fun toSegment(a: Vec, b: Vec): Float {
        val d = b - a
        val l = d dot d
        val t = if (l == 0f) 0f else (((this - a) dot d) / l).coerceIn(0f, 1f)
        return (this - (a + d * t)).length
    }

    companion object {
        fun direction(radians: Float) = Vec(cos(radians), sin(radians))
    }
}
