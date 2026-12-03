package app.wanki.input

import app.wanki.ink.InkAffine
import app.wanki.ink.InkRect
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FeedLayoutTest {
    private fun portrait(id: String) = FeedSheet(id, 1000f, 1414f)
    private val mixed = FeedLayout(listOf(portrait("a"), FeedSheet("b", 1414f, 1000f), FeedSheet("c", 1000f, 2828f)), 20f)

    private fun assertNear(expected: Float, actual: Float, message: String = "") = assertTrue(abs(expected - actual) < 0.01f, "$message expected $expected was $actual")

    @Test
    fun sheetsFollowEachOtherWithTheGap() {
        assertEquals(listOf(0.0, 1434.0, 2454.0), (0..2).map(mixed::top))
        assertEquals(5282.0, mixed.height)
        assertEquals(1414f, mixed.width)
        assertEquals(-707.0, mixed.left(1))
        assertEquals(listOf(0, 1, 2, -1), listOf("a", "b", "c", "x").map(mixed::indexOf))
    }

    @Test
    fun aPointBelongsToTheSheetUnderIt() {
        assertEquals(0, mixed.pageAt(0.0, 100.0, 0f))
        assertEquals(2, mixed.pageAt(-499.0, 5000.0, 0f))
        // the gap belongs to nobody, or half to each neighbour with slack
        assertNull(mixed.pageAt(0.0, 1424.0, 0f))
        assertEquals(0, mixed.pageAt(0.0, 1423.0, 10f))
        assertEquals(1, mixed.pageAt(0.0, 1425.0, 10f))
        // beside a portrait sheet; a landscape one is wider
        assertNull(mixed.pageAt(600.0, 100.0, 0f))
        assertEquals(1, mixed.pageAt(600.0, 1500.0, 0f))
        // above the first and below the last sheet, with any slack
        assertNull(mixed.pageAt(0.0, -15.0, 500f))
        assertNull(mixed.pageAt(0.0, 5300.0, 500f))
        assertNull(FeedLayout(emptyList(), 20f).pageAt(0.0, 0.0, 0f))
    }

    @Test
    fun screenAndPageCoordinatesGoBothWays() {
        val view = FeedView(1.6f, 800.0, -3000.0)
        for (p in listOf(FeedPoint(0, 0f, 0f), FeedPoint(1, 1414f, 1000f), FeedPoint(2, 33.5f, 2000.25f))) {
            val (x, y) = view.toScreen(mixed, p)
            val back = view.toPage(mixed, p.page, x, y)
            assertNear(p.x, back.x)
            assertNear(p.y, back.y)
        }
        // the corner of page b: x = 800 − 707 × 1.6, y = −3000 + 1434 × 1.6
        assertNear(-331.2f, view.pageX(mixed, 1))
        assertNear(-705.6f, view.pageY(mixed, 1))
        assertNear(-331.2f, view.toScreen(mixed, FeedPoint(1, 0f, 0f)).first)
        // the point under the finger names its page
        val at = view.pageAt(mixed, 800f, 500f)!!
        assertEquals(1, at.page)
        assertNear(707f, at.x)
        assertNear((500f + 705.6f) / 1.6f, at.y)
    }

    @Test
    fun aPageFarDownKeepsItsPrecision() {
        val long = FeedLayout(List(2000) { portrait("p$it") }, 20f)
        val view = FeedView(8f, 540.0, -long.top(1990) * 8)
        val (x, y) = view.toScreen(long, FeedPoint(1990, 500.1f, 10.2f))
        val back = view.toPage(long, 1990, x, y)
        assertNear(500.1f, back.x)
        assertNear(10.2f, back.y)
    }

    @Test
    fun zoomKeepsThePointUnderTheFingers() {
        val view = FeedView(1f, 500.0, -2000.0)
        val before = view.toPage(mixed, 1, 300f, 700f)
        val after = view.zoomed(2.5f, 300f, 700f).toPage(mixed, 1, 300f, 700f)
        assertNear(before.x, after.x)
        assertNear(before.y, after.y)
    }

    @Test
    fun visiblePagesAndTheCurrentOne() {
        assertEquals(0..0, mixed.visible(0.0, 1000.0))
        assertEquals(0..1, mixed.visible(1000.0, 1500.0))
        assertEquals(0..2, mixed.visible(-100.0, 9000.0))
        // only the gap: the page next to it
        assertEquals(1, mixed.visible(1418.0, 1430.0).count())
        // a sheet that only touches the screen's edge does not show: the one above a page that was jumped to
        assertEquals(1..1, mixed.visible(1414.0, 2000.0))
        assertEquals(1..1, mixed.visible(1500.0, 2454.0))
        assertEquals(0..1, mixed.visible(1410.0, 2000.0))
        assertEquals(IntRange.EMPTY, FeedLayout(emptyList(), 0f).visible(0.0, 100.0))
        assertEquals(0, mixed.current(0.0, 1500.0))
        assertEquals(1, mixed.current(1200.0, 2400.0))
        assertEquals(2, mixed.current(2000.0, 4000.0))
        assertEquals(-1, FeedLayout(emptyList(), 0f).current(0.0, 100.0))
        // several whole pages: the one in the middle
        val small = FeedLayout(List(5) { FeedSheet("$it", 100f, 100f) }, 10f)
        assertEquals(2, small.current(0.0, 540.0))
    }

    @Test
    fun theFeedStaysOnScreen() {
        val l = FeedLayout(List(3) { portrait("$it") }, 20f)
        val w = 1000f
        val h = 1600f
        // the start: a gap above the first page; narrower than the screen: centred
        assertEquals(FeedView(1f, 500.0, 20.0), FeedLimits.clamp(FeedView(1f, 900.0, 700.0), l, w, h))
        // the end: a quarter of the screen left below the last page
        val end = FeedLimits.clamp(FeedView(1f, 500.0, -99999.0), l, w, h)
        assertEquals(1200.0, l.height + end.y)
        // zoomed in: the edges of the sheet stop at the edges of the screen
        assertEquals(1000.0, FeedLimits.clamp(FeedView(2f, 5000.0, -100.0), l, w, h).x)
        assertEquals(0.0, FeedLimits.clamp(FeedView(2f, -5000.0, -100.0), l, w, h).x)
        assertEquals(0f, FeedLimits.fraction(FeedView(1f, 500.0, 20.0), l, h))
        assertEquals(1f, FeedLimits.fraction(end, l, h))
        for (f in listOf(0f, 0.3f, 1f)) assertNear(f, FeedLimits.fraction(FeedView(1f, 500.0, FeedLimits.yAt(f, l, 1f, h)), l, h))
        // a feed shorter than the screen does not scroll
        val one = FeedLayout(listOf(FeedSheet("a", 1000f, 500f)), 20f)
        assertEquals(FeedLimits.maxY(one, 1f), FeedLimits.minY(one, 1f, h))
        assertEquals(0f, FeedLimits.fraction(FeedView(1f, 500.0, 20.0), one, h))
    }

    @Test
    fun pullingPastTheEnd() {
        // room first, then pull
        assertEquals(FeedLimits.Pull(-30f, 0f), FeedLimits.pull(0f, 100f, -30f))
        assertEquals(FeedLimits.Pull(-10f, 20f), FeedLimits.pull(0f, 10f, -30f))
        assertEquals(FeedLimits.Pull(0f, 50f), FeedLimits.pull(20f, 0f, -30f))
        // back down: the pull goes before anything scrolls
        assertEquals(FeedLimits.Pull(0f, 20f), FeedLimits.pull(50f, 0f, 30f))
        assertEquals(FeedLimits.Pull(10f, 0f), FeedLimits.pull(20f, 0f, 30f))
        assertEquals(FeedLimits.Pull(30f, 0f), FeedLimits.pull(0f, 0f, 30f))
    }

    @Test
    fun thumbAndFractionGoBothWays() {
        assertEquals(0f, FeedScrub.thumbTop(0f, 1000f, 100f))
        assertEquals(900f, FeedScrub.thumbTop(1f, 1000f, 100f))
        assertEquals(0.5f, FeedScrub.fraction(450f, 1000f, 100f))
        assertEquals(1f, FeedScrub.fraction(2000f, 1000f, 100f))
        assertEquals(0f, FeedScrub.fraction(10f, 50f, 100f))
    }

    @Test
    fun aMovedSelectionKeepsItsCentreOnThePage() {
        val sheet = InkRect(0f, 0f, 1000f, 1414f)
        val box = InkRect(400f, 1200f, 600f, 1300f) // centre (500, 1250)
        val inside = InkAffine.translate(50f, 100f)
        assertSame(inside, FeedSelection.limit(inside, box, sheet))
        val m = FeedSelection.limit(InkAffine.translate(-700f, 900f), box, sheet)
        assertEquals(0f to 1414f, m.apply(box.centerX, box.centerY))
    }
}
