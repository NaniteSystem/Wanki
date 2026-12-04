package app.wanki.ink

import kotlin.math.ceil
import kotlin.math.floor

/**
 * «Вставить место»: everything on a page below a line moves down or up together. What is moved is told by its box, whatever
 * it is (a stroke, a text block, a picture, tape). Pure.
 */
object InsertSpace {
    /** Columns the page is cut into to see how close the writing above and below the line is. */
    private const val COLUMNS = 48
    /** Kept between what comes from the page before and what was on top of the page. */
    private const val GAP = 12f

    /** Whether the thing at [box] is below the line at [y]: most of it is. */
    fun isBelow(box: InkRect, y: Float): Boolean = box.centerY >= y

    /** How far up what is [moved] may go before it meets what stays, or the top of the page at [top] (null: there is none). */
    fun room(stay: List<InkRect>, moved: List<InkRect>, top: Float?): Float {
        if (moved.isEmpty()) return 0f
        val left = moved.minOf { it.left }
        val width = (moved.maxOf { it.right } - left).coerceAtLeast(1f)
        fun columns(r: InkRect): IntRange {
            val a = floor((r.left - left) / width * COLUMNS).toInt()
            val b = floor((r.right - left) / width * COLUMNS).toInt()
            return a.coerceAtLeast(0)..b.coerceAtMost(COLUMNS)
        }
        val low = FloatArray(COLUMNS + 1) { top ?: Float.NEGATIVE_INFINITY }
        for (r in stay) for (c in columns(r)) low[c] = maxOf(low[c], r.bottom)
        var room = Float.POSITIVE_INFINITY
        for (r in moved) for (c in columns(r)) room = minOf(room, r.top - low[c])
        return room.coerceAtLeast(0f)
    }

    /** The shift of a drag by [dy]: up no further than [room], down no further than [down] (null: as far as it goes). */
    fun limit(dy: Float, room: Float, down: Float?): Float {
        val most = if (down == null) dy else minOf(dy, maxOf(down, 0f))
        return maxOf(most, -room)
    }

    /** How far down [moved] may go before it leaves a page that ends at [bottom]. */
    fun roomBelow(moved: List<InkRect>, bottom: Float): Float = (bottom - (moved.maxOfOrNull { it.bottom } ?: bottom)).coerceAtLeast(0f)

    /**
     * Which of [moved] (where they were, before they go down by [dy]) no longer fit on a page that ends at [bottom]: whole lines,
     * from the first that does not fit on. What hung over the edge before stays where it is put.
     */
    fun overflow(moved: List<InkRect>, dy: Float, bottom: Float): List<Int> {
        if (dy <= 0f) return emptyList()
        val rows = rows(moved, moved.indices.filter { moved[it].bottom <= bottom })
        val first = rows.indexOfFirst { row -> row.any { moved[it].bottom + dy > bottom } }
        return if (first < 0) emptyList() else rows.drop(first).flatten().sorted()
    }

    /** [which] of [boxes] by lines, top to bottom: boxes that share half of the lower one's height are on one line. */
    internal fun rows(boxes: List<InkRect>, which: List<Int>): List<List<Int>> {
        val rows = ArrayList<MutableList<Int>>()
        var top = 0f
        var bottom = 0f
        for (i in which.sortedBy { boxes[it].centerY }) {
            val b = boxes[i]
            val shared = minOf(bottom, b.bottom) - maxOf(top, b.top)
            val least = minOf(bottom - top, b.height)
            if (rows.isNotEmpty() && shared >= 0f && shared >= least / 2) {
                rows.last() += i
                top = minOf(top, b.top)
                bottom = maxOf(bottom, b.bottom)
            } else {
                rows += mutableListOf(i)
                top = b.top
                bottom = b.bottom
            }
        }
        return rows
    }

    /** Where what does not fit goes on the next page: it moves by [dy], what is there already by [shift]. */
    data class Place(val dy: Float, val shift: Float)

    /**
     * The place of [block] (as it lies on its own page) at the top of a page [sheet] whose things take [existing] (null: an
     * empty page), from [top] down; in whole steps of [pitch] (the distance of the paper's lines, 0: none). Null when what is
     * there would not fit any more: a new page takes the block.
     */
    fun place(block: InkRect, existing: InkRect?, sheet: InkRect, top: Float, pitch: Float, grows: Boolean): Place? {
        val up = block.top - top
        val dy = if (pitch > 0f) -floor(up / pitch) * pitch else -up
        val end = block.bottom + dy
        if (!grows && end > sheet.bottom) return if (existing == null) Place(minOf(dy, sheet.bottom - block.bottom), 0f) else null
        if (existing == null || existing.top >= end) return Place(dy, 0f)
        val need = end + GAP - existing.top
        val shift = if (pitch > 0f) ceil(need / pitch) * pitch else need
        return if (!grows && existing.bottom + shift > sheet.bottom) null else Place(dy, shift)
    }
}
