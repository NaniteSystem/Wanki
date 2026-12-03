package app.wanki.input

import app.wanki.ink.InkRect
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeedViewportTest {
    private fun sheets(n: Int, height: Float = 1414f) = List(n) { FeedSheet("p$it", 1000f, height) }

    /** A 1000 × 1600 px screen: a portrait page fits its width at zoom 1, the gap is 16 units. */
    private fun feed(n: Int = 10, at: String = "p0", height: Float = 1414f) = FeedViewport(16f).apply {
        setSheets(sheets(n, height))
        startAt(at)
        onScreenSize(1000f, 1600f)
    }

    private fun near(a: Float, b: Float) = assertTrue(abs(a - b) < 0.01f, "$a != $b")

    @Test
    fun opensAtThePageAsWideAsTheScreen() {
        val f = feed(at = "p4")
        assertTrue(f.hasLayout)
        assertEquals(1f, f.scale)
        assertEquals(4, f.current)
        val p = FeedPageViewport(f, "p4")
        near(0f, p.offsetX)
        near(16f, p.offsetY)
        // whichever of the size and the sheets comes last
        val late = FeedViewport(16f).apply { startAt("p4"); onScreenSize(1000f, 1600f); assertFalse(hasLayout); setSheets(sheets(10)) }
        near(16f, FeedPageViewport(late, "p4").offsetY)
        // a page that is gone: the first one
        assertEquals(0, feed(at = "gone").current)
    }

    @Test
    fun opensWithAStoredView() {
        val f = FeedViewport(16f).apply { setSheets(sheets(10)); startAt("p4", 2f, -300f, -700f); onScreenSize(1000f, 1600f) }
        val p = FeedPageViewport(f, "p4")
        near(2f, p.scale)
        near(-300f, p.offsetX)
        near(-700f, p.offsetY)
        // one that would not show the page opens it at its top
        val off = FeedViewport(16f).apply { setSheets(sheets(10)); startAt("p4", 1f, 0f, 9000f); onScreenSize(1000f, 1600f) }
        assertEquals(4, off.current)
        assertTrue(4 in off.visible)
    }

    @Test
    fun onePageMapsScreenToItsOwnUnits() {
        val f = feed(at = "p3")
        val a = FeedPageViewport(f, "p3", InkRect(0f, 0f, 1000f, 1414f))
        val b = FeedPageViewport(f, "p4")
        near(500f, a.toWorldX(500f))
        near(84f, a.toWorldY(100f))
        // the next page begins a gap below
        near(1414f + 16f, a.toWorldY(b.offsetY))
        near(0f, b.toWorldY(b.offsetY))
        // all pages share one zoom, and the zoom of any of them is the feed's
        b.transform(0f, 0f, 2f, 500f, 100f)
        assertEquals(2f, a.scale)
        near(500f, a.toWorldX(500f))
        near(84f, a.toWorldY(100f))
    }

    @Test
    fun aPageSeesOnlyItsOwnBand() {
        val f = feed(at = "p3")
        val a = FeedPageViewport(f, "p3").visibleWorld()
        near(-8f, a.top) // half the gap above, the rest of it is the page before
        near(1422f, a.bottom)
        val b = FeedPageViewport(f, "p4").visibleWorld()
        near(-8f, b.top)
        near(1600f - 16f - 1430f, b.bottom)
        assertEquals(0f, FeedPageViewport(f, "p9").visibleWorld().height)
        assertEquals(InkRect(0f, 0f, 1000f, 1414f), FeedPageViewport(f, "p3").visiblePaper())
        near(154f, FeedPageViewport(f, "p4").visiblePaper().bottom)
        // nothing of it on screen: new things go to the middle of the sheet
        assertEquals(InkRect(0f, 0f, 1000f, 1414f), FeedPageViewport(f, "p9").visiblePaper())
    }

    @Test
    fun scrollingChangesTheCurrentPage() {
        val f = feed()
        f.transform(0f, -2000f, 1f, 0f, 0f)
        assertEquals(1, f.current)
        assertEquals(1..2, f.visible)
        f.scrollTo("p7")
        assertEquals(7, f.current)
        near(16f, FeedPageViewport(f, "p7").offsetY)
        f.scrollTo("nowhere")
        assertEquals(7, f.current)
    }

    @Test
    fun aJumpIsCurrentEvenWhereTheViewCannotShowItAlone() {
        val f = feed(n = 5, height = 200f)
        assertEquals(0, f.current)
        for (i in listOf(1, 3, 4)) { f.scrollTo("p$i"); assertEquals(i, f.current) }
        f.transform(0f, -1f, 1f, 0f, 0f)
        assertEquals(3, f.current, "scrolling decides again: the page in the middle")
    }

    @Test
    fun centersOnAPlaceOfAPage() {
        val f = feed()
        val p = FeedPageViewport(f, "p6")
        p.centerOn(InkRect(400f, 600f, 600f, 700f))
        near(800f, 650f * p.scale + p.offsetY)
        assertEquals(6, f.current)
    }

    @Test
    fun pagesThatComeOrGrowAboveDoNotMoveTheOneBeingRead() {
        val f = feed(at = "p4")
        f.transform(0f, -300f, 1f, 0f, 0f)
        val p = FeedPageViewport(f, "p4")
        val y = p.offsetY
        // imported above
        f.setSheets(listOf(FeedSheet("new", 1000f, 1414f)) + sheets(10))
        near(y, p.offsetY)
        // an endless page above turned out longer, a page below too
        f.setSheets(sheets(10).map { if (it.id == "p1" || it.id == "p8") it.copy(height = 2828f) else it })
        near(y, p.offsetY)
        // the page itself is gone: the one above it stays in view
        f.setSheets(sheets(10).filter { it.id != "p4" })
        assertTrue(f.hasLayout)
        assertTrue(f.current in 2..4)
    }

    @Test
    fun aPageAddedAtTheEndMovesNothing() {
        val f = feed(n = 3, at = "p2")
        f.transform(0f, -200f, 1f, 0f, 0f)
        val y = FeedPageViewport(f, "p2").offsetY
        f.setSheets(sheets(4))
        near(y, FeedPageViewport(f, "p2").offsetY)
    }

    @Test
    fun aTurnedScreenKeepsTheFit() {
        val f = feed(at = "p4")
        f.onScreenSize(1600f, 1000f)
        near(1.6f, f.scale)
        assertEquals(4, f.current)
        near(0f, FeedPageViewport(f, "p4").offsetX)
        // only the height (a keyboard): the zoom and the place stay
        val y = FeedPageViewport(f, "p4").offsetY
        f.onScreenSize(1600f, 500f)
        near(1.6f, f.scale)
        near(y, FeedPageViewport(f, "p4").offsetY)
    }

    @Test
    fun pullingPastTheEnd() {
        val f = feed(n = 2)
        f.transform(0f, -99999f, 1f, 0f, 0f)
        assertEquals(0f, f.over, "nothing to pull for")
        f.canPull = { true }
        val y = FeedPageViewport(f, "p1").offsetY
        f.transform(0f, -100f, 1f, 0f, 0f)
        assertEquals(100f, f.over)
        near(y - 50f, FeedPageViewport(f, "p1").offsetY)
        f.transform(0f, 100f, 1f, 0f, 0f)
        assertEquals(0f, f.over)
        near(y, FeedPageViewport(f, "p1").offsetY)
        // a fling never pulls
        assertFalse(f.scrollBy(0f, -500f))
        assertEquals(0f, f.over)
        // nor does a pinch that zooms
        FeedPageViewport(f, "p1").pinching = true
        f.transform(0f, -100f, 1.3f, 500f, 800f)
        f.transform(0f, -500f, 1f, 500f, 800f)
        f.transform(0f, -500f, 1f, 500f, 800f)
        assertEquals(0f, f.over)
    }

    @Test
    fun theThumbScrollsThroughTheWholeFeed() {
        val f = feed(n = 100)
        assertEquals(0f, f.fraction)
        f.scrollToFraction(1f)
        assertEquals(99, f.current)
        f.scrollToFraction(0.5f)
        assertTrue(f.current in 48..51)
        f.scrollToFraction(0f)
        assertEquals(0, f.current)
    }
}
