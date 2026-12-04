package app.wanki.pdf

import app.wanki.ink.InkRect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One line of text on a page background (the text layer of a PDF page, or what OCR read on a picture), its box in the
 * background's own unit square: 0..1 across and down the page as stored, before any turn of the page.
 */
data class TextLine(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/** A line of text placed on the page, in world units. */
data class WorldLine(val text: String, val box: InkRect)

/** The text layer of a background: storage format, building and placing on the page. Pure. */
object TextLayer {
    private const val VERSION = "1"

    /** The searchable text: the lines in order, one per row. */
    fun text(lines: List<TextLine>): String = lines.joinToString("\n") { it.text }

    /**
     * `1` (and ` <aspect>`, the read page's width / height, when known) then one row per line: `left top right bottom<TAB>text`,
     * the text with `\`, tab and line breaks escaped.
     */
    fun encode(lines: List<TextLine>, aspect: Float = 0f): String = buildString {
        append(VERSION)
        if (aspect > 0f) append(' ').append(num(aspect))
        for (l in lines) {
            append('\n')
            append(num(l.left)).append(' ').append(num(l.top)).append(' ').append(num(l.right)).append(' ').append(num(l.bottom))
            append('\t').append(escape(l.text))
        }
    }

    /** What [encode] wrote; rows it cannot read (or another version) are left out. */
    fun decode(s: String?): List<TextLine> {
        if (s.isNullOrEmpty()) return emptyList()
        val rows = s.split('\n')
        if (rows.first().substringBefore(' ') != VERSION) return emptyList()
        return rows.drop(1).mapNotNull { row ->
            val tab = row.indexOf('\t')
            if (tab < 0) return@mapNotNull null
            val n = row.substring(0, tab).split(' ').mapNotNull { it.toFloatOrNull() }
            if (n.size != 4) return@mapNotNull null
            TextLine(unescape(row.substring(tab + 1)), n[0], n[1], n[2], n[3])
        }
    }

    /** The aspect [encode] stored, or null. */
    fun aspect(s: String?): Float? {
        val head = s?.substringBefore('\n') ?: return null
        if (head.substringBefore(' ') != VERSION) return null
        return head.substringAfter(' ', "").toFloatOrNull()?.takeIf { it > 0f }
    }

    private fun num(f: Float): String = ((f * 10000).roundToInt() / 10000f).toString()

    private fun escape(t: String) = t.replace("\\", "\\\\").replace("\t", "\\t").replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "\\n")

    private fun unescape(t: String): String {
        val b = StringBuilder(t.length)
        var i = 0
        while (i < t.length) {
            val c = t[i]
            if (c == '\\' && i + 1 < t.length) {
                when (t[i + 1]) {
                    'n' -> b.append('\n')
                    't' -> b.append('\t')
                    else -> b.append(t[i + 1])
                }
                i += 2
            } else { b.append(c); i++ }
        }
        return b.toString()
    }

    /** A box in page points (or pixels), origin top left. */
    data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float)

    /**
     * The lines of a PDF page from its text and the boxes the PDF gives for it ([pageW] × [pageH] points), whatever they
     * are: one box per row of the text (zipped), one per character (with or without the spaces: the characters are put
     * together into lines), or any other pieces (merged into lines, the text's words dealt out to them by their widths, in
     * reading order).
     */
    fun fromPdf(text: String, boxes: List<Box>, pageW: Float, pageH: Float): List<TextLine> {
        if (pageW <= 0f || pageH <= 0f || boxes.isEmpty()) return emptyList()
        val usable = boxes.filter { it.right > it.left && it.bottom > it.top }
        if (usable.isEmpty()) return emptyList()
        fun line(t: String, b: Box) = TextLine(
            t.trim(), (b.left / pageW).coerceIn(0f, 1f), (b.top / pageH).coerceIn(0f, 1f),
            (b.right / pageW).coerceIn(0f, 1f), (b.bottom / pageH).coerceIn(0f, 1f),
        )
        val rows = text.split(Regex("\r\n|\n|\r")).filter { it.isNotBlank() }
        if (rows.size == usable.size) return rows.zip(usable).map { (t, b) -> line(t, b) }.filter { it.text.isNotEmpty() }
        if (boxes.size == text.length) return byCharacters(text.toList(), boxes).map { (t, b) -> line(t, b) }
        val visible = text.filterNot { it.isWhitespace() }
        if (boxes.size == visible.length) return byCharacters(visible.toList(), boxes).map { (t, b) -> line(t, b) }
        val merged = mergeBoxes(usable)
        if (rows.size == merged.size) return rows.zip(merged).map { (t, b) -> line(t, b) }
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val total = merged.sumOf { (it.right - it.left).toDouble() }
        val out = ArrayList<TextLine>()
        var from = 0
        var acc = 0.0
        merged.forEachIndexed { i, b ->
            acc += b.right - b.left
            val to = if (i == merged.lastIndex) words.size else (words.size * acc / total).roundToInt().coerceIn(from, words.size)
            if (to > from) out += line(words.subList(from, to).joinToString(" "), b)
            from = to
        }
        return out
    }

    /** Whether [b] goes on the line [line] so far: they share most of their height and [b] starts near its end. */
    private fun sameLine(line: Box, b: Box): Boolean {
        val h = min(line.bottom - line.top, b.bottom - b.top)
        if (h <= 0f) return false
        val overlap = min(line.bottom, b.bottom) - max(line.top, b.top)
        return overlap >= h * 0.5f && b.left >= line.left - h && b.left - line.right <= h * 2.5f
    }

    private fun join(a: Box, b: Box) = Box(min(a.left, b.left), min(a.top, b.top), max(a.right, b.right), max(a.bottom, b.bottom))

    /** Pieces of text (characters, words, runs) in reading order merged into the boxes of their lines. */
    fun mergeBoxes(boxes: List<Box>): List<Box> {
        val out = ArrayList<Box>()
        for (b in boxes) {
            if (b.right <= b.left || b.bottom <= b.top) continue
            val last = out.lastOrNull()
            if (last != null && sameLine(last, b)) out[out.lastIndex] = join(last, b) else out += b
        }
        return out
    }

    /** One box per character: characters on the same line become one line; empty boxes (spaces) join the line they are in. */
    private fun byCharacters(chars: List<Char>, boxes: List<Box>): List<Pair<String, Box>> {
        val out = ArrayList<Pair<String, Box>>()
        var text = StringBuilder()
        var box: Box? = null
        chars.zip(boxes).forEach { (c, b) ->
            if (c == '\n' || c == '\r') {
                box?.let { out += text.toString() to it }
                text = StringBuilder(); box = null
                return@forEach
            }
            val empty = b.right <= b.left || b.bottom <= b.top
            val cur = box
            when {
                empty -> if (cur != null) text.append(c)
                cur == null -> { text.append(c); box = b }
                sameLine(cur, b) -> { text.append(c); box = join(cur, b) }
                else -> { out += text.toString() to cur; text = StringBuilder().append(c); box = b }
            }
        }
        box?.let { out += text.toString() to it }
        return out.filter { it.first.isNotBlank() }
    }

    /**
     * Lines read by OCR: each row's text and box in the picture's pixels ([w] × [h]), in the recogniser's (reading) order;
     * blank rows and empty boxes are left out.
     */
    fun fromBoxes(rows: List<Pair<String, Box>>, w: Float, h: Float): List<TextLine> {
        if (w <= 0f || h <= 0f) return emptyList()
        return rows.filter { (t, b) -> t.isNotBlank() && b.right > b.left && b.bottom > b.top }
            .map { (t, b) ->
                TextLine(
                    t.trim(), (b.left / w).coerceIn(0f, 1f), (b.top / h).coerceIn(0f, 1f),
                    (b.right / w).coerceIn(0f, 1f), (b.bottom / h).coerceIn(0f, 1f),
                )
            }
    }

    /**
     * Where [line] is on the page: the background ([aspect] = width / height before turning) fitted into [box] after
     * [turn] clockwise quarter turns, as the screen draws it.
     */
    fun toWorld(line: TextLine, aspect: Float, turn: Int, box: InkRect): InkRect {
        val t = ((turn % 4) + 4) % 4
        val a = if (aspect > 0f) aspect else 1f
        val (w, h) = if (t % 2 == 1) 1f to a else a to 1f
        val k = min(box.width / w, box.height / h)
        val fw = w * k
        val fh = h * k
        val l = box.left + (box.width - fw) / 2
        val tp = box.top + (box.height - fh) / 2
        fun map(u: Float, v: Float): Pair<Float, Float> {
            val (x, y) = when (t) {
                1 -> (1 - v) to u
                2 -> (1 - u) to (1 - v)
                3 -> v to (1 - u)
                else -> u to v
            }
            return (l + x * fw) to (tp + y * fh)
        }
        val (x0, y0) = map(line.left, line.top)
        val (x1, y1) = map(line.right, line.bottom)
        return InkRect(min(x0, x1), min(y0, y1), max(x0, x1), max(y0, y1))
    }

    fun placed(lines: List<TextLine>, aspect: Float, turn: Int, box: InkRect): List<WorldLine> =
        lines.map { WorldLine(it.text, toWorld(it, aspect, turn, box)) }

    /**
     * The text of the lines inside [area]: a line is taken when its middle is between the area's top and bottom and it
     * overlaps the area across; a line only partly across gives the words its covered part holds (by their place in
     * the line). Lines are joined with line breaks, in reading order (top to bottom, then left to right).
     */
    fun textIn(lines: List<WorldLine>, area: InkRect): String {
        val picked = lines.filter { l ->
            val cy = (l.box.top + l.box.bottom) / 2
            cy >= area.top && cy <= area.bottom && l.box.right > area.left && l.box.left < area.right
        }.sortedWith(compareBy({ it.box.top }, { it.box.left }))
        return picked.mapNotNull { l -> part(l, area.left, area.right).takeIf { it.isNotBlank() } }.joinToString("\n")
    }

    /** The words of [l] whose middle lies between [x0] and [x1]. */
    fun part(l: WorldLine, x0: Float, x1: Float): String {
        if (x0 <= l.box.left && x1 >= l.box.right) return l.text
        val text = l.text
        if (text.isEmpty() || l.box.width <= 0f) return ""
        val words = Regex("\\S+").findAll(text).toList()
        return words.filter { m ->
            val mid = l.box.left + l.box.width * ((m.range.first + m.range.last + 1) / 2f) / text.length
            mid in x0..x1
        }.joinToString(" ") { it.value }
    }
}
