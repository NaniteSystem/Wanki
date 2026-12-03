package app.wanki.input

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EdgeSwipeTest {
    private val swipe = EdgeSwipe(edge = 40f, slop = 16f)

    @Test
    fun aFingerSwipeFromTheEdgeIsRecognisedOnce() {
        swipe.down(10f, 500f, finger = true)
        assertFalse(swipe.move(20f, 500f))
        assertTrue(swipe.move(30f, 506f))
        assertFalse(swipe.move(80f, 506f))
    }

    @Test
    fun thePenAndAStartElsewhereAreNot() {
        swipe.down(10f, 500f, finger = false)
        assertFalse(swipe.move(100f, 500f))
        swipe.down(41f, 500f, finger = true)
        assertFalse(swipe.move(200f, 500f))
    }

    @Test
    fun scrollingAlongTheEdgeIsNot() {
        swipe.down(10f, 500f, finger = true)
        assertFalse(swipe.move(20f, 530f))
        // it was a scroll: turning right later does not open the panel
        assertFalse(swipe.move(200f, 530f))
        swipe.down(10f, 500f, finger = true)
        assertFalse(swipe.move(0f, 500f))
    }

    @Test
    fun aSecondFingerEndsIt() {
        swipe.down(10f, 500f, finger = true)
        swipe.cancel()
        assertFalse(swipe.move(100f, 500f))
    }
}
