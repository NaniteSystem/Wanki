package app.wanki.ui.toolbar

import app.wanki.input.ToolKind
import app.wanki.input.ToolSelection

/** What can be on the floating toolbar. */
enum class BarItem(val tool: ToolKind? = null) {
    PEN(ToolKind.PEN), MARKER(ToolKind.MARKER), HIGHLIGHTER(ToolKind.HIGHLIGHTER), ERASER(ToolKind.ERASER),
    LASSO(ToolKind.LASSO), TEXT(ToolKind.TEXT), MASK(ToolKind.MASK), SPACE(ToolKind.SPACE), COLORS, FAVORITES, UNDO, REDO, ZOOM,
}

/** The toolbar as the user arranged it: every item once, in order, and which of them are not on the bar. Pure. */
data class BarConfig(val order: List<BarItem> = BarItem.entries, val hidden: Set<BarItem> = emptySet()) {
    val shown: List<BarItem> get() = order.filter { it !in hidden }

    /** The items for a page; [objects]: it takes text blocks and tape (and is a sheet, with lines to write on in the zoom box). */
    fun items(objects: Boolean): List<BarItem> =
        if (objects) shown else shown.filter { it != BarItem.TEXT && it != BarItem.MASK && it != BarItem.ZOOM }

    /** [item] on the bar or off it. The last tool stays: a bar without any could not be written with. */
    fun show(item: BarItem, on: Boolean): BarConfig {
        val next = copy(hidden = if (on) hidden - item else hidden + item)
        return if (next.items(objects = false).any { it.tool != null }) next else this
    }

    fun move(from: Int, to: Int): BarConfig =
        if (from !in order.indices || to !in order.indices) this
        else copy(order = order.toMutableList().apply { add(to, removeAt(from)) })

    /** "PEN,-MARKER,…": in order, the hidden ones with a minus. */
    fun encode(): String = order.joinToString(",") { (if (it in hidden) "-" else "") + it.name }

    companion object {
        /** Inverse of [encode]; unknown items are left out, ones it does not name (of a newer version) go to the end. */
        fun decode(s: String): BarConfig {
            val order = LinkedHashSet<BarItem>()
            val hidden = HashSet<BarItem>()
            for (part in s.split(',')) {
                val item = BarItem.entries.firstOrNull { it.name == part.removePrefix("-") } ?: continue
                if (order.add(item) && part.startsWith("-")) hidden += item
            }
            order += BarItem.entries
            val c = BarConfig(order.toList(), hidden)
            return if (c.items(objects = false).any { it.tool != null }) c else c.copy(hidden = hidden - BarItem.PEN)
        }
    }
}

/** The colours on the toolbar. Pure. */
object QuickColors {
    const val MIN = 3
    const val MAX = 5
    val Default: List<Int> = listOf(ToolSelection.DEFAULT_INK, 0xFF1E5BD8.toInt(), 0xFFD23C3C.toInt(), 0xFF2E9E5B.toInt())

    fun encode(colors: List<Int>): String = colors.joinToString(",")

    /** Inverse of [encode]; anything unreadable gives [Default]. */
    fun decode(s: String): List<Int> {
        val colors = s.split(',').map { it.toIntOrNull() ?: return Default }
        return if (colors.size in MIN..MAX) colors else Default
    }

    /** One more colour: the first of the palette that is not there yet. */
    fun more(colors: List<Int>): List<Int> =
        if (colors.size >= MAX) colors else colors + (ToolSelection.PALETTE.firstOrNull { it !in colors } ?: ToolSelection.DEFAULT_INK)

    fun fewer(colors: List<Int>): List<Int> = if (colors.size <= MIN) colors else colors.dropLast(1)

    fun replace(colors: List<Int>, i: Int, color: Int): List<Int> = colors.mapIndexed { at, c -> if (at == i) color else c }
}
