package app.wanki.input

import java.time.LocalDate

/**
 * What can be opened in the text blocks of a page: web addresses, e-mail addresses (`mailto:`), phone numbers (`tel:`) and
 * dates (`date:YYYY-MM-DD`, the screen offers a calendar event). Pure.
 */
object PageLinks {
    enum class Kind { WEB, EMAIL, PHONE, DATE }

    /** The characters [start] until [end] open [target]. */
    data class Link(val start: Int, val end: Int, val target: String, val kind: Kind)

    private val ADDRESS = Regex("""(?:https?://|www\.)[^\s<>"«»]+""", RegexOption.IGNORE_CASE)
    private val EMAIL = Regex("""(?<![\w.%+-])[\w.%+-]+@[\w-]+(?:\.[\w-]+)*\.\p{L}{2,}(?![\w-])""")
    private val PHONE = Regex("""(?<![\w+])\+?\d[\d \-()]{5,}\d(?!\w)""")
    private val CITY_PHONE = Regex("""\d{3}-\d{2}-\d{2}""")
    private val DOTTED = Regex("""(?<![\d.])(\d{1,2})\.(\d{2})(?:\.(\d{4}|\d{2}))?(?![\d]|\.\d)""")
    private val ISO = Regex("""(?<![\d-])(\d{4})-(\d{2})-(\d{2})(?![\d-])""")
    private val WORDS = Regex(
        """(?<![\d\p{L}])(\d{1,2})\s(января|февраля|марта|апреля|мая|июня|июля|августа|сентября|октября|ноября|декабря)(?:\s(\d{4}))?(?!\p{L})""",
        RegexOption.IGNORE_CASE,
    )
    private val MONTHS = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")

    /** Ends a sentence rather than the address. */
    private const val TAIL = ".,;:!?…'"

    /** The target the character at [offset] of [text] belongs to, ready to open; null when it is in none. */
    fun at(text: String, offset: Int, today: LocalDate = LocalDate.now()): String? =
        all(text, today).firstOrNull { offset >= it.start && offset < it.end }?.target

    /** Everything that can be opened in [text], in order, none overlapping (an address wins over what is inside it). */
    fun all(text: String, today: LocalDate = LocalDate.now()): List<Link> {
        val found = ArrayList<Link>()
        for (m in ADDRESS.findAll(text)) {
            val shown = trimmed(m.value)
            if (shown.isEmpty()) continue
            found += Link(m.range.first, m.range.first + shown.length, if (shown.startsWith("www.", ignoreCase = true)) "https://$shown" else shown, Kind.WEB)
        }
        for (m in EMAIL.findAll(text)) found += Link(m.range.first, m.range.last + 1, "mailto:${m.value}", Kind.EMAIL)
        for (m in ISO.findAll(text)) date(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            ?.let { found += Link(m.range.first, m.range.last + 1, it, Kind.DATE) }
        for (m in DOTTED.findAll(text)) {
            val (d, mo, y) = m.destructured
            if (d.length == 1 && y.isEmpty()) continue // «1.05» is more often a number
            val year = when (y.length) {
                4 -> y.toInt()
                2 -> 2000 + y.toInt()
                else -> null
            }
            dated(d.toInt(), mo.toInt(), year, today)?.let { found += Link(m.range.first, m.range.last + 1, it, Kind.DATE) }
        }
        for (m in WORDS.findAll(text)) {
            val mo = MONTHS.indexOf(m.groupValues[2].lowercase()) + 1
            dated(m.groupValues[1].toInt(), mo, m.groupValues[3].toIntOrNull(), today)?.let { found += Link(m.range.first, m.range.last + 1, it, Kind.DATE) }
        }
        for (m in PHONE.findAll(text)) {
            val raw = m.value.trimEnd()
            val digits = raw.count { it.isDigit() }
            val ok = digits in 10..15 || (raw.startsWith("+") && digits in 8..15) || CITY_PHONE.matches(raw)
            if (ok && raw.count { it == '(' } == raw.count { it == ')' }) {
                found += Link(m.range.first, m.range.first + raw.length, "tel:" + raw.filter { it.isDigit() || it == '+' }, Kind.PHONE)
            }
        }
        // the earliest wins, then the longest; whatever overlaps a link taken is not one
        val out = ArrayList<Link>()
        for (l in found.sortedWith(compareBy<Link>({ it.start }, { -(it.end - it.start) }))) {
            if (out.none { l.start < it.end && it.start < l.end }) out += l
        }
        return out
    }

    /** A day of [month] of [year]; without a year, the nearest such day (this year, or the next when it is more than half a year ago). */
    private fun dated(day: Int, month: Int, year: Int?, today: LocalDate): String? {
        if (year != null) return date(year, month, day)
        val d = runCatching { LocalDate.of(today.year, month, day) }.getOrNull() ?: return null
        val at = if (d.isBefore(today.minusMonths(6))) d.plusYears(1) else d
        return "date:$at"
    }

    private fun date(year: Int, month: Int, day: Int): String? =
        runCatching { LocalDate.of(year, month, day) }.getOrNull()?.let { "date:$it" }

    /** The day of a `date:` target; null for any other. */
    fun dateOf(target: String): LocalDate? =
        target.takeIf { it.startsWith("date:") }?.let { runCatching { LocalDate.parse(it.removePrefix("date:")) }.getOrNull() }

    private fun trimmed(address: String): String {
        var s = address
        while (s.isNotEmpty()) {
            val last = s.last()
            // a bracket closing one outside the address
            val stray = last == ')' && s.count { it == ')' } > s.count { it == '(' }
            if (last in TAIL || stray) s = s.dropLast(1) else break
        }
        return s
    }
}
