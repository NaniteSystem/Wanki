package app.wanki.input

import androidx.compose.runtime.mutableStateListOf
import app.wanki.ink.InkRect
import kotlin.math.sqrt

/**
 * Which pages of the feed have their ink in memory: the visible ones and their neighbours, so a long entry costs no more
 * than a short one.
 */
object FeedWindow {
    /** Pages loaded on each side of the visible ones. */
    const val AHEAD = 1
    /** A loaded page stays until it is further than this from the visible ones, so a page at the edge does not load and unload with every small scroll. */
    const val KEEP = 2

    /** The pages to load. While the opening page is not [settled], only what is on screen. */
    fun need(visible: IntRange, count: Int, settled: Boolean = true): IntRange = around(visible, count, if (settled) AHEAD else 0)

    /** The pages that may stay loaded. */
    fun keep(visible: IntRange, count: Int): IntRange = around(visible, count, KEEP)

    private fun around(visible: IntRange, count: Int, n: Int): IntRange {
        if (count <= 0 || visible.isEmpty()) return IntRange.EMPTY
        return (visible.first - n).coerceIn(0, count - 1)..(visible.last + n).coerceIn(0, count - 1)
    }

    class Change(val load: List<String>, val unload: List<String>)

    /**
     * What to load (the visible pages first, then the neighbours) and unload. [pinned] pages (an unsaved one, one being
     * written on) are never unloaded; pages no longer among [ids] always are, unless pinned.
     */
    fun change(ids: List<String>, loaded: Set<String>, visible: IntRange, pinned: Set<String> = emptySet(), settled: Boolean = true): Change {
        val need = need(visible, ids.size, settled)
        val load = need.sortedBy { if (it in visible) 0 else 1 }.map { ids[it] }.filter { it !in loaded }
        val keep = keep(visible, ids.size).mapTo(HashSet()) { ids[it] }
        return Change(load, loaded.filter { it !in keep && it !in pinned })
    }

    /**
     * The long side in px of a page's PDF or picture background: a page off screen is kept small, and the visible ones
     * share the memory one page alone may take.
     */
    fun backgroundSide(side: Int, visible: Boolean, visibleCount: Int): Int =
        if (!visible) PageBackgrounds.MIN_SIDE
        else side.coerceIn(PageBackgrounds.MIN_SIDE, maxOf(PageBackgrounds.MIN_SIDE, (PageBackgrounds.MAX_SIDE / sqrt(visibleCount.coerceAtLeast(1).toFloat())).toInt()))
}

/** When an entry gets a new page by itself: never while its last page is still empty. */
object AutoPage {
    /** The share of the sheet's height at its bottom where writing adds a page. */
    const val ZONE = 0.15f

    /** A page nothing was put on. */
    fun isEmpty(strokes: Int, objects: Int, background: Boolean): Boolean = strokes == 0 && objects == 0 && !background

    /** The stroke [stroke] (its bounds) reaches the bottom of [sheet]. */
    fun inZone(stroke: InkRect, sheet: InkRect): Boolean = stroke.bottom >= sheet.bottom - sheet.height * ZONE

    /** Whether a stroke just written on page [index] of [count] adds one. An [endless] page grows instead. */
    fun afterStroke(index: Int, count: Int, stroke: InkRect, sheet: InkRect, endless: Boolean, adding: Boolean): Boolean =
        index == count - 1 && !endless && !adding && inZone(stroke, sheet)

    /** Whether pulling the feed up past its end adds one. [lastEmpty] null: the last page has not been read yet. */
    fun afterPull(lastEmpty: Boolean?, endless: Boolean, adding: Boolean): Boolean = lastEmpty == false && !endless && !adding
}

/**
 * The order of edits across the pages of the feed, so «Отменить» takes back the last thing done on any of them. Each
 * page keeps its own undo steps; this only remembers whose turn it is.
 */
class FeedHistory {
    private val done = mutableStateListOf<String>()
    private val undone = mutableStateListOf<String>()

    /** A new undo step on page [id]. */
    fun edited(id: String) {
        done += id
        if (done.size > MAX) done.removeAt(0)
        undone.clear()
    }

    /** Page [id] was unloaded: its steps are gone. */
    fun forget(id: String) {
        done.removeAll { it == id }
        undone.removeAll { it == id }
    }

    fun canUndo(can: (String) -> Boolean): Boolean = done.any(can)
    fun canRedo(can: (String) -> Boolean): Boolean = undone.any(can)

    /** Undoes the last step through [undo]; returns its page, null when nothing was undone. Steps a page no longer has are skipped. */
    fun undo(can: (String) -> Boolean, undo: (String) -> Boolean): String? = step(done, undone, can, undo)

    fun redo(can: (String) -> Boolean, redo: (String) -> Boolean): String? = step(undone, done, can, redo)

    private fun step(from: MutableList<String>, to: MutableList<String>, can: (String) -> Boolean, apply: (String) -> Boolean): String? {
        while (from.isNotEmpty()) {
            val id = from.last()
            if (!can(id)) {
                from.removeAt(from.lastIndex)
                continue
            }
            if (!apply(id)) return null // a gesture is open on that page
            from.removeAt(from.lastIndex)
            to += id
            return id
        }
        return null
    }

    private companion object {
        const val MAX = 400
    }
}
