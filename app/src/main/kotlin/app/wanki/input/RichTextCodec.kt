package app.wanki.input

/**
 * The formatting of a text block as stored in `page_objects.rich`, apart from its plain text (`page_objects.text`, which stays
 * what search, cards and recognition read). A plain block stores null, so blocks from before formatting stay as they were.
 *
 * One item per line, words separated by spaces:
 * ```
 * rich 1
 * font SERIF
 * spacing 150
 * column
 * para 2 BULLET 1 START 0      (paragraph index, kind, indent, alignment, checked; default paragraphs are left out)
 * span 0 5 BOLD 0              (start, end, kind, value)
 * ```
 * Lines and names this version does not know are skipped (a newer version's additions), spans are cut to the text and
 * paragraphs past its end dropped, so a text changed elsewhere (an older version, a card) never breaks a block. Pure.
 */
object RichTextCodec {
    private const val HEADER = "rich 1"

    /** Null for a plain block. */
    fun encode(r: RichText): String? {
        val n = r.normalized()
        if (n.isPlain) return null
        return buildString {
            append(HEADER)
            if (n.font != TextFont.SYSTEM) append("\nfont ").append(n.font.name)
            if (n.spacing != 100) append("\nspacing ").append(n.spacing)
            if (n.column) append("\ncolumn")
            n.paras.forEachIndexed { i, p ->
                if (!p.isDefault) append("\npara ").append(i).append(' ').append(p.kind.name).append(' ').append(p.indent)
                    .append(' ').append(p.align.name).append(' ').append(if (p.checked) 1 else 0)
            }
            for (s in n.spans) append("\nspan ").append(s.start).append(' ').append(s.end).append(' ').append(s.kind.name).append(' ').append(s.value)
        }
    }

    /** [text] with the formatting [rich] (null or unreadable: plain). */
    fun decode(text: String, rich: String?): RichText {
        if (rich.isNullOrEmpty()) return RichText(text)
        val lines = rich.split('\n')
        if (lines.first().trim() != HEADER) return RichText(text)
        var font = TextFont.SYSTEM
        var spacing = 100
        var column = false
        val paras = HashMap<Int, ParaStyle>()
        val spans = ArrayList<TextSpan>()
        for (line in lines.drop(1)) {
            val w = line.trim().split(' ').filter { it.isNotEmpty() }
            when (w.firstOrNull()) {
                "font" -> w.getOrNull(1)?.let { name -> TextFont.entries.firstOrNull { it.name == name } }?.let { font = it }
                "spacing" -> w.getOrNull(1)?.toIntOrNull()?.let { spacing = it.coerceIn(MIN_SPACING, MAX_SPACING) }
                "column" -> column = true
                "para" -> {
                    val i = w.getOrNull(1)?.toIntOrNull() ?: continue
                    val kind = ParaKind.entries.firstOrNull { it.name == w.getOrNull(2) } ?: continue
                    val indent = (w.getOrNull(3)?.toIntOrNull() ?: 0).coerceIn(0, ParaStyle.MAX_INDENT)
                    val align = TextAlign.entries.firstOrNull { it.name == w.getOrNull(4) } ?: TextAlign.START
                    if (i >= 0) paras[i] = ParaStyle(kind, indent, align, w.getOrNull(5) == "1")
                }
                "span" -> {
                    val a = w.getOrNull(1)?.toIntOrNull() ?: continue
                    val b = w.getOrNull(2)?.toIntOrNull() ?: continue
                    val kind = SpanKind.entries.firstOrNull { it.name == w.getOrNull(3) } ?: continue
                    spans += TextSpan(a, b, kind, w.getOrNull(4)?.toIntOrNull() ?: 0)
                }
            }
        }
        val count = text.count { it == '\n' } + 1
        val list = (0 until count).map { paras[it] ?: ParaStyle.DEFAULT }
        return RichText(text, RichText.merge(spans), list, font, spacing, column).normalized()
    }

    const val MIN_SPACING = 80
    const val MAX_SPACING = 300
}
