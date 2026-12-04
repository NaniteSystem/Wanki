package app.wanki.ink

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InsertSpaceTest {
    private fun box(l: Float, t: Float, r: Float, b: Float) = InkRect(l, t, r, b)
    /** A line of three words, the top at [y]. */
    private fun words(y: Float) = listOf(box(100f, y, 200f, y + 30f), box(220f, y + 4f, 400f, y + 40f), box(430f, y - 3f, 600f, y + 28f))
    private val sheet = box(0f, 0f, 1000f, 1414f)

    @Test
    fun mostOfItDecides() {
        assertTrue(InsertSpace.isBelow(box(0f, 95f, 10f, 130f), 100f))
        assertFalse(InsertSpace.isBelow(box(0f, 60f, 10f, 110f), 100f))
        assertTrue(InsertSpace.isBelow(box(0f, 100f, 10f, 100f), 100f))
    }

    @Test
    fun upAsFarAsTheWritingAbove() {
        assertEquals(60f, InsertSpace.room(listOf(box(0f, 0f, 500f, 40f)), listOf(box(0f, 100f, 500f, 130f)), 0f), 0.01f)
        // what is above is beside: it does not hold
        val beside = listOf(box(0f, 0f, 100f, 40f), box(600f, 0f, 700f, 90f))
        assertEquals(60f, InsertSpace.room(beside, listOf(box(0f, 100f, 90f, 130f), box(300f, 100f, 400f, 130f)), 0f), 0.01f)
        assertEquals(100f, InsertSpace.room(emptyList(), listOf(box(0f, 100f, 90f, 130f)), 0f), 0.01f)
        // already touching
        assertEquals(0f, InsertSpace.room(listOf(box(0f, 0f, 90f, 120f)), listOf(box(0f, 100f, 90f, 130f)), 0f))
        assertEquals(Float.POSITIVE_INFINITY, InsertSpace.room(emptyList(), listOf(box(0f, 100f, 90f, 130f)), null))
        assertEquals(0f, InsertSpace.room(emptyList(), emptyList(), 0f))
    }

    @Test
    fun aDotHasAPlaceToo() = assertEquals(50f, InsertSpace.room(listOf(box(5f, 10f, 5f, 10f)), listOf(box(5f, 60f, 5f, 60f)), 0f), 0.01f)

    @Test
    fun theDragIsLimited() {
        assertEquals(-60f, InsertSpace.limit(-100f, 60f, null))
        assertEquals(-40f, InsertSpace.limit(-40f, 60f, 10f))
        assertEquals(10f, InsertSpace.limit(80f, 60f, 10f))
        assertEquals(80f, InsertSpace.limit(80f, 60f, null))
        assertEquals(0f, InsertSpace.limit(80f, 60f, -5f))
        assertEquals(1384f, InsertSpace.roomBelow(listOf(box(0f, 0f, 1f, 30f)), 1414f))
        assertEquals(0f, InsertSpace.roomBelow(listOf(box(0f, 0f, 1f, 1500f)), 1414f))
    }

    @Test
    fun wholeLinesGo() {
        val moved = words(1200f) + words(1260f) + words(1320f)
        // the lowest line reaches 1360: there is room for 54
        assertEquals(emptyList(), InsertSpace.overflow(moved, 54f, 1414f))
        // only a word of the last line is over the edge
        assertEquals(listOf(6, 7, 8), InsertSpace.overflow(moved, 56f, 1414f))
        assertEquals((3..8).toList(), InsertSpace.overflow(moved, 120f, 1414f))
        assertEquals((0..8).toList(), InsertSpace.overflow(moved, 400f, 1414f))
        assertEquals(emptyList(), InsertSpace.overflow(moved, -400f, 1414f))
    }

    @Test
    fun aPictureTakesWhatIsBelowItAlong() {
        // the picture does not fit, so the line under it goes with it; the line beside it belongs to the same row
        val moved = listOf(box(100f, 1000f, 400f, 1300f), box(500f, 1150f, 700f, 1190f), box(100f, 1310f, 300f, 1340f))
        assertEquals(listOf(0, 1, 2), InsertSpace.overflow(moved, 200f, 1414f))
    }

    @Test
    fun whatHungOverTheEdgeStays() {
        val moved = listOf(box(100f, 1300f, 200f, 1340f), box(100f, 1400f, 200f, 1500f))
        assertEquals(emptyList(), InsertSpace.overflow(moved, 50f, 1414f))
        assertEquals(listOf(0), InsertSpace.overflow(moved, 100f, 1414f))
    }

    @Test
    fun onTopOfTheNextPage() {
        val block = box(100f, 1380f, 600f, 1450f)
        assertEquals(InsertSpace.Place(-1330f, 0f), InsertSpace.place(block, null, sheet, 50f, 0f, false))
        // free room on top
        assertEquals(InsertSpace.Place(-1330f, 0f), InsertSpace.place(block, box(0f, 130f, 500f, 900f), sheet, 50f, 0f, false))
        // what is there makes room
        assertEquals(InsertSpace.Place(-1330f, 52f), InsertSpace.place(block, box(0f, 80f, 500f, 900f), sheet, 50f, 0f, false))
        // a full page: a new one
        assertNull(InsertSpace.place(block, box(0f, 80f, 500f, 1400f), sheet, 50f, 0f, false))
        assertEquals(InsertSpace.Place(-1330f, 52f), InsertSpace.place(block, box(0f, 80f, 500f, 1400f), sheet, 50f, 0f, true))
    }

    @Test
    fun onTheLinesOfThePaper() {
        val p = InsertSpace.place(box(100f, 1380f, 600f, 1420f), box(0f, 80f, 500f, 900f), sheet, 60f, 56f, false)!!
        assertEquals(0f, -p.dy % 56f)
        assertEquals(0f, p.shift % 56f)
        assertTrue(1380f + p.dy >= 60f && 1380f + p.dy < 116f)
        assertTrue(80f + p.shift >= 1420f + p.dy)
    }
}
