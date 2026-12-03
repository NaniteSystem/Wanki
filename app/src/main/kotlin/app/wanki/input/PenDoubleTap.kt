package app.wanki.input

import kotlin.math.hypot

/** What a pen contact that just ended was. [FIRST] may be the first half of a double tap: what it made waits for [PenDoubleTap.WINDOW_MS]. */
enum class PenTap { NONE, FIRST, DOUBLE }

/**
 * Recognises a double tap of the pen's tip anywhere on the page: two short contacts that did not move ([slop]), the second
 * within [WINDOW_MS] of the first and no farther than [reach] from it. A first tap right after other writing
 * ([QUIET_MS]) is a dot of it — «ё», «:», an ellipsis — and is never half of a double tap. Fed with the pen only; the
 * caller decides what to do with a contact. Pure; px and the events' times (ms).
 */
class PenDoubleTap(private val slop: Float, private val reach: Float) {
    private class Spot(val x: Float, val y: Float, val t: Long)

    /** A first tap: where, and when it lifted. */
    private var first: Spot? = null
    private var down: Spot? = null
    private var second = false
    private var quiet = false
    private var still = false
    private var lastLift: Long? = null

    /** The pen touched down; true when this may be the second tap of a pair. */
    fun down(x: Float, y: Float, t: Long): Boolean {
        val f = first
        second = f != null && t - f.t in 0..WINDOW_MS && hypot(x - f.x, y - f.y) <= reach
        quiet = lastLift.let { it == null || t - it >= QUIET_MS }
        if (!second) first = null
        down = Spot(x, y, t)
        still = true
        return second
    }

    /** The pen moved; false once the contact cannot be a tap any more. */
    fun move(x: Float, y: Float, t: Long): Boolean {
        val d = down ?: return false
        if (hypot(x - d.x, y - d.y) > slop || t - d.t > TAP_MS) still = false
        return still
    }

    /** The pen lifted. */
    fun up(x: Float, y: Float, t: Long): PenTap {
        val d = down ?: return PenTap.NONE
        move(x, y, t)
        val tap = still
        val pair = second
        down = null
        first = null
        lastLift = t
        return when {
            tap && pair -> PenTap.DOUBLE
            tap && quiet -> { first = Spot(d.x, d.y, t); PenTap.FIRST }
            else -> PenTap.NONE
        }
    }

    /** The contact running now is no tap (the button is pressed, the system took it, it started on another page). */
    fun cancel(t: Long) {
        down = null
        first = null
        second = false
        lastLift = t
    }

    companion object {
        /** From the first tap's lift to the second touch. */
        const val WINDOW_MS = 300L
        /** A longer contact is not a tap. */
        const val TAP_MS = 200L
        /** Since the pen last lifted, for a tap that is not part of the writing. */
        const val QUIET_MS = 400L
        const val REACH_DP = 24f
        /** Small, so that a comma or the short stroke of a character is not a tap. */
        const val SLOP_DP = 4f
    }
}

/** Two presses of the pen's side button within [WINDOW_MS]. Fed with the button's state; only its changes count. */
class ButtonDoublePress {
    private var pressed = false
    private var last: Long? = null

    /** The button's state at [t]; true when this is the second press. */
    fun state(down: Boolean, t: Long): Boolean {
        if (down == pressed) return false
        pressed = down
        if (!down) return false
        val l = last
        val twice = l != null && t - l in 0..WINDOW_MS
        last = if (twice) null else t
        return twice
    }

    /** The button is used for something else (it erases): its presses do not count, [down] is how it is now. */
    fun reset(down: Boolean) {
        pressed = down
        last = null
    }

    companion object {
        const val WINDOW_MS = 400L
    }
}
