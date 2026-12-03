package app.wanki.data

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LessonTitlesTest {
    private val day = LocalDate.of(2026, 12, 5)

    @Test
    fun numbersStartAtOneAndGrow() {
        assertEquals(1, LessonTitles.nextNumber(emptyList()))
        assertEquals(1, LessonTitles.nextNumber(listOf(null, null)))
        assertEquals(4, LessonTitles.nextNumber(listOf(1, 2, 3)))
        assertEquals(4, LessonTitles.nextNumber(listOf(3, null, 1)), "order does not matter, entries without a number do not count")
        assertEquals(6, LessonTitles.nextNumber(listOf(1, 5)), "a gap is not filled")
    }

    @Test
    fun lessonTitle() {
        assertEquals("Лекция 3 · 5 декабря", LessonTitles.lesson("Лекции", 3, day))
        assertEquals("Семинар 1 · 5 декабря", LessonTitles.lesson("семинары", 1, day))
        assertEquals("ДЗ 2 · 5 декабря", LessonTitles.lesson("ДЗ", 2, day))
        assertEquals("Лабораторная 1 · 5 декабря", LessonTitles.lesson("Лабы", 1, day))
        assertEquals("Лекция 1 · 5 декабря", LessonTitles.lesson("Записи", 1, day))
        assertEquals("Запись · 5 декабря", LessonTitles.plain(day))
    }

    @Test
    fun lecturesSection() {
        assertTrue(LessonTitles.isLectures(" лекции, весна"))
        assertTrue(!LessonTitles.isLectures("Семинары"))
        assertTrue(LessonTitles.isLectures(LessonTitles.DEFAULT_SECTIONS[0]))
    }

    @Test
    fun titleFromTheFirstLine() {
        assertEquals("Теорема Коши", LessonTitles.fromLines(listOf("  Теорема   Коши ", "доказательство")))
        assertEquals("Теорема", LessonTitles.fromLines(listOf("—", "", "Теорема")), "a line without letters is skipped")
        assertEquals("微分", LessonTitles.fromLines(listOf("微分")))
        assertNull(LessonTitles.fromLines(listOf("- -", "")))
        assertNull(LessonTitles.fromLines(emptyList()))
    }

    @Test
    fun longFirstLineIsCutAtAWord() {
        val title = LessonTitles.fromLines(listOf("слово ".repeat(30)))!!
        assertTrue(title.length <= 81, title)
        assertTrue(title.endsWith("слово…"), title)
        // one word longer than the limit is cut where it must be
        assertEquals("а".repeat(80) + "…", LessonTitles.fromLines(listOf("а".repeat(200))))
    }

    @Test
    fun details() {
        val e = EntryEntity(sectionId = "s", title = "Теорема Коши", date = day.toEpochDay(), number = 3, position = 0)
        assertEquals("№ 3 · 5 декабря · 2 стр.", LessonTitles.details(e, 2))
        assertEquals("5 декабря · 1 стр.", LessonTitles.details(e.copy(number = null), 1))
    }

    @Test
    fun movedItem() {
        assertEquals(listOf("b", "c", "a"), listOf("a", "b", "c").movedItem(0, 2))
        assertEquals(listOf("c", "a", "b"), listOf("a", "b", "c").movedItem(2, 0))
        assertNull(listOf("a", "b").movedItem(1, 1))
        assertNull(listOf("a", "b").movedItem(0, 2))
        assertNull(listOf("a", "b").movedItem(-1, 0))
    }
}
