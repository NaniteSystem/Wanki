package app.wanki.input

import app.wanki.ink.BrushKind

/** A pen put aside with everything it is set to. */
data class FavoritePen(val kind: ToolKind, val pen: BrushKind, val color: Int, val size: Float, val opacity: Float, val traits: PenTraits) {
    /** [t] with this pen in hand; the other pens stay as they are, and so do this pen's quick colours. */
    fun take(t: ToolSelection): ToolSelection {
        val picked = t.pick(kind, if (kind == ToolKind.PEN) pen else t.pen)
        return picked.copy(color = color, size = size).withOpacity(opacity).with { traits.copy(slots = it.slots) }
    }

    /** It is what [t] has in hand. */
    fun isIn(t: ToolSelection): Boolean = t.kind.draws && this == FavoritePens.of(t)
}

/** The favourite pens. Pure. */
object FavoritePens {
    const val MAX = 20

    /** What [t] has in hand (a tool that draws). */
    fun of(t: ToolSelection): FavoritePen =
        FavoritePen(t.kind, t.brushKind, t.color, t.size, t.opacity, t.traits.copy(color = null, size = null, slots = null))

    /** [t]'s pen among them (once, at the end), unless there is no room or it does not draw. */
    fun added(list: List<FavoritePen>, t: ToolSelection): List<FavoritePen> {
        if (!t.kind.draws || list.size >= MAX) return list
        val f = of(t)
        return if (f in list) list else list + f
    }

    /** "KIND:PEN:color:size:opacity:traits;…" */
    fun encode(list: List<FavoritePen>): String =
        list.joinToString(";") { "${it.kind.name}:${it.pen.name}:${it.color}:${it.size}:${it.opacity}:${encodeTraits(it.traits)}" }

    /** Inverse of [encode]; what cannot be read is left out. */
    fun decode(s: String): List<FavoritePen> = s.split(';').mapNotNull { one ->
        val p = one.split(':')
        if (p.size != 6) return@mapNotNull null
        val kind = ToolKind.entries.firstOrNull { it.name == p[0] && it.draws } ?: return@mapNotNull null
        val pen = BrushKind.entries.firstOrNull { it.name == p[1] } ?: return@mapNotNull null
        val fits = when (kind) {
            ToolKind.MARKER -> pen == BrushKind.MARKER
            ToolKind.HIGHLIGHTER -> pen == BrushKind.HIGHLIGHTER
            else -> pen in ToolSelection.PENS
        }
        val color = p[2].toIntOrNull()
        val size = p[3].toFloatOrNull()?.takeIf { it.isFinite() && it > 0f }
        val opacity = p[4].toFloatOrNull()?.takeIf { it in ToolSelection.MIN_OPACITY..1f }
        val traits = decodeTraits(p[5], pen)
        if (!fits || color == null || size == null || opacity == null || traits == null) null else FavoritePen(kind, pen, color, size, opacity, traits)
    }.distinct().take(MAX)
}
