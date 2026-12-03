package app.wanki.input

import kotlin.math.abs

/**
 * A finger swipe from the left edge of the canvas. It is recognised once the finger has moved [slop] to the right, more
 * sideways than up or down; a pen, a second finger, or a start away from the [edge] never is. Pixels. Pure.
 */
class EdgeSwipe(private val edge: Float, private val slop: Float) {
    private var startX = 0f
    private var startY = 0f
    private var watching = false

    fun down(x: Float, y: Float, finger: Boolean) {
        watching = finger && x <= edge
        startX = x
        startY = y
    }

    /** The only pointer moved; whether the swipe is recognised now (once). */
    fun move(x: Float, y: Float): Boolean {
        if (!watching) return false
        val dx = x - startX
        val dy = abs(y - startY)
        if (dy > slop && dy >= dx) { watching = false; return false }
        if (dx < slop || dx <= dy) return false
        watching = false
        return true
    }

    fun cancel() { watching = false }
}
