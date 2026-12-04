package app.wanki.input

/** The typefaces of text blocks; [SYSTEM] is the device's own (as before formatting existed). Append only (stored by name). */
enum class TextFont(val label: String) {
    SYSTEM("Системный"), SERIF("С засечками"), MONO("Моноширинный"), CONDENSED("Узкий"), HAND("Рукописный"),
}

/** A character style over a range of a text block. Stored by name. */
enum class SpanKind {
    BOLD, ITALIC, UNDERLINE, STRIKE,
    /** [TextSpan.value] is the ARGB colour of the letters. */
    COLOR,
    /** [TextSpan.value] is the ARGB colour behind the letters. */
    HIGHLIGHT,
    /** [TextSpan.value] is the size in percent of the block's text size (so a lasso scale keeps it). */
    SIZE,
    /** [TextSpan.value] is a [TextFont] ordinal. */
    FONT,
    ;

    /** At most one value of the kind on a character: a new span replaces the old one where they meet. */
    val valued: Boolean get() = this == COLOR || this == HIGHLIGHT || this == SIZE || this == FONT
}

/** [kind] on the characters [start] until [end] (exclusive). */
data class TextSpan(val start: Int, val end: Int, val kind: SpanKind, val value: Int = 0) {
    val isEmpty: Boolean get() = end <= start
}

/** What a paragraph is. Stored by name. */
enum class ParaKind(val label: String) {
    BODY("Обычный текст"), H1("Заголовок 1"), H2("Заголовок 2"), H3("Заголовок 3"),
    BULLET("Маркированный список"), NUMBER("Нумерованный список"), CHECK("Чек-лист"),
    ;

    val heading: Boolean get() = this == H1 || this == H2 || this == H3
    val list: Boolean get() = this == BULLET || this == NUMBER || this == CHECK

    /** A heading's size against the block's text size. */
    val scale: Float get() = when (this) {
        H1 -> 1.6f
        H2 -> 1.35f
        H3 -> 1.15f
        else -> 1f
    }
}

enum class TextAlign(val label: String) { START("По левому краю"), CENTER("По центру"), END("По правому краю"), JUSTIFY("По ширине") }

/** A paragraph's style: its kind, how far it is indented (levels), its alignment, and a checklist item's flag. */
data class ParaStyle(
    val kind: ParaKind = ParaKind.BODY,
    val indent: Int = 0,
    val align: TextAlign = TextAlign.START,
    val checked: Boolean = false,
) {
    val isDefault: Boolean get() = this == DEFAULT

    companion object {
        val DEFAULT = ParaStyle()
        const val MAX_INDENT = 6
    }
}

/**
 * A formatted text block. [text] is exactly what is shown and stored as the block's plain text (search, cards, recognition
 * go by it); paragraphs are separated by '\n'. [spans] style characters, [paras] has one style per paragraph (missing ones
 * are [ParaStyle.DEFAULT]). [spacing] is the line spacing in percent; [column] marks the text column of «Печатать страницу»,
 * which flows on to the next page. Pure; every operation returns a new value.
 */
