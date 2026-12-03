package app.wanki.input

import app.wanki.ink.InkRect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeedPagesTest {
    private val ids = List(100) { "p$it" }

    // --- the window of loaded pages

    @Test
    fun visiblePagesAndTheirNeighboursAreLoaded() {
        assertEquals(4..7, FeedWindow.need(5..6, 100))
        assertEquals(0..1, FeedWindow.need(0..0, 100))
        assertEquals(98..99, FeedWindow.need(99..99, 100))
        assertEquals(0..0, FeedWindow.need(0..0, 1))
        assertTrue(FeedWindow.need(IntRange.EMPTY, 100).isEmpty())
        assertTrue(FeedWindow.need(0..0, 0).isEmpty())
        // a view kept from a longer entry
        assertEquals(2..2, FeedWindow.need(5..6, 3))
    }

    @Test
    fun theOpeningPageIsReadBeforeItsNeighbours() {
        val c = FeedWindow.change(ids, setOf("p10"), 10..10, settled = false)
        assertEquals(emptyList(), c.load)
        assertEquals(listOf("p9", "p11"), FeedWindow.change(ids, setOf("p10"), 10..10).load)
    }

    @Test
    fun visiblePagesComeFirst() {
        assertEquals(listOf("p5", "p6", "p4", "p7"), FeedWindow.change(ids, emptySet(), 5..6).load)
    }

    @Test
    fun farPagesAreUnloadedAndEdgeOnesStay() {
        val loaded = setOf("p3", "p4", "p5", "p6", "p7")
        // one page further down: the page two above the visible one stays
        val c = FeedWindow.change(ids, loaded, 5..6)
        assertEquals(emptyList(), c.load)
        assertEquals(emptyList(), c.unload)
        val d = FeedWindow.change(ids, loaded, 6..7)
        assertEquals(listOf("p8"), d.load)
        assertEquals(listOf("p3"), d.unload)
    }

    @Test
    fun aJumpUnloadsEverythingButThePinnedPages() {
        val c = FeedWindow.change(ids, setOf("p1", "p2", "p3"), 80..80, pinned = setOf("p2"))
        assertEquals(listOf("p80", "p79", "p81"), c.load)
        assertEquals(listOf("p1", "p3"), c.unload)
    }

    @Test
    fun deletedPagesAreUnloaded() {
        assertEquals(listOf("gone"), FeedWindow.change(ids, setOf("gone", "p5"), 5..5).unload)
        assertEquals(emptyList(), FeedWindow.change(ids, setOf("gone"), 5..5, pinned = setOf("gone")).unload)
    }

    @Test
    fun memoryDoesNotGrowWithTheEntry() {
        // scrolling through 100 pages, two on screen at a time
        var loaded = emptySet<String>()
        var most = 0
        for (i in 0 until 99) {
            val c = FeedWindow.change(ids, loaded, i..i + 1)
            loaded = loaded + c.load - c.unload.toSet()
            most = maxOf(most, loaded.size)
            assertTrue(ids[i] in loaded && ids[i + 1] in loaded)
        }
        assertTrue(most <= 6, "at most $most pages in memory")
    }

    @Test
    fun backgroundsShareTheMemoryOfOnePage() {
        assertEquals(PageBackgrounds.MIN_SIDE, FeedWindow.backgroundSide(4000, visible = false, visibleCount = 2))
        assertEquals(4000, FeedWindow.backgroundSide(4000, visible = true, visibleCount = 1))
        assertEquals(2048, FeedWindow.backgroundSide(4000, visible = true, visibleCount = 4))
        assertEquals(1500, FeedWindow.backgroundSide(1500, visible = true, visibleCount = 2))
        assertEquals(PageBackgrounds.MIN_SIDE, FeedWindow.backgroundSide(4000, visible = true, visibleCount = 100))
    }

    // --- pages that add themselves

    private val sheet = InkRect(0f, 0f, 1000f, 1414f)
    private fun ink(bottom: Float) = InkRect(100f, bottom - 40f, 300f, bottom)
    private fun afterStroke(index: Int, bottom: Float, endless: Boolean = false, adding: Boolean = false, on: InkRect = sheet) =
        AutoPage.afterStroke(index, 5, ink(bottom), on, endless, adding)

    @Test
    fun writingAtTheBottomOfTheLastPageAddsOne() {
        assertTrue(afterStroke(4, 1300f))
        assertTrue(afterStroke(4, 1414f * 0.851f))
        assertFalse(afterStroke(4, 1414f * 0.849f))
        // the bottom of a landscape sheet is elsewhere
        assertTrue(afterStroke(4, 900f, on = InkRect(0f, 0f, 1414f, 1000f)))
    }

    @Test
    fun onlyTheLastPageAndOnlyOnce() {
        assertFalse(afterStroke(3, 1400f), "a page follows already (even an empty one)")
        assertFalse(afterStroke(-1, 1400f))
        assertFalse(afterStroke(4, 1400f, adding = true))
        assertFalse(afterStroke(4, 1400f, endless = true), "an endless page grows")
    }

    @Test
    fun pullingAddsAPageUnlessTheLastOneIsEmpty() {
        assertTrue(AutoPage.afterPull(lastEmpty = false, endless = false, adding = false))
        assertFalse(AutoPage.afterPull(lastEmpty = true, endless = false, adding = false))
        assertFalse(AutoPage.afterPull(lastEmpty = null, endless = false, adding = false), "not read yet")
        assertFalse(AutoPage.afterPull(lastEmpty = false, endless = true, adding = false))
        assertFalse(AutoPage.afterPull(lastEmpty = false, endless = false, adding = true))
        assertTrue(AutoPage.isEmpty(0, 0, background = false))
        assertFalse(AutoPage.isEmpty(1, 0, background = false))
        assertFalse(AutoPage.isEmpty(0, 1, background = false))
        assertFalse(AutoPage.isEmpty(0, 0, background = true))
    }

    // --- undo across pages

    private class Steps(vararg val left: Pair<String, Int>) {
        val undo = HashMap(left.toMap())
        val redo = HashMap<String, Int>()
        fun canUndo(id: String) = (undo[id] ?: 0) > 0
        fun undo(id: String) = true.also { undo.merge(id, -1, Int::plus); redo.merge(id, 1, Int::plus) }
        fun canRedo(id: String) = (redo[id] ?: 0) > 0
        fun redo(id: String) = true.also { redo.merge(id, -1, Int::plus); undo.merge(id, 1, Int::plus) }
    }

    @Test
    fun undoFollowsTheOrderAcrossPages() {
        val h = FeedHistory()
        listOf("a", "b", "a").forEach(h::edited)
        val s = Steps("a" to 2, "b" to 1)
        assertTrue(h.canUndo(s::canUndo))
        assertFalse(h.canRedo(s::canRedo))
        assertEquals(listOf("a", "b", "a", null), List(4) { h.undo(s::canUndo, s::undo) })
        assertFalse(h.canUndo(s::canUndo))
        assertEquals(listOf("a", "b", "a", null), List(4) { h.redo(s::canRedo, s::redo) })
    }

    @Test
    fun aNewEditEndsRedo() {
        val h = FeedHistory()
        h.edited("a")
        val s = Steps("a" to 1, "b" to 1)
        h.undo(s::canUndo, s::undo)
        h.edited("b")
        assertFalse(h.canRedo(s::canRedo))
        assertEquals("b", h.undo(s::canUndo, s::undo))
    }

    @Test
    fun unloadedPagesAreSkipped() {
        val h = FeedHistory()
        listOf("a", "b").forEach(h::edited)
        val s = Steps("a" to 1)
        assertEquals("a", h.undo(s::canUndo, s::undo))
        val g = FeedHistory()
        listOf("a", "b").forEach(g::edited)
        g.forget("b")
        assertEquals("a", g.undo({ true }, { true }))
    }

    @Test
    fun anOpenGestureKeepsTheStep() {
        val h = FeedHistory()
        h.edited("a")
        assertNull(h.undo({ true }, { false }))
        assertTrue(h.canUndo { true })
    }
}
