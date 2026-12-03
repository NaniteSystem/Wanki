package app.wanki.data

import app.wanki.ink.InkAffine
import app.wanki.ink.InkRect
import app.wanki.ui.common.PageGeometry

/**
 * Turning a page by quarter turns clockwise, with everything on it. The maps are exact (no sines), so ink turned there
 * and back is stored as it was. Pure.
 */
object PageTurn {
    /** Moves world points of a page ([landscape] before the turn) to where they are after [turns] quarter turns. */
    fun map(landscape: Boolean, turns: Int): InkAffine {
        var m = InkAffine.identity
        var wide = landscape
        repeat(Math.floorMod(turns, 4)) {
            val height = PageGeometry.size(wide).height
            m = m.then(InkAffine(0f, 1f, -1f, 0f, height, 0f))
            wide = !wide
        }
        return m
    }

    fun landscape(before: Boolean, turns: Int): Boolean = if (Math.floorMod(turns, 2) == 0) before else !before

    fun rect(m: InkAffine, r: InkRect): InkRect {
        val (x1, y1) = m.apply(r.left, r.top)
        val (x2, y2) = m.apply(r.right, r.bottom)
        return InkRect(minOf(x1, x2), minOf(y1, y2), maxOf(x1, x2), maxOf(y1, y2))
    }

    /** An object of any kind (one this version does not know too): its centre moves, it turns about it. */
    fun turned(m: InkAffine, turns: Int, o: PageObjectEntity): PageObjectEntity {
        val (cx, cy) = m.apply(o.x + o.w / 2, o.y + o.h / 2)
        return o.copy(x = cx - o.w / 2, y = cy - o.h / 2, rotation = (o.rotation + 90f * Math.floorMod(turns, 4)) % 360f)
    }

    fun turned(m: InkAffine, l: PageLineEntity): PageLineEntity =
        rect(m, InkRect(l.left, l.top, l.right, l.bottom)).let { l.copy(left = it.left, top = it.top, right = it.right, bottom = it.bottom) }
}
