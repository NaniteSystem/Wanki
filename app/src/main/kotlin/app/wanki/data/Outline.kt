package app.wanki.data

/**
 * A table of contents: a flat list in which an item's children are the items after it with a deeper level, up to the next
 * one that is not deeper. Pure.
 */
object Outline {
    const val LEVELS = 3

    fun level(l: Int): Int = l.coerceIn(1, LEVELS)

    /** The positions of the item at [i] and everything under it. */
    fun block(items: List<OutlineItemEntity>, i: Int): IntRange {
        var end = i + 1
        while (end < items.size && items[end].level > items[i].level) end++
        return i until end
    }

    fun hasChildren(items: List<OutlineItemEntity>, i: Int): Boolean = block(items, i).count() > 1

    /** What is shown: nothing under a collapsed item. */
    fun <T> visible(items: List<T>, item: (T) -> OutlineItemEntity): List<T> {
        val result = ArrayList<T>()
        var hidden = Int.MAX_VALUE // the level of the collapsed item above
        for (t in items) {
            val e = item(t)
            if (e.level > hidden) continue
            result += t
            hidden = if (e.collapsed) e.level else Int.MAX_VALUE
        }
        return result
    }

    /** [id] with everything under it put before [beforeId] (null: at the end). Into itself: nothing changes. */
    fun moved(items: List<OutlineItemEntity>, id: String, beforeId: String?): List<OutlineItemEntity> {
        val i = items.indexOfFirst { it.id == id }
        if (i < 0) return items
        val range = block(items, i)
        val moving = items.slice(range)
        if (moving.any { it.id == beforeId }) return items
        val rest = items.filterIndexed { k, _ -> k !in range }
        val at = if (beforeId == null) rest.size else rest.indexOfFirst { it.id == beforeId }
        if (at < 0) return items
        return rest.take(at) + moving + rest.drop(at)
    }

    /**
     * Where a drag of [id] through the [shown] ids (its new order) put it: the id to pass to [moved] as `beforeId`. An
     * item dropped among its own children stays.
     */
    fun dropBefore(items: List<OutlineItemEntity>, shown: List<String>, id: String): String? {
        val i = items.indexOfFirst { it.id == id }
        if (i < 0) return null
        val own = items.slice(block(items, i)).mapTo(HashSet()) { it.id }
        return shown.drop(shown.indexOf(id) + 1).firstOrNull { it !in own }
    }

    /** [id] and everything under it [by] levels deeper (negative: higher); every level stays within 1..[LEVELS]. */
    fun shifted(items: List<OutlineItemEntity>, id: String, by: Int): List<OutlineItemEntity> {
        val i = items.indexOfFirst { it.id == id }
        if (i < 0 || level(items[i].level + by) == items[i].level) return items
        val range = block(items, i)
        return items.mapIndexed { k, e -> if (k in range) e.copy(level = level(e.level + by)) else e }
    }

    /** Without [id]; what was under it goes up one level. */
    fun without(items: List<OutlineItemEntity>, id: String): List<OutlineItemEntity> {
        val i = items.indexOfFirst { it.id == id }
        if (i < 0) return items
        val range = block(items, i)
        return items.mapIndexedNotNull { k, e -> if (k == i) null else if (k in range) e.copy(level = level(e.level - 1)) else e }
    }

    /**
     * The outline [now] with [id], removed from [before], put back: before what followed it, with what was under it at its
     * old level unless it was changed since.
     */
    fun putBack(now: List<OutlineItemEntity>, before: List<OutlineItemEntity>, id: String): List<OutlineItemEntity> {
        val i = before.indexOfFirst { it.id == id }
        if (i < 0 || now.any { it.id == id }) return now
        val under = before.slice(block(before, i)).drop(1).associate { it.id to it.level }
        val present = now.mapTo(HashSet()) { it.id }
        val next = before.drop(i + 1).firstOrNull { it.id in present }?.id
        val at = if (next == null) now.size else now.indexOfFirst { it.id == next }
        val levels = now.map { e -> under[e.id]?.takeIf { e.level == level(it - 1) }?.let { e.copy(level = it) } ?: e }
        return levels.take(at) + before[i] + levels.drop(at)
    }

    /** The collapsed items an item of [level] put at [at] would be hidden in, opened. */
    fun opened(items: List<OutlineItemEntity>, at: Int, level: Int): List<OutlineItemEntity> {
        val result = items.toMutableList()
        var above = level
        for (k in at - 1 downTo 0) {
            if (items[k].level >= above) continue
            above = items[k].level
            if (items[k].collapsed) result[k] = items[k].copy(collapsed = false)
        }
        return result
    }

    /** Where an item at [y] of page [pageIndex] goes: after the last item that is before it in the entry. */
    fun insertAt(items: List<OutlinePlace>, pageIndex: Int, y: Float): Int =
        items.indexOfLast { it.pageIndex < pageIndex || (it.pageIndex == pageIndex && (it.item.y ?: 0f) <= y) } + 1

    /** An item's title from recognised text: one line, not too long. */
    fun title(text: String): String = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ").let {
        if (it.length <= TITLE_MAX) it else it.take(TITLE_MAX).substringBeforeLast(' ').ifEmpty { it.take(TITLE_MAX) } + "…"
    }

    private const val TITLE_MAX = 120
}
