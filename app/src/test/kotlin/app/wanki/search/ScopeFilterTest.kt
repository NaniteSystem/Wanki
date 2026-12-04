package app.wanki.search

import app.wanki.data.PageSearchHit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScopeFilterTest {
    private fun hit(page: String, entry: String?, notebook: String, text: String = "", picture: String? = null) =
        PageSearchHit(page, notebook, "Тетрадь", 0, null, text, "NOTEBOOK", "Лекция", entry, picture)

    private val place = SearchPlace("p1", "e1", "n1")

    @Test
    fun eachScopeKeepsItsPages() {
        val samePage = hit("p1", "e1", "n1")
        val sameEntry = hit("p2", "e1", "n1")
        val sameNotebook = hit("p3", "e2", "n1")
        val elsewhere = hit("p4", "e9", "n2")
        val all = listOf(samePage, sameEntry, sameNotebook, elsewhere)
        fun kept(scope: SearchScope) = all.filter { ScopeFilter.takes(scope, place, it) }.map { it.pageId }
        assertEquals(listOf("p1"), kept(SearchScope.PAGE))
        assertEquals(listOf("p1", "p2"), kept(SearchScope.ENTRY))
        assertEquals(listOf("p1", "p2", "p3"), kept(SearchScope.NOTEBOOK))
        assertEquals(listOf("p1", "p2", "p3", "p4"), kept(SearchScope.ALL))
        // opened from nowhere: everything
        assertTrue(ScopeFilter.takes(SearchScope.PAGE, null, elsewhere))
    }

    @Test
    fun otherResultsOnlyWhenSearchingEverything() {
        assertTrue(ScopeFilter.takesOthers(SearchScope.ALL, place))
        assertFalse(ScopeFilter.takesOthers(SearchScope.NOTEBOOK, place))
        assertTrue(ScopeFilter.takesOthers(SearchScope.PAGE, null))
        assertEquals(SearchScope.ENTRY, SearchScope.of("ENTRY"))
        assertEquals(SearchScope.ALL, SearchScope.of(null))
        assertEquals(SearchScope.ALL, SearchScope.of("junk"))
    }

    @Test
    fun matchesAreMarkedCaseAndYoFolded() {
        assertEquals(listOf(0..4, 12..16), ScopeFilter.marks("Ёжики и ещё ежики", "ежики"))
        assertEquals(emptyList<IntRange>(), ScopeFilter.marks("текст", " "))
        assertEquals(listOf(2..3), ScopeFilter.marks("a PDF", "pd"))
    }

    @Test
    fun aHitShowsTheTextItWasFoundIn() {
        val h = hit("p", "e", "n", text = "рукопись", picture = "Лемма о вложенных отрезках")
        assertEquals("Лемма о вложенных отрезках", h.foundText("лемма"))
        assertEquals("рукопись", h.foundText("рукоп"))
        assertEquals("рукопись", hit("p", "e", "n", text = "рукопись").foundText("лемма"))
        assertEquals("Лемма", hit("p", "e", "n", picture = "Лемма").foundText("лемма"))
    }
}
