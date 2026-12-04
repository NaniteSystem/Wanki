package app.wanki.ink

/**
 * «Лупа письма»: the frame on the page that the zoom box shows, and where it goes while one writes in it. Frames are
 * rectangles on the page; nothing here knows of the screen. Pure.
 */
object ZoomFrame {
    /** The share of the frame at its end where writing moves it on. */
    const val ZONE = 0.25f
    /** At the end of a line there is nowhere to go on to: it is written up to the edge. */
    private const val LAST_ZONE = 0.06f
    /** How much of what was written stays in view at the beginning of the moved frame. */
    private const val KEEP = 0.15f
    private const val BACK = 0.6f
    /** Where in the frame's height the line to write on is. */
    private const val BASELINE = 0.62f

    /** Where lines are written: between [left] and [right], the frame within [top]..[bottom]; [rtl]: from right to left. */
    data class Area(val left: Float, val right: Float, val top: Float, val bottom: Float, val pitch: Float, val rtl: Boolean = false)

    /**
     * A frame [w] × [h] for writing on the line nearest to [y], at the start of it or ([x] given) around x. Lines lie at
     * [first] + n × pitch.
     */
    fun at(x: Float?, y: Float, w: Float, h: Float, area: Area, first: Float): InkRect {
        val n = Math.round((y - first) / area.pitch).coerceAtLeast(0)
        val top = first + n * area.pitch - h * BASELINE
        val left = x?.minus(w / 2) ?: start(w, area)
        return clamp(InkRect(left, top, left + w, top + h), area)
    }

    private fun start(w: Float, a: Area) = if (a.rtl) a.right - w else a.left
    private fun end(w: Float, a: Area) = if (a.rtl) a.left else a.right - w
    private fun atEnd(f: InkRect, a: Area) = if (a.rtl) f.left <= a.left + 1f else f.right >= a.right - 1f

    /** Inside the area: a frame wider than a line starts where the line does. */
    fun clamp(f: InkRect, a: Area): InkRect {
        val left = if (f.width >= a.right - a.left) start(f.width, a) else f.left.coerceIn(a.left, a.right - f.width)
        val top = if (f.height >= a.bottom - a.top) a.top else f.top.coerceIn(a.top, a.bottom - f.height)
        return InkRect(left, top, left + f.width, top + f.height)
    }

    /** The part of the frame where writing moves it on. */
    fun zone(f: InkRect, a: Area): InkRect {
        val w = f.width * if (atEnd(f, a)) LAST_ZONE else ZONE
        return if (a.rtl) f.copy(right = f.left + w) else f.copy(left = f.right - w)
    }

    /** The stroke [written] in the frame reaches its end. */
    fun reaches(f: InkRect, written: InkRect, a: Area): Boolean {
        if (!f.intersects(written)) return false
        val z = zone(f, a)
        return if (a.rtl) written.left <= z.right else written.right >= z.left
    }

    /** The frame after [written] reached its end: further along the line, or on the next one; null at the end of the page. */
    fun advance(f: InkRect, written: InkRect, a: Area): InkRect? {
        if (atEnd(f, a)) return newLine(f, a)
        val keep = f.width * KEEP
        val to = if (a.rtl) minOf(written.left + keep - f.width, f.left) else maxOf(written.right - keep, f.left)
        val left = if (a.rtl) maxOf(to, end(f.width, a)) else minOf(to, end(f.width, a))
        return f.copy(left = left, right = left + f.width)
    }

    /** At the beginning of the next line; null when there is none on the page. */
    fun newLine(f: InkRect, a: Area): InkRect? {
        val left = start(f.width, a)
        val down = InkRect(left, f.top + a.pitch, left + f.width, f.bottom + a.pitch)
        // the last line may be lower in the frame than the others
        if (f.bottom >= a.bottom - 1f) return null
        return clamp(down, a)
    }

    /** Back along the line; at its beginning, to the end of the line above. */
    fun back(f: InkRect, a: Area): InkRect {
        val begins = if (a.rtl) f.right >= a.right - 1f else f.left <= a.left + 1f
        if (begins) {
            if (f.top <= a.top + 1f) return f
            val left = end(f.width, a)
            return clamp(InkRect(left, f.top - a.pitch, left + f.width, f.bottom - a.pitch), a)
        }
        val d = f.width * BACK * if (a.rtl) 1 else -1
        return clamp(InkRect(f.left + d, f.top, f.right + d, f.bottom), a)
    }

    fun moved(f: InkRect, dx: Float, dy: Float, a: Area): InkRect = clamp(InkRect(f.left + dx, f.top + dy, f.right + dx, f.bottom + dy), a)

    /** The frame [w] wide, its height following, about the place where the writing is; it begins where it began. */
    fun resized(f: InkRect, w: Float, a: Area): InkRect {
        val h = f.height * w / f.width
        val line = f.top + f.height * BASELINE
        val left = if (a.rtl) f.right - w else f.left
        val top = line - h * BASELINE
        return clamp(InkRect(left, top, left + w, top + h), a)
    }
}