data class RichText(
    val text: String,
    val spans: List<TextSpan> = emptyList(),
    val paras: List<ParaStyle> = emptyList(),
    val font: TextFont = TextFont.SYSTEM,
    val spacing: Int = 100,
    val column: Boolean = false,
) {
    /** Nothing but the text: such a block is stored and drawn as before formatting existed. */
    val isPlain: Boolean
        get() = spans.isEmpty() && paras.all { it.isDefault } && font == TextFont.SYSTEM && spacing == 100 && !column

    /** The paragraphs' ranges: start inclusive, end exclusive (before its '\n'). */
    fun paragraphs(): List<IntRange> {
        val out = ArrayList<IntRange>()
        var start = 0
        while (true) {
            val nl = text.indexOf('\n', start)
            if (nl < 0) {
                out += start until text.length
                return out
            }
            out += start until nl
            start = nl + 1
        }
    }

    val paragraphCount: Int get() = text.count { it == '\n' } + 1

    fun para(i: Int): ParaStyle = paras.getOrNull(i) ?: ParaStyle.DEFAULT

    /** The paragraph [offset] is in (an offset on a '\n' is in the paragraph it ends). */
    fun paragraphAt(offset: Int): Int {
        var n = 0
        val end = offset.coerceIn(0, text.length)
        for (i in 0 until end) if (text[i] == '\n') n++
        return n
    }

    /** [paras] as long as the paragraphs, trailing defaults dropped; spans cut to the text, merged and in order. */
    fun normalized(): RichText {
        val n = paragraphCount
        val ps = (0 until n).map { para(it) }.dropLastWhile { it.isDefault }
        val sp = spans.mapNotNull { s ->
            val a = s.start.coerceIn(0, text.length)
            val b = s.end.coerceIn(0, text.length)
            if (b > a) s.copy(start = a, end = b) else null
        }
        return copy(paras = ps, spans = merge(sp))
    }

    fun withPara(i: Int, style: ParaStyle): RichText {
        if (i !in 0 until paragraphCount) return this
        val ps = (0 until maxOf(paragraphCount, paras.size)).map { if (it == i) style else para(it) }
        return copy(paras = ps).normalized()
    }

    /** The paragraphs [from]..[to] changed by [change]. */
    fun mapParas(from: Int, to: Int, change: (ParaStyle) -> ParaStyle): RichText {
        val ps = (0 until paragraphCount).map { if (it in from..to) change(para(it)) else para(it) }
        return copy(paras = ps).normalized()
    }

    /** The paragraphs [from]..[to] indented by [delta] levels (0..[ParaStyle.MAX_INDENT]). */
    fun indent(from: Int, to: Int, delta: Int): RichText =
        mapParas(from, to) { it.copy(indent = (it.indent + delta).coerceIn(0, ParaStyle.MAX_INDENT)) }

    /** Whether every character of [start] until [end] has [kind] (an empty range: the character before it). */
    fun has(kind: SpanKind, start: Int, end: Int): Boolean {
        val a = if (end > start) start else (start - 1).coerceAtLeast(0)
        val b = if (end > start) end else (a + 1).coerceAtMost(text.length)
        if (b <= a) return false
        var at = a
        // the spans of the kind, merged, must cover a..b
        for (s in spans.filter { it.kind == kind && it.end > a && it.start < b }.sortedBy { it.start }) {
            if (s.start > at) return false
            at = maxOf(at, s.end)
            if (at >= b) return true
        }
        return at >= b
    }

    /** [kind] (with [value]) on [start] until [end], or taken off it when [on] is false; spans of the kind are merged. */
    fun styled(kind: SpanKind, start: Int, end: Int, on: Boolean = true, value: Int = 0): RichText {
        val a = start.coerceIn(0, text.length)
        val b = end.coerceIn(0, text.length)
        if (b <= a) return this
        val out = ArrayList<TextSpan>()
        for (s in spans) {
            if (s.kind != kind || s.end <= a || s.start >= b) {
                out += s
                continue
            }
            if (s.start < a) out += s.copy(end = a)
            if (s.end > b) out += s.copy(start = b)
        }
        if (on) out += TextSpan(a, b, kind, value)
        return copy(spans = merge(out))
    }

    /** The characters [start] until [end] as their own text; the paragraphs they touch keep their styles. */
    fun sub(start: Int, end: Int): RichText {
        val a = start.coerceIn(0, text.length)
        val b = end.coerceIn(a, text.length)
        val sp = spans.mapNotNull { s ->
            val x = maxOf(s.start, a)
            val y = minOf(s.end, b)
            if (y > x) s.copy(start = x - a, end = y - a) else null
        }
        val first = paragraphAt(a)
        val last = paragraphAt(b)
        val ps = (first..last).map { para(it) }
        return copy(text = text.substring(a, b), spans = sp, paras = ps).normalized()
    }

    /** [other] as the paragraphs after these ('\n' between), keeping this block's font, spacing and column. */
    fun join(other: RichText): RichText {
        val shift = text.length + 1
        val ps = (0 until paragraphCount).map { para(it) } + (0 until other.paragraphCount).map { other.para(it) }
        return copy(
            text = text + "\n" + other.text,
            spans = merge(spans + other.spans.map { it.copy(start = it.start + shift, end = it.end + shift) }),
            paras = ps,
        ).normalized()
    }

    /**
     * The text after replacing [start] until [end] with [insert] (a plain edit): spans move with the text, a span that ends
     * where the insertion is grows over it (typing goes on in the style before the cursor), one starting there does not, paragraph styles follow their
     * paragraphs; a new paragraph made by '\n' gets the style of the one it was split from.
     */
    fun replaced(start: Int, end: Int, insert: String): RichText {
        val a = start.coerceIn(0, text.length)
        val b = end.coerceIn(a, text.length)
        val delta = insert.length - (b - a)
        val sp = spans.mapNotNull { s ->
            fun moved(p: Int, isEnd: Boolean): Int = when {
                p < a -> p
                p > b -> p + delta
                p == a && p == b -> p + insert.length // the end grows over it, the start stays after it
                isEnd -> a + insert.length
                else -> a
            }
            val ns = moved(s.start, false)
            val ne = moved(s.end, true)
            if (ne > ns) s.copy(start = ns, end = ne) else null
        }
        val p0 = paragraphAt(a)
        val removed = text.substring(a, b).count { it == '\n' }
        val added = insert.count { it == '\n' }
        val ps = ArrayList<ParaStyle>()
        for (i in 0 until p0) ps += para(i)
        val split = para(p0)
        ps += split
        repeat(added) { ps += split.copy(checked = false) }
        for (i in p0 + removed + 1 until paragraphCount) ps += para(i)
        return copy(text = text.substring(0, a) + insert + text.substring(b), spans = merge(sp), paras = ps).normalized()
    }

    /**
     * The checklist paragraph of this text that is checklist paragraph [i] of [other] (an older copy of the same block, while it
     * is being typed): the same index when the texts are the same, else the nearest checklist paragraph with the same words; null:
     * none (or [i] of [other] is no checklist paragraph).
     */
    fun checkMatching(other: RichText, i: Int): Int? {
        if (other.para(i).kind != ParaKind.CHECK) return null
        if (text == other.text) return i.takeIf { para(it).kind == ParaKind.CHECK }
        val words = other.paragraphs().getOrNull(i)?.let { other.text.substring(it.first, it.last + 1) } ?: return null
        return paragraphs().withIndex()
            .filter { (j, r) -> para(j).kind == ParaKind.CHECK && text.substring(r.first, r.last + 1) == words }
            .minByOrNull { (j, _) -> kotlin.math.abs(j - i) }?.index
    }

    /** The number a numbered paragraph [i] shows: counting the numbered ones before it at its indent, deeper ones skipped. */
    fun numberOf(i: Int): Int {
        val me = para(i)
        if (me.kind != ParaKind.NUMBER) return 0
        var n = 1
        var j = i - 1
        while (j >= 0) {
            val p = para(j)
            when {
                p.indent > me.indent && p.kind.list -> {}
                p.indent == me.indent && p.kind == ParaKind.NUMBER -> n++
                else -> return n
            }
            j--
        }
        return n
    }

    companion object {
        fun plain(text: String) = RichText(text)

        /** Bullets by indent level. */
        fun bullet(indent: Int): String = BULLETS[indent % BULLETS.size]

        private val BULLETS = listOf("•", "◦", "▪")

        /**
         * Spans of the same kind and value that touch or overlap become one; empty ones go. A valued kind holds one value per
         * character: where two values of it meet, the later span in [list] wins.
         */
        fun merge(list: List<TextSpan>): List<TextSpan> {
            val out = ArrayList<TextSpan>()
            for ((kind, byKind) in list.filter { !it.isEmpty }.groupBy { it.kind }) {
                var layer = if (!kind.valued) byKind else emptyList()
                if (kind.valued) for (s in byKind) layer = layer.flatMap { o ->
                    if (o.end <= s.start || o.start >= s.end) listOf(o)
                    else listOfNotNull(o.copy(end = s.start).takeIf { !it.isEmpty }, o.copy(start = s.end).takeIf { !it.isEmpty })
                } + s
                for ((_, g) in layer.groupBy { it.value }) {
                    val m = ArrayList<TextSpan>()
                    for (s in g.sortedBy { it.start }) {
                        val last = m.lastOrNull()
                        if (last != null && s.start <= last.end) m[m.lastIndex] = last.copy(end = maxOf(last.end, s.end)) else m += s
                    }
                    out += m
                }
            }
            return out.sortedWith(SPAN_ORDER)
        }

        private val SPAN_ORDER = compareBy<TextSpan>({ it.start }, { it.end }, { it.kind.ordinal }, { it.value })
    }
}
