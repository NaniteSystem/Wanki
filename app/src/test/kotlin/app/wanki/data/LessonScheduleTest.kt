package app.wanki.data

import java.time.DayOfWeek
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LessonScheduleTest {
    // 2026-12-07 is a Monday
    private fun at(day: Int, h: Int, m: Int = 0): LocalDateTime = LocalDateTime.of(2026, 12, day, h, m)
    private val monday = LessonSlot(DayOfWeek.MONDAY, 8 * 60 + 30, 10 * 60)
    private val thursday = LessonSlot(DayOfWeek.THURSDAY, 10 * 60 + 15, 11 * 60 + 45, "sec")

    @Test
    fun encodesAndDecodesSlotsInWeekOrder() {
        val text = LessonSchedule.encode(listOf(thursday, monday))
        assertEquals("1 08:30 10:00;4 10:15 11:45 sec", text)
        assertEquals(listOf(monday, thursday), LessonSchedule.decode(text))
        assertEquals(emptyList(), LessonSchedule.decode(""))
    }

    @Test
    fun unreadableSlotsAreSkippedAndDuplicatesKeptOnce() {
        assertEquals(listOf(monday), LessonSchedule.decode("9 08:00 09:00;1 08:30 10:00;x;1 25:00 26:00;1 08:30 09:00"))
    }

    @Test
    fun parsesTypedTimes() {
        assertEquals(8 * 60 + 30, LessonSchedule.parseTime("8:30"))
        assertEquals(8 * 60 + 30, LessonSchedule.parseTime("08.30"))
        assertEquals(8 * 60 + 30, LessonSchedule.parseTime(" 830 "))
        assertEquals(24 * 60, LessonSchedule.parseTime("24:00"))
        assertNull(LessonSchedule.parseTime("8:60"))
        assertNull(LessonSchedule.parseTime("25:00"))
        assertNull(LessonSchedule.parseTime("утром"))
        assertEquals("08:05", LessonSchedule.time(8 * 60 + 5))
    }

    @Test
    fun aTypedSlotNeedsAStartAndAnEndAfterIt() {
        assertEquals(LessonSlot(DayOfWeek.MONDAY, 540, 540 + LessonSchedule.DEFAULT_LENGTH), LessonSchedule.parseSlot(DayOfWeek.MONDAY, "9:00", ""))
        assertEquals(LessonSlot(DayOfWeek.MONDAY, 540, 600, "s"), LessonSchedule.parseSlot(DayOfWeek.MONDAY, "9:00", "10:00", "s"))
        assertNull(LessonSchedule.parseSlot(DayOfWeek.MONDAY, "9:00", "8:00"), "an end before the start")
        assertNull(LessonSchedule.parseSlot(DayOfWeek.MONDAY, "9:00", "9:00"))
        assertNull(LessonSchedule.parseSlot(DayOfWeek.MONDAY, "", "10:00"))
        assertNull(LessonSchedule.parseSlot(DayOfWeek.MONDAY, "24:00", ""), "a lesson cannot start at midnight's end")
        assertEquals(24 * 60, LessonSchedule.parseSlot(DayOfWeek.MONDAY, "23:30", "")!!.end, "the default length stops at midnight")
    }

    @Test
    fun summaryNamesDaysAndStarts() {
        assertEquals("Пн 08:30, Чт 10:15", LessonSchedule.summary(listOf(thursday, monday)))
        assertEquals("", LessonSchedule.summary(emptyList()))
    }

    @Test
    fun nextLessonIsTheFirstToStartAfterward() {
        val s = mapOf("a" to listOf(monday), "b" to listOf(thursday))
        assertEquals(Lesson("a", monday, at(7, 8, 30)), LessonSchedule.next(s, at(7, 7)))
        assertEquals(Lesson("b", thursday, at(10, 10, 15)), LessonSchedule.next(s, at(7, 8, 30)), "one that starts now is not next")
        assertEquals(Lesson("a", monday, at(14, 8, 30)), LessonSchedule.next(s, at(11, 0)), "into the next week")
        assertNull(LessonSchedule.next(emptyMap(), at(7, 7)))
    }

    @Test
    fun currentLessonFromAQuarterBeforeItUntilItsEnd() {
        val s = mapOf("a" to listOf(monday))
        assertNull(LessonSchedule.current(s, at(7, 8, 14)))
        assertEquals("a", LessonSchedule.current(s, at(7, 8, 15))?.notebookId)
        assertEquals("a", LessonSchedule.current(s, at(7, 9, 59))?.notebookId)
        assertNull(LessonSchedule.current(s, at(7, 10, 0)))
        // back to back: the one starting soon wins over the one ending
        val next = LessonSlot(DayOfWeek.MONDAY, 10 * 60 + 5, 11 * 60 + 35)
        assertEquals("b", LessonSchedule.current(mapOf("a" to listOf(monday), "b" to listOf(next)), at(7, 9, 55))?.notebookId)
    }

    @Test
    fun dueLessonsAreRemindedOnce() {
        val s = mapOf("a" to listOf(monday))
        val due = LessonSchedule.due(s, at(7, 8, 25), null)
        assertEquals(listOf(Lesson("a", monday, at(7, 8, 30))), due)
        assertEquals(emptyList(), LessonSchedule.due(s, at(7, 8, 26), at(7, 8, 30)), "already reminded")
        assertEquals(emptyList(), LessonSchedule.due(s, at(7, 8, 40), null), "began too long ago (the phone was off)")
        assertEquals(1, LessonSchedule.due(s, at(7, 8, 33), null).size, "a late alarm still tells of a lesson that just began")
        // the next alarm is for the next week once this one was reminded of
        assertEquals(at(14, 8, 30), LessonSchedule.nextToRemind(s, at(7, 8, 26), at(7, 8, 30))?.start)
        assertEquals(at(7, 8, 30), LessonSchedule.nextToRemind(s, at(7, 7), null)?.start)
    }

    @Test
    fun alarmGoesOffBeforeTheStart() {
        val start = 10_000_000L
        assertEquals(LessonAlarm.Time(start - 5 * 60_000L, 0L), LessonAlarm.time(start, 0L, exact = true))
        assertEquals(LessonAlarm.Time(start - LessonAlarm.WINDOW_MS, LessonAlarm.WINDOW_MS), LessonAlarm.time(start, 0L, exact = false))
        // set late: now, and a window that ends at the start (at least a minute)
        val now = start - 3 * 60_000L
        assertEquals(LessonAlarm.Time(now, 0L), LessonAlarm.time(start, now, exact = true))
        assertEquals(LessonAlarm.Time(now, 3 * 60_000L), LessonAlarm.time(start, now, exact = false))
        assertTrue(LessonAlarm.time(start, start + 1, exact = false).window >= 60_000L)
    }
}
