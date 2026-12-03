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

    /** An endless page before its ink is read, and as it really is. */
    private val short = listOf(FeedSheet("e", 1000f, 1414f))
    private val tall = listOf(FeedSheet("e", 1000f, 14140f))

    @Test
    fun aViewDeepDownAnEndlessPageComesBackOnceThePageIsRead() {
        val f = FeedViewport(16f).apply { setSheets(short); startAt("e", 1.5f, -100f, -15000f); onScreenSize(1000f, 1600f) }
        val p = FeedPageViewport(f, "e")
        assertTrue(p.offsetY > -15000f, "clamped to the sheet known so far")
        // a resize and a tap meanwhile are not the reader's scroll
        f.onScreenSize(1000f, 1500f)
        p.transform(0f, 0f, 1f, 0f, 0f)
        f.setSheets(tall)
        f.settle()
        near(1.5f, p.scale)
        near(-100f, p.offsetX)
        near(-15000f, p.offsetY)
        assertFalse(f.moved, "nothing to store: it is the stored view")
        // the same when the page is read before the screen is measured
        val late = FeedViewport(16f).apply { setSheets(short); startAt("e", 1.5f, -100f, -15000f); setSheets(tall); settle(); onScreenSize(1000f, 1600f) }
        near(-15000f, FeedPageViewport(late, "e").offsetY)
        // or among other pages, the next one being on screen meanwhile
        val next = FeedSheet("n", 1000f, 1414f)
        val two = FeedViewport(16f).apply { setSheets(short + next); startAt("e", 1f, 0f, -9000f); onScreenSize(1000f, 1600f) }
        assertEquals(0, two.current)
        two.setSheets(tall + next)
        two.settle()
        near(-9000f, FeedPageViewport(two, "e").offsetY)
        assertEquals(0, two.current)
    }

    @Test
    fun theStoredViewIsBroughtBackOnlyUntilThePageIsReadOrTheReaderMoves() {
        val open = { FeedViewport(16f).apply { setSheets(short); startAt("e", 1f, 0f, -9000f); onScreenSize(1000f, 1600f) } }
        val read = open().apply { setSheets(tall); settle(); transform(0f, 500f, 1f, 0f, 0f) }
        assertTrue(read.moved)
        read.setSheets(listOf(FeedSheet("e", 1000f, 20000f)))
        near(-8500f, FeedPageViewport(read, "e").offsetY)
        // scrolled before it was read: the reader's place stays
        val scrolled = open().apply { transform(0f, 200f, 1f, 0f, 0f) }
        val y = FeedPageViewport(scrolled, "e").offsetY
        scrolled.setSheets(tall)
        scrolled.settle()
        near(y, FeedPageViewport(scrolled, "e").offsetY)
        assertTrue(scrolled.moved)
        // read before the screen was measured: a turned screen keeps its fit
        val turned = FeedViewport(16f).apply { setSheets(tall); startAt("e", 1f, 0f, -3000f); settle(); onScreenSize(1000f, 1600f); onScreenSize(1600f, 1000f) }
        near(1.6f, turned.scale)
        near(-4800f, FeedPageViewport(turned, "e").offsetY)
    }

    @Test
    fun onlyTheReadersOwnMoveIsWorthStoring() {
        val f = feed(at = "p4")
        assertFalse(f.moved)
        f.onScreenSize(1000f, 700f)
        f.onScreenSize(1000f, 1600f)
        assertFalse(f.moved, "a keyboard")
        f.setSheets(sheets(12))
        assertFalse(f.moved)
        for (move in listOf<FeedViewport.() -> Unit>(
            { transform(0f, -10f, 1f, 0f, 0f) }, { scrollBy(0f, -10f) }, { scrollTo("p5") }, { scrollToFraction(0.1f) }, { fitWidth("p4") },
            { centerOn("p4", InkRect(0f, 0f, 10f, 10f)) }, { restore("p4", 1f, 0f, 0f) },
        )) assertTrue(feed(at = "p4").apply(move).moved)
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
    fun aKeyboardDoesNotTurnThePage() {
        val f = feed()
        // page 1 takes the lower 60 %: the one being read
        f.transform(0f, -(1430f - 640f + 16f), 1f, 0f, 0f)
        assertEquals(1, f.current)
        near(640f, FeedPageViewport(f, "p1").offsetY)
        // a keyboard slides in over it, step by step
        for (h in 1500 downTo 600 step 100) {
            f.onScreenSize(1000f, h.toFloat())
            assertEquals(1, f.current, "height $h")
            assertEquals("p1", f.held)
            assertTrue(FeedPageViewport(f, "p1").visiblePaper().height >= 600 * 0.25f - 0.01f)
        }
        // and out again
        for (h in 700..1600 step 100) {
            f.onScreenSize(1000f, h.toFloat())
            assertEquals(1, f.current, "height $h")
        }
        // a page whose top is in view does not move
        val top = feed(at = "p4")
        top.onScreenSize(1000f, 500f)
        near(16f, FeedPageViewport(top, "p4").offsetY)
        // the reader's scroll decides again
        f.transform(0f, 1500f, 1f, 0f, 0f)
        assertEquals(0, f.current)
        assertEquals(null, f.held)
    }

    @Test
    fun theLastPageStaysUnderAKeyboardToo() {
        val f = feed(n = 3, height = 500f)
        f.scrollTo("p2")
        for (h in listOf(900f, 450f, 300f, 450f, 1600f)) {
            f.onScreenSize(1000f, h)
            assertEquals(2, f.current, "height $h")
            assertTrue(2 in f.visible)
        }
    }

    @Test
    fun thePageWorkedOnStaysOnScreenThroughANewSize() {
        val f = feed()
        // page 1 was written on and shows 200 px at the bottom, page 0 is the one being read
        f.working = { f.held ?: "p1" }
        f.transform(0f, -(1430f - 1400f + 16f), 1f, 0f, 0f)
        assertEquals(0, f.current)
        for (h in 1500 downTo 700 step 100) {
            f.onScreenSize(1000f, h.toFloat())
            assertEquals("p1", f.held)
            assertTrue(1 in f.visible, "height $h")
            assertEquals(0, f.current)
        }
        // turned: both still there, the place scaled
        f.onScreenSize(1600f, 1000f)
        assertTrue(1 in f.visible)
        f.release()
        assertEquals(null, f.held)
        // one above the screen's top keeps what shows of it
        val up = feed(at = "p4")
        up.transform(0f, -1300f, 1f, 0f, 0f)
        up.working = { "p4" }
        assertEquals(5, up.current)
        up.onScreenSize(1000f, 500f)
        assertTrue(4 in up.visible)
        assertEquals("p4", up.held)
        // a page that is not on screen is not brought there
        val away = feed(at = "p4").apply { working = { "p8" }; onScreenSize(1000f, 700f) }
        assertEquals(4, away.current)
        assertEquals(null, away.held)
    }

    @Test
    fun aTouchEndsAPullOnItsWayBack() {
        val pulled = { feed(n = 2).apply { scrollToFraction(1f); canPull = { true }; transform(0f, -300f, 1f, 0f, 0f) } }
        val f = pulled()
        val y = FeedPageViewport(f, "p1").offsetY + 150f
        f.touched()
        assertEquals(300f, f.over, "still being pulled")
        assertTrue(f.letGo())
        f.pullBack(180f)
        assertEquals(180f, f.over)
        f.touched() // a pen: nothing else would take the rest back
        assertEquals(0f, f.over)
        near(y, FeedPageViewport(f, "p1").offsetY)
        f.pullBack(100f)
        assertEquals(0f, f.over, "a late frame of the way back")
        assertFalse(f.letGo())
        // the way back by itself, and a spring that goes past
        val g = pulled()
        g.letGo()
        for (v in listOf(200f, 50f, -3f, 2f)) g.pullBack(v)
        assertEquals(0f, g.over)
        // the thumb or a jump ends it too
        assertEquals(0f, pulled().apply { letGo(); scrollToFraction(0.5f); pullBack(90f) }.over)
        assertEquals(0f, pulled().apply { letGo(); scrollTo("p0"); pullBack(90f) }.over)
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
