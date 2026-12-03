package app.wanki.data

/** Orders of page ids within an entry. Pure. */
object PageOrder {
    /** Where copies of [ids] go: right after the last of them. */
    fun afterLast(order: List<String>, ids: Collection<String>): Int = order.indexOfLast { it in ids } + 1

    /** [order] with [added] put in at [at] (clamped). */
    fun inserted(order: List<String>, at: Int, added: List<String>): List<String> =
        at.coerceIn(0, order.size).let { order.take(it) + added + order.drop(it) }

    /** Every page of [ids] brought next to [anchor] (one of them), keeping their order: a dragged selection. */
    fun gathered(order: List<String>, ids: Set<String>, anchor: String): List<String> {
        if (anchor !in ids || anchor !in order) return order
        val block = order.filter { it in ids }
        val before = order.takeWhile { it != anchor }.filter { it !in ids }
        val after = order.dropWhile { it != anchor }.filter { it !in ids }
        return before + block + after
    }

    /** Where page [id] is now; one that is gone (or null): [index], within the list. */
    fun keep(order: List<String>, id: String?, index: Int): Int {
        val at = if (id == null) -1 else order.indexOf(id)
        return if (at >= 0) at else index.coerceIn(0, order.lastIndex.coerceAtLeast(0))
    }

    /**
     * The order [before] an operation, for the pages that are there [now]. Pages made since stay after the page they
     * follow now (first: at the start).
     */
    fun restored(now: List<String>, before: List<String>): List<String> {
        val present = now.toSet()
        val old = before.filter { it in present }
        val known = old.toSet()
        val result = old.toMutableList()
        var previous: String? = null
        for (id in now) {
            if (id !in known) result.add(previous?.let { result.indexOf(it) + 1 } ?: 0, id)
            previous = id
        }
        return result
    }
}
