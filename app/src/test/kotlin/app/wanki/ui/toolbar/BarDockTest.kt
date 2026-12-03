package app.wanki.ui.toolbar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BarDockTest {
    private val m = BarMetrics(margin = 8f, snap = 48f, stick = 24f, release = 96f)
    private val w = 1000f
    private val h = 600f

    @Test
    fun nearASideEdgeItStands() {
        assertEquals(BarSide.LEFT, BarDock.side(48f, w, BarSide.FREE, m))
        assertEquals(BarSide.FREE, BarDock.side(49f, w, BarSide.FREE, m))
        assertEquals(BarSide.RIGHT, BarDock.side(952f, w, BarSide.FREE, m))
        assertEquals(BarSide.FREE, BarDock.side(951f, w, BarSide.FREE, m))
    }

    @Test
    fun aStandingBarIsPulledOffFartherThanItSticks() {
        assertEquals(BarSide.LEFT, BarDock.side(96f, w, BarSide.LEFT, m))
        assertEquals(BarSide.FREE, BarDock.side(97f, w, BarSide.LEFT, m))
        assertEquals(BarSide.RIGHT, BarDock.side(904f, w, BarSide.RIGHT, m))
        // the other edge does not know about it
        assertEquals(BarSide.FREE, BarDock.side(930f, w, BarSide.LEFT, m))
    }

    @Test
    fun draggingTurnsItAndBack() {
        var s = BarSpot.Default
        s = BarDock.dragged(500f, 500f, 300f, w, h, s.side, m)
        assertEquals(BarSpot(BarSide.FREE, 0.5f, 0.5f), s)
        s = BarDock.dragged(30f, 130f, 300f, w, h, s.side, m)
        assertEquals(BarSide.LEFT, s.side)
        s = BarDock.dragged(80f, 80f, 450f, w, h, s.side, m)
        assertEquals(BarSide.LEFT, s.side)
        assertEquals(0.75f, s.y)
        s = BarDock.dragged(200f, 200f, 450f, w, h, s.side, m)
        assertEquals(BarSide.FREE, s.side)
    }

    @Test
    fun itStaysOnTheCanvas() {
        // dragged past the corner
        val s = BarDock.dragged(500f, 2000f, -50f, w, h, BarSide.FREE, m)
        assertEquals(1000f - 300f - 8f to 8f, BarDock.corner(s, 300f, 48f, w, h, m))
        // a standing bar keeps to its edge
        assertEquals(8f to 100f, BarDock.corner(BarSpot(BarSide.LEFT, 0.3f, 0.5f), 48f, 400f, w, h, m))
        assertEquals(944f to 192f, BarDock.corner(BarSpot(BarSide.RIGHT, 0.3f, 1f), 48f, 400f, w, h, m))
        // one that does not fit is centred
        assertEquals(-50f, BarDock.corner(BarSpot(BarSide.FREE, 0.1f, 0f), 1100f, 48f, w, h, m).first)
    }

    @Test
    fun letGoNearTheTopOrBottomItSticks() {
        // its top edge 20 px under the margin
        assertEquals(0f, BarDock.dropped(BarSpot(BarSide.FREE, 0.5f, (28f + 24f) / h), 48f, h, m).y)
        assertEquals(1f, BarDock.dropped(BarSpot(BarSide.FREE, 0.5f, (h - 28f - 24f) / h), 48f, h, m).y)
        val middle = BarSpot(BarSide.FREE, 0.5f, 0.4f)
        assertEquals(middle, BarDock.dropped(middle, 48f, h, m))
        val below = BarSpot(BarSide.FREE, 0.5f, (8f + 25f + 24f) / h)
        assertEquals(below, BarDock.dropped(below, 48f, h, m))
    }

    @Test
    fun calledAtAPointItIsAboveIt() {
        val s = BarDock.called(500f, 300f, 48f, w, h, 24f, m)
        assertEquals(BarSide.FREE, s.side)
        val (x, y) = BarDock.corner(s, 300f, 48f, w, h, m)
        assertEquals(350f, x, 0.01f)
        assertEquals(300f - 24f - 48f, y, 0.01f)
    }

    @Test
    fun calledAtTheTopItIsUnderThePoint() {
        val s = BarDock.called(500f, 40f, 48f, w, h, 24f, m)
        assertEquals(40f + 24f, BarDock.corner(s, 300f, 48f, w, h, m).second, 0.01f)
    }

    @Test
    fun calledAtTheEdgeItStandsThere() {
        assertEquals(BarSpot(BarSide.RIGHT, 0.98f, 0.5f), BarDock.called(980f, 300f, 48f, w, h, 24f, m))
        assertEquals(BarSide.LEFT, BarDock.called(10f, 300f, 48f, w, h, 24f, m).side)
    }

    @Test
    fun aCanvasWithoutASizeChangesNothing() {
        assertEquals(BarSpot.Default, BarDock.called(10f, 10f, 48f, 0f, 0f, 24f, m))
        assertEquals(BarSpot.Default, BarDock.dragged(1f, 1f, 1f, 0f, 0f, BarSide.FREE, m))
    }

    @Test
    fun popupsOpenTowardsThePage() {
        fun popup(side: BarSide, l: Float, t: Float, ph: Float = 200f) = BarDock.popup(side, l, t, l + 44f, t + 44f, 240f, ph, w, h, 8f, 8f)
        assertEquals(60f + 8f to 222f, popup(BarSide.LEFT, 16f, 300f))
        assertEquals(940f - 8f - 240f to 222f, popup(BarSide.RIGHT, 940f, 300f))
        assertEquals(402f to 72f, popup(BarSide.FREE, 500f, 20f))
        // no room under it
        assertEquals(402f to 500f - 8f - 200f, popup(BarSide.FREE, 500f, 500f))
        // kept in the window
        assertEquals(8f, popup(BarSide.FREE, 0f, 20f).first)
        assertTrue(popup(BarSide.LEFT, 16f, 580f).second <= h - 200f - 8f)
    }

    @Test
    fun theHandChoosesTheOtherSide() {
        assertEquals(BarSide.LEFT, BarSpot.forHand(leftHanded = false).side)
        assertEquals(BarSide.RIGHT, BarSpot.forHand(leftHanded = true).side)
    }

    @Test
    fun theSpotIsStored() {
        for (s in listOf(BarSpot.Default, BarSpot(BarSide.RIGHT, 0.98f, 0.25f))) assertEquals(s, BarSpot.decode(s.encode()))
        for (bad in listOf("", "FREE", "UP:0:0", "FREE:x:0", "FREE:NaN:0")) assertEquals(BarSpot.Default, BarSpot.decode(bad))
        assertEquals(BarSpot(BarSide.FREE, 1f, 0f), BarSpot.decode("FREE:7:-3"))
    }
}
