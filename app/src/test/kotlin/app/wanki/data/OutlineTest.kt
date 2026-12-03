package app.wanki.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OutlineTest {
    private fun item(id: String, level: Int, page: String = "p", y: Float? = null, collapsed: Boolean = false) =
        OutlineItemEntity(id = id, pageId = page, title = id, level = level, y = y, position = 0, collapsed = collapsed, createdAt = 0)

    /** "a1 b2 c3" = items a, b, c of levels 1, 2, 3. */
    private fun list(s: String) = s.split(' ').filter { it.isNotEmpty() }.map { item(it.dropLast(1), it.last().digitToInt()) }
    private fun show(items: List<OutlineItemEntity>) = items.joinToString(" ") { it.id + it.level }

    private val book = list("a1 b2 c3 d2 e1 f2")

    @Test
    fun blockIsTheItemWithWhatIsUnderIt() {
        assertEquals(0..3, Outline.block(book, 0))
        assertEquals(1..2, Outline.block(book, 1))
        assertEquals(5..5, Outline.block(book, 5))
        assertTrue(Outline.hasChildren(book, 4))
        assertFalse(Outline.hasChildren(book, 3))
        // a level may be skipped: the deeper one is still under it
        assertEquals(0..1, Outline.block(list("a1 b3 c1"), 0))
    }

    @Test
    fun collapsedItemsHideWhatIsUnderThem() {
        fun visible(vararg collapsed: String) =
            Outline.visible(book.map { it.copy(collapsed = it.id in collapsed) }) { it }.joinToString("") { it.id }
        assertEquals("abcdef", visible())
        assertEquals("aef", visible("a"))
        assertEquals("abdef", visible("b"))
        assertEquals("aef", visible("a", "b"))
        assertEquals("abcde", visible("e"))
    }

    @Test
    fun anItemMovesWithWhatIsUnderIt() {
        assertEquals("e1 f2 a1 b2 c3 d2", show(Outline.moved(book, "a", null)))
        assertEquals("e1 f2 a1 b2 c3 d2", show(Outline.moved(book, "e", "a")))
        assertEquals("a1 d2 b2 c3 e1 f2", show(Outline.moved(book, "b", "e")))
        // into itself, to or from nowhere: nothing changes
        assertEquals(book, Outline.moved(book, "a", "c"))
        assertEquals(book, Outline.moved(book, "a", "a"))
        assertEquals(book, Outline.moved(book, "x", "a"))
        assertEquals(book, Outline.moved(book, "a", "x"))
    }

    @Test
    fun aDropOnTheScreenGivesThePlaceInTheWholeList() {
        // «a» dragged below «e» while its children stay where they were drawn
        assertEquals("f", Outline.dropBefore(book, listOf("b", "c", "d", "e", "a", "f"), "a"))
        assertEquals(null, Outline.dropBefore(book, listOf("b", "c", "d", "e", "f", "a"), "a"))
        // dropped among its own children: before what follows them, so nothing moves
        assertEquals("e", Outline.dropBefore(book, listOf("b", "a", "c", "d", "e", "f"), "a"))
        assertEquals(book, Outline.moved(book, "a", "e"))
        // hidden items under a collapsed one are passed over whole
        val folded = book.map { if (it.id == "a") it.copy(collapsed = true) else it }
        assertEquals("a", Outline.dropBefore(folded, listOf("e", "a", "f"), "e"))
        assertEquals("e1 f2 a1 b2 c3 d2", show(Outline.moved(folded, "e", "a")))
    }

    @Test
    fun levelsShiftTogetherAndStayWithinThree() {
        assertEquals("a1 b1 c2 d2 e1 f2", show(Outline.shifted(book, "b", -1)))
        assertEquals("a1 b3 c3 d2 e1 f2", show(Outline.shifted(book, "b", 1)))
        assertEquals(book, Outline.shifted(book, "a", -1))
        assertEquals(book, Outline.shifted(book, "c", 1))
        assertEquals(book, Outline.shifted(book, "x", 1))
        assertEquals(listOf(1, 1, 3, 3), listOf(0, 1, 3, 4).map(Outline::level))
    }

    @Test
    fun removingAnItemLiftsWhatIsUnderItAndUndoPutsItBack() {
        for (id in book.map { it.id }) {
            val without = Outline.without(book, id)
            assertFalse(without.any { it.id == id })
            assertEquals(show(book), show(Outline.putBack(without, book, id)), "undo of removing $id")
        }
        assertEquals("b1 c2 d1 e1 f2", show(Outline.without(book, "a")))
        // a child moved to another level since keeps it
        val later = Outline.shifted(Outline.without(book, "a"), "d", 1)
        assertEquals("a1 b2 c3 d2 e1 f2", show(Outline.putBack(later, book, "a")))
        val deeper = Outline.shifted(Outline.without(book, "a"), "d", 2)
        assertEquals("d3", show(Outline.putBack(deeper, book, "a").filter { it.id == "d" }))
        // put back twice, or something that was never there: nothing
        assertEquals(book, Outline.putBack(book, book, "a"))
        assertEquals(book, Outline.putBack(book, book, "x"))
        // what followed it is gone: before the next one that is there, else at the end
        assertEquals("a1 b2 c3 f2", show(Outline.putBack(list("a1 b2 f2"), list("a1 b2 c3 d2 f2"), "c")))
        assertEquals("a1 b2", show(Outline.putBack(list("a1"), list("a1 b2"), "b")))
    }

    @Test
    fun aNewItemGoesToItsPlaceInReadingOrderAndIsSeen() {
        val places = listOf(
            OutlinePlace(item("a", 1, "p1"), 0), OutlinePlace(item("b", 2, "p1", 500f), 0), OutlinePlace(item("c", 1, "p3"), 2),
        )
        assertEquals(1, Outline.insertAt(places, 0, 100f))
        assertEquals(2, Outline.insertAt(places, 0, 500f))
        assertEquals(2, Outline.insertAt(places, 1, 0f))
        assertEquals(3, Outline.insertAt(places, 2, 0f))
        assertEquals(0, Outline.insertAt(emptyList(), 5, 0f))
        // the collapsed items above it open, the others stay closed
        val folded = book.map { it.copy(collapsed = true) }
        assertEquals(listOf("b", "c", "d", "e", "f"), Outline.opened(folded, 4, 2).filter { it.collapsed }.map { it.id })
        assertEquals(listOf("c", "d", "e", "f"), Outline.opened(folded, 3, 3).filter { it.collapsed }.map { it.id })
        assertEquals(6, Outline.opened(folded, 4, 1).count { it.collapsed })
    }

    @Test
    fun titleIsOneShortLine() {
        assertEquals("Предел функции", Outline.title("  Предел \n\n функции "))
        assertEquals("", Outline.title(" \n "))
        val long = Outline.title("слово ".repeat(50))
        assertTrue(long.length <= 121 && long.endsWith("слово…"), long)
        assertEquals(121, Outline.title("漢".repeat(200)).length)
    }
}
