package app.wanki.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * One weekly lesson of a subject: [day], from [start] to [end] (minutes after midnight), in section [sectionId]
 * (null: the notebook's lectures, as «Начать пару» picks them).
 */
data class LessonSlot(val day: DayOfWeek, val start: Int, val end: Int, val sectionId: String? = null) {
    val length: Int get() = end - start
}

/** A lesson of notebook [notebookId] on a given date: [slot] at [start]. */
data class Lesson(val notebookId: String, val slot: LessonSlot, val start: LocalDateTime) {
    val end: LocalDateTime get() = start.plusMinutes(slot.length.toLong())
}

/**
 * The lesson timetable of a subject notebook (`notebooks.schedule`) and the moments it calls for: when to remind of the next lesson
 * («Начать пару» 5 minutes before), which one is on now. Times are local, without a zone; the caller converts.
 */
object LessonSchedule {
    /** A university lesson («пара»): an hour and a half. */
    const val DEFAULT_LENGTH = 90
    /** The reminder comes this long before a lesson starts. */
    const val LEAD_MINUTES = 5
    /** A lesson counts as «now» from this long before its start until its end. */
    const val EARLY_MINUTES = 15
    private const val DAY = 24 * 60
    private val ru = Locale.forLanguageTag("ru")

    /** `"1 08:30 10:00 <sectionId>;…"`: ISO day of week, start, end, the section if chosen. */
    fun encode(slots: List<LessonSlot>): String = normalized(slots).joinToString(";") { s ->
        listOfNotNull(s.day.value.toString(), time(s.start), time(s.end), s.sectionId).joinToString(" ")
    }

    /** What [encode] wrote; an unreadable slot is skipped. */
    fun decode(text: String): List<LessonSlot> = normalized(
        text.split(';').mapNotNull { part ->
            val f = part.trim().split(' ').filter { it.isNotEmpty() }
            if (f.size < 3) return@mapNotNull null
            val day = f[0].toIntOrNull()?.takeIf { it in 1..7 }?.let(DayOfWeek::of) ?: return@mapNotNull null
            val start = parseTime(f[1]) ?: return@mapNotNull null
            val end = parseTime(f[2]) ?: return@mapNotNull null
            slot(day, start, end, f.getOrNull(3))
        },
    )

    /** A slot whose end is not after its start lasts [DEFAULT_LENGTH] (until midnight at most). */
    fun slot(day: DayOfWeek, start: Int, end: Int?, sectionId: String? = null): LessonSlot? {
        if (start !in 0 until DAY) return null
        val e = end?.takeIf { it in (start + 1)..DAY } ?: (start + DEFAULT_LENGTH).coerceAtMost(DAY)
        return LessonSlot(day, start, e, sectionId?.takeIf { it.isNotBlank() })
    }

    /**
     * A slot as typed in the timetable dialog: [start] must be a time ([parseTime]); a blank [end] means [DEFAULT_LENGTH], else it
     * must be a time after [start]. Null when it is not a lesson.
     */
    fun parseSlot(day: DayOfWeek, start: String, end: String, sectionId: String? = null): LessonSlot? {
        val s = parseTime(start)?.takeIf { it < DAY } ?: return null
        if (end.isBlank()) return slot(day, s, null, sectionId)
        val e = parseTime(end)?.takeIf { it > s } ?: return null
        return slot(day, s, e, sectionId)
    }

    /** Monday first, by start; the same day and start once. */
    fun normalized(slots: List<LessonSlot>): List<LessonSlot> =
        slots.sortedWith(compareBy({ it.day.value }, { it.start })).distinctBy { it.day to it.start }

    /** «8:30», «08:30», «8.30», «830» → minutes after midnight; null for anything else. */
    fun parseTime(text: String): Int? {
        val t = text.trim()
        val m = Regex("^(\\d{1,2})[:.](\\d{2})$").find(t) ?: Regex("^(\\d{1,2})(\\d{2})$").find(t) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        if (h == 24 && min == 0) return DAY
        return if (h in 0..23 && min in 0..59) h * 60 + min else null
    }

    /** «08:30». */
    fun time(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

    /** «Пн». */
    fun dayShort(day: DayOfWeek): String = day.getDisplayName(TextStyle.SHORT_STANDALONE, ru).trimEnd('.').replaceFirstChar { it.uppercase(ru) }

    /** «Пн 08:30, Чт 10:15»: what the shelf shows under a subject; "" without lessons. */
    fun summary(slots: List<LessonSlot>): String = normalized(slots).joinToString(", ") { "${dayShort(it.day)} ${time(it.start)}" }

    /** The lessons of every notebook that start in [from, to), in order of their start. */
    fun between(schedules: Map<String, List<LessonSlot>>, from: LocalDateTime, to: LocalDateTime): List<Lesson> {
        if (!to.isAfter(from)) return emptyList()
        val out = ArrayList<Lesson>()
        var date: LocalDate = from.toLocalDate()
        while (!date.atStartOfDay().isAfter(to)) {
            for ((id, slots) in schedules) for (s in slots) {
                if (s.day != date.dayOfWeek) continue
                val start = date.atTime(LocalTime.of(s.start / 60, s.start % 60))
                if (!start.isBefore(from) && start.isBefore(to)) out += Lesson(id, s, start)
            }
            date = date.plusDays(1)
        }
        return out.sortedWith(compareBy({ it.start }, { it.notebookId }))
    }

    /** The first lesson that starts after [after] (within the next week and a day); null without lessons. */
    fun next(schedules: Map<String, List<LessonSlot>>, after: LocalDateTime): Lesson? =
        between(schedules, after.plusSeconds(1), after.plusDays(8)).firstOrNull()

    /**
     * The lesson on now: [now] is within [EARLY_MINUTES] before its start and its end. Of two, the one that started last
     * (the previous one is ending).
     */
    fun current(schedules: Map<String, List<LessonSlot>>, now: LocalDateTime): Lesson? =
        between(schedules, now.minusDays(1), now.plusMinutes(EARLY_MINUTES.toLong() + 1))
            .filter { !now.isBefore(it.start.minusMinutes(EARLY_MINUTES.toLong())) && now.isBefore(it.end) }
            .maxByOrNull { it.start }

    /**
     * The lessons a reminder firing at [now] tells of: those that start from [notifiedUntil] (exclusive; reminded already) up to
     * a quarter of an hour ahead, and not those that began more than [LEAD_MINUTES] ago (a phone that was off).
     */
    fun due(schedules: Map<String, List<LessonSlot>>, now: LocalDateTime, notifiedUntil: LocalDateTime?): List<Lesson> {
        val from = listOfNotNull(now.minusMinutes(LEAD_MINUTES.toLong()), notifiedUntil?.plusSeconds(1)).max()
        return between(schedules, from, now.plusMinutes(EARLY_MINUTES.toLong()))
    }

    /** The next lesson to remind of: after both the next minute and the last one reminded. */
    fun nextToRemind(schedules: Map<String, List<LessonSlot>>, now: LocalDateTime, notifiedUntil: LocalDateTime?): Lesson? =
        next(schedules, listOfNotNull(now.plusMinutes(1), notifiedUntil).max())
}

/**
 * When the alarm of a lesson starting at [startMillis] goes off. [exact]: at [LessonSchedule.LEAD_MINUTES] before; else a window
 * the system may fire anywhere in (Android 12+ makes it at least 10 minutes): the 10 minutes before the start. Never before [now].
 */
object LessonAlarm {
    const val WINDOW_MS = 10 * 60_000L

    data class Time(val at: Long, val window: Long)

    fun time(startMillis: Long, now: Long, exact: Boolean): Time {
        val at = if (exact) startMillis - LessonSchedule.LEAD_MINUTES * 60_000L else startMillis - WINDOW_MS
        return if (at >= now) Time(at, if (exact) 0L else WINDOW_MS)
        else Time(now, if (exact) 0L else (startMillis - now).coerceIn(60_000L, WINDOW_MS))
    }
}
