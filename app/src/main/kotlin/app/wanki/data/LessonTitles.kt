package app.wanki.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Names and numbers of a notebook's sections and entries. */
object LessonTitles {
    /** The section «Начать пару» uses unless another one is chosen. */
    const val LECTURES = "Лекции"

    /** Sections of a new notebook. */
    val DEFAULT_SECTIONS = listOf(LECTURES, "Семинары", "ДЗ", "К экзамену")

    /** The section all pages of an older notebook went to. */
    const val MIGRATED_SECTION = "Записи"

    /** The notebook quick notes go to, and its one section. */
    const val QUICK_NOTEBOOK = "Быстрые заметки"
    const val QUICK_SECTION = "Заметки"

    private const val PLAIN = "Запись"
    private const val MAX_TITLE = 80
    private val ru = Locale.forLanguageTag("ru")
    private val day = DateTimeFormatter.ofPattern("d MMMM", ru)

    /** The next lecture's number: one more than the largest in use (a gap left by a deleted one is not filled). */
    fun nextNumber(numbers: List<Int?>): Int = (numbers.filterNotNull().maxOrNull() ?: 0) + 1

    /** «Лекции» and «лекции, весна» alike. */
    fun isLectures(section: String): Boolean = section.trim().lowercase(ru).startsWith("лекц")

    /** What one entry of [section] is called: «Семинар» in «Семинары», «Лекция» where nothing better is known. */
    fun noun(section: String): String {
        val s = section.trim().lowercase(ru)
        return when {
            s.startsWith("семинар") -> "Семинар"
            s.startsWith("практи") -> "Практика"
            s.startsWith("лаб") -> "Лабораторная"
            s.startsWith("дз") || s.startsWith("домашн") -> "ДЗ"
            else -> "Лекция"
        }
    }

    /** «Лекция 3 · 5 декабря». */
    fun lesson(section: String, number: Int, date: LocalDate): String = "${noun(section)} $number · ${date.format(day)}"

    /** «Заметка · 5 декабря, 14:05»: a quick note. */
    fun quick(at: java.time.LocalDateTime): String = "Заметка · ${at.format(day)}, ${"%02d:%02d".format(at.hour, at.minute)}"

    /** «Запись · 5 декабря»: an entry made without a number. */
    fun plain(date: LocalDate): String = "$PLAIN · ${date.format(day)}"

    /**
     * The title an entry takes from the recognised [lines] of its first page (top to bottom): the first one with a
     * letter or digit, on one line, cut at [MAX_TITLE] at a word; null when there is none (a drawing, a dash).
     */
    fun fromLines(lines: List<String>): String? {
        val line = lines.firstOrNull { l -> l.any(Char::isLetterOrDigit) }?.replace(Regex("\\s+"), " ")?.trim() ?: return null
        if (line.length <= MAX_TITLE) return line
        val cut = line.take(MAX_TITLE)
        val space = cut.lastIndexOf(' ')
        return (if (space >= MAX_TITLE / 2) cut.take(space) else cut).trimEnd(' ', ',', '.', ';', ':', '-', '—') + "…"
    }

    /** What an entry's card says under its title: «№ 3 · 5 декабря · 4 стр.». */
    fun details(entry: EntryEntity, pages: Int): String = listOfNotNull(
        entry.number?.let { "№ $it" }, LocalDate.ofEpochDay(entry.date).format(day), "$pages стр.",
    ).joinToString(" · ")
}

/** The new order when item [from] is dropped at [to]; null when nothing moves or a position is out of range. */
fun <T> List<T>.movedItem(from: Int, to: Int): List<T>? {
    if (from == to || from !in indices || to !in indices) return null
    return toMutableList().apply { add(to, removeAt(from)) }
}
