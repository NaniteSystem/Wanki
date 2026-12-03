package app.wanki.input

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PenDoubleTapTest {
    private val slop = 4f
    private val reach = 24f
    private fun taps() = PenDoubleTap(slop, reach)

    private fun PenDoubleTap.tap(x: Float, y: Float, t: Long, ms: Long = 60): PenTap {
        down(x, y, t)
        return up(x, y, t + ms)
    }

    @Test
    fun twoQuickTapsNearEachOther() {
        val g = taps()
        assertEquals(PenTap.FIRST, g.tap(100f, 100f, 1000))
        assertTrue(g.down(110f, 105f, 1200))
        assertEquals(PenTap.DOUBLE, g.up(111f, 105f, 1260))
    }

    @Test
    fun theWindowIsCountedFromTheFirstLift() {
        val g = taps()
        g.tap(100f, 100f, 1000) // lifted at 1060
        assertEquals(PenTap.DOUBLE, g.tap(100f, 100f, 1060 + PenDoubleTap.WINDOW_MS))
        val late = taps()
        late.tap(100f, 100f, 1000)
        assertFalse(late.down(100f, 100f, 1061 + PenDoubleTap.WINDOW_MS))
        // too late for the first one, and too soon after it to begin another pair
        assertEquals(PenTap.NONE, late.up(100f, 100f, 1120 + PenDoubleTap.WINDOW_MS))
    }

    @Test
    fun theSecondTapIsWithinReach() {
        val g = taps()
        g.tap(100f, 100f, 1000)
        assertEquals(PenTap.DOUBLE, g.tap(100f + reach, 100f, 1200))
        val far = taps()
        far.tap(100f, 100f, 1000)
        assertEquals(PenTap.NONE, far.tap(101f + reach, 100f, 1200))
        val diagonal = taps()
        diagonal.tap(100f, 100f, 1000)
        assertEquals(PenTap.NONE, diagonal.tap(100f + 20f, 100f + 20f, 1200), "28 px away")
    }

    @Test
    fun aShortStrokeIsNoTap() {
        val g = taps()
        g.down(100f, 100f, 1000)
        assertFalse(g.move(100f, 100f + slop + 1f, 1030))
        assertEquals(PenTap.NONE, g.up(100f, 100f + slop + 1f, 1050))
        // so the next tap is not the second half of anything
        assertFalse(g.down(100f, 100f, 1200))
    }

    @Test
    fun aStrokeThatComesBackIsNoTap() {
        val g = taps()
        g.down(100f, 100f, 1000)
        g.move(130f, 100f, 1040)
        assertFalse(g.move(100f, 100f, 1080))
        assertEquals(PenTap.NONE, g.up(100f, 100f, 1100))
    }

    @Test
    fun aTapThenAShortStrokeIsWriting() {
        val g = taps()
        assertEquals(PenTap.FIRST, g.tap(100f, 100f, 1000))
        assertTrue(g.down(105f, 100f, 1200))
        assertFalse(g.move(105f, 112f, 1230)) // «!» drawn from its dot: the dot is kept from here on
        assertEquals(PenTap.NONE, g.up(105f, 114f, 1260))
    }

    @Test
    fun aMoveWithoutASampleIsSeenWhenItLifts() {
        val g = taps()
        g.down(100f, 100f, 1000)
        assertEquals(PenTap.NONE, g.up(120f, 100f, 1050))
    }

    @Test
    fun aLongContactIsNoTap() {
        val g = taps()
        assertEquals(PenTap.NONE, g.tap(100f, 100f, 1000, ms = PenDoubleTap.TAP_MS + 1))
        val second = taps()
        second.tap(100f, 100f, 1000)
        assertEquals(PenTap.NONE, second.tap(100f, 100f, 1200, ms = PenDoubleTap.TAP_MS + 1))
    }

    @Test
    fun dotsOfWritingAreKept() {
        val g = taps()
        // a letter, then its two dots without a pause: «ё»
        g.down(100f, 100f, 1000)
        g.move(120f, 110f, 1100)
        g.up(120f, 110f, 1200)
        assertEquals(PenTap.NONE, g.tap(105f, 80f, 1200 + PenDoubleTap.QUIET_MS - 1))
        assertEquals(PenTap.NONE, g.tap(112f, 80f, 1200 + PenDoubleTap.QUIET_MS + 150))
    }

    @Test
    fun anEllipsisIsNotTwoPairs() {
        val g = taps()
        g.tap(100f, 100f, 1000)
        assertEquals(PenTap.DOUBLE, g.tap(100f, 100f, 1200))
        // a third tap right after the pair begins nothing
        assertEquals(PenTap.NONE, g.tap(100f, 100f, 1400))
    }

    @Test
    fun aCancelledContactDropsThePair() {
        val g = taps()
        g.tap(100f, 100f, 1000)
        g.down(100f, 100f, 1200)
        g.cancel(1220)
        assertEquals(PenTap.NONE, g.up(100f, 100f, 1260))
        assertFalse(g.down(100f, 100f, 1300))
    }

    @Test
    fun theButtonTwice() {
        val b = ButtonDoublePress()
        assertFalse(b.state(true, 1000))
        assertFalse(b.state(true, 1010), "only changes count")
        assertFalse(b.state(false, 1080))
        assertTrue(b.state(true, 1200))
        b.state(false, 1260)
        assertFalse(b.state(true, 1300), "a third press begins another pair")
        b.state(false, 1350)
        assertFalse(b.state(true, 1301 + ButtonDoublePress.WINDOW_MS), "too late")
    }

    @Test
    fun theButtonThatErasesDoesNotCount() {
        val b = ButtonDoublePress()
        b.state(true, 1000)
        b.reset(true)
        assertFalse(b.state(false, 1100))
        assertFalse(b.state(true, 1200))
    }
}
