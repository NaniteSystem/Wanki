package app.wanki.input

/**
 * «Печатать страницу»: the text column of a page ([RichText.column]) holds what fits on its sheet; the rest flows on to
 * the column of the next page. Pure: the editor lays the text out and gives the lines here.
 */
object TextFlow {
    /** The text column of a sheet: inside margins of 8 % of its shorter side. */
    fun column(sheet: app.wanki.ink.InkRect): app.wanki.ink.InkRect {
        val m = minOf(sheet.width, sheet.height) * MARGIN
        return app.wanki.ink.InkRect(sheet.left + m, sheet.top + m, sheet.right - m, sheet.bottom - m)
    }

    const val MARGIN = 0.08f

    /**
     * Where text laid out in lines ([lineStarts]: offset of each line's first character, [lineBottoms]: its bottom from the
     * top of the text) is cut to fit [height]: the start of the first line that does not fit, null when all of it fits.
     * The first line always stays, so the text moves on even on a sheet with room for less than a line.
     */
    fun cut(lineStarts: List<Int>, lineBottoms: List<Float>, height: Float): Int? {
        val n = minOf(lineStarts.size, lineBottoms.size)
        for (i in 1 until n) if (lineBottoms[i] > height) return lineStarts[i]
        return null
    }

    /**
     * [r] cut at [offset] (a line start) into what stays and what goes on. At a paragraph start the '\n' before it goes;
     * inside a paragraph the spaces before the cut stay out of both halves' ends, and the paragraph's style goes on in the
     * second half. The second half is null when nothing but white space would go on.
     */
    fun split(r: RichText, offset: Int): Pair<RichText, RichText?> {
        val text = r.text
        val at = offset.coerceIn(0, text.length)
        if (at == 0) return RichText("", font = r.font, spacing = r.spacing, column = r.column) to r
        val headEnd = if (text[at - 1] == '\n') at - 1 else {
            var e = at
            while (e > 0 && text[e - 1] == ' ') e--
            e
        }
        val head = r.sub(0, headEnd)
        val tail = r.sub(at, text.length)
        return head to tail.takeIf { it.text.isNotBlank() }
    }

    /** The column of the next page once [tail] comes to it: [tail] first, then what [next] held (null: it had no column). */
    fun prepend(tail: RichText, next: RichText?): RichText =
        if (next == null || next.text.isEmpty()) tail.copy(column = true) else tail.copy(column = true).join(next)
}
