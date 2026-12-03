package app.wanki.input

/** Web addresses in the text blocks of a page. Pure. */
object PageLinks {
    private val ADDRESS = Regex("""(?:https?://|www\.)[^\s<>"«»]+""", RegexOption.IGNORE_CASE)
    /** Ends a sentence rather than the address. */
    private const val TAIL = ".,;:!?…'"

    /** The address the character at [offset] of [text] belongs to, ready to open; null when it is in none. */
    fun at(text: String, offset: Int): String? {
        for (m in ADDRESS.findAll(text)) {
            val shown = trimmed(m.value)
            if (offset < m.range.first || offset >= m.range.first + shown.length) continue
            return if (shown.startsWith("www.", ignoreCase = true)) "https://$shown" else shown
        }
        return null
    }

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
