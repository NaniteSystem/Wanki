package app.wanki.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SubjectTest {
    private fun nb(term: String = "", archived: Boolean = false) = NotebookEntity(title = "Т", term = term, archived = archived)

    @Test
    fun colourIsStoredOrFollowsTheId() {
        assertEquals(SubjectColor.RED, SubjectColor.of("RED", "x"))
        assertEquals(SubjectColor.of("", "some-id"), SubjectColor.of("", "some-id"))
        assertEquals(SubjectColor.of("", "some-id"), SubjectColor.of("COLOUR_OF_A_LATER_VERSION", "some-id"))
        assertEquals(SubjectColor.entries.last(), SubjectColor.at(-1))
        assertEquals(SubjectColor.entries.size, (0 until 100).map { SubjectColor.of("", "id-$it") }.toSet().size)
    }

    @Test
    fun badge() {
        assertEquals(SubjectIcon.PHI, SubjectIcon.of("PHI"))
        assertEquals(SubjectIcon.LETTER, SubjectIcon.of(""))
        assertEquals("М", SubjectIcon.letter("«матан»"))
        assertEquals("?", SubjectIcon.letter("—"))
    }

    @Test
    fun cover() {
        assertEquals(Cover.Plain, Cover.of(null))
        CoverPattern.entries.forEach { assertEquals(Cover.Pattern(it), Cover.of(Cover.store(it))) }
        assertEquals(Cover.Plain, Cover.of("builtin:LATER"))
        assertEquals(Cover.Photo("page-1.jpg"), Cover.of("page-1.jpg"))
    }

    @Test
    fun shelfFilter() {
        val autumn = nb("Осень")
        val spring = nb("Весна")
        val old = nb("2024", archived = true)
        val all = listOf(autumn, spring, old, nb())
        assertEquals(listOf("Весна", "Осень"), ShelfFilter.terms(all), "the archive's semesters are not offered")
        assertEquals(3, all.count(ShelfFilter()::shows))
        assertEquals(listOf(spring), all.filter(ShelfFilter(term = "Весна")::shows))
        assertEquals(listOf(old), all.filter(ShelfFilter(term = "Весна", archive = true)::shows))
        assertTrue(ShelfFilter.terms(emptyList()).isEmpty())
    }
}
