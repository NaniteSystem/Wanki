package app.wanki.data

import kotlin.test.Test
import kotlin.test.assertEquals

class PageOrderTest {
    private fun l(s: String) = s.map { it.toString() }
    private fun s(list: List<String>) = list.joinToString("")

    @Test
    fun insertedPages() {
        assertEquals("abXYc", s(PageOrder.inserted(l("abc"), PageOrder.afterLast(l("abc"), setOf("a", "b")), l("XY"))))
        assertEquals("Xabc", s(PageOrder.inserted(l("abc"), -3, l("X"))))
        assertEquals("abcX", s(PageOrder.inserted(l("abc"), Int.MAX_VALUE, l("X"))))
    }

    @Test
    fun aDraggedSelectionComesTogether() {
        // b and d are chosen; d was dragged to the front, b follows it in the order they are shown in
        assertEquals("dbace", s(PageOrder.gathered(l("dabce"), setOf("b", "d"), "d")))
        assertEquals("acbde", s(PageOrder.gathered(l("abcde"), setOf("b", "d"), "d")))
        // not one of the chosen ones, or not there: as it was dropped
        assertEquals("abc", s(PageOrder.gathered(l("abc"), setOf("a", "c"), "b")))
        assertEquals("abc", s(PageOrder.gathered(l("abc"), setOf("x"), "x")))
    }

    @Test
    fun anUndoneOrderKeepsWhatCameSince() {
        assertEquals("abc", s(PageOrder.restored(l("cab"), l("abc"))))
        // gone since: left out; made since: after the page it follows now
        assertEquals("ac", s(PageOrder.restored(l("ca"), l("abc"))))
        assertEquals("abcX", s(PageOrder.restored(l("cXab"), l("abc"))))
        assertEquals("Xabc", s(PageOrder.restored(l("Xcab"), l("abc"))))
        assertEquals("aXYbc", s(PageOrder.restored(l("aXYcb"), l("abc"))))
        assertEquals("ab", s(PageOrder.restored(l("ab"), emptyList())))
    }

    @Test
    fun thePageBeingReadStays() {
        assertEquals(2, PageOrder.keep(l("Xab"), "b", 1))
        assertEquals(1, PageOrder.keep(l("ab"), "gone", 1))
        assertEquals(1, PageOrder.keep(l("ab"), null, 7))
        assertEquals(0, PageOrder.keep(emptyList(), "a", 3))
    }
}
