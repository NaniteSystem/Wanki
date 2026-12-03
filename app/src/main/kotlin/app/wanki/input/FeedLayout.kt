package app.wanki.input

import app.wanki.ink.InkAffine
import app.wanki.ink.InkRect
import kotlin.math.abs

/** One page of the feed: its id and the size of its sheet in world units. */
data class FeedSheet(val id: String, val width: Float, val height: Float)

/** A point of a page: the page's place in the feed and the point in that page's world units. */
data class FeedPoint(val page: Int, val x: Float, val y: Float)

/**
 * Pages one under another («Лента») in feed units: the same size as a page's world units, x = 0 is the middle of every
 * sheet, the first sheet starts at y = 0 and [gap] separates the sheets. Doubles, so a page far down a long entry keeps
 * its precision.
 */
class FeedLayout(val sheets: List<FeedSheet>, val gap: Float) {
    private val tops = DoubleArray(sheets.size)
    private val places = HashMap<String, Int>()

    /** From the first sheet's top to the last one's bottom. */
    val height: Double

    /** The widest sheet. */
    val width: Float = sheets.maxOfOrNull { it.width } ?: 0f

    init {
        var y = 0.0
        sheets.forEachIndexed { i, s ->
            tops[i] = y
            places[s.id] = i
            y += s.height + gap
        }
        height = if (sheets.isEmpty()) 0.0 else y - gap
    }

    val size: Int get() = sheets.size

    /** The place of page [id], -1 when it is not in the feed. */
    fun indexOf(id: String): Int = places[id] ?: -1

    fun top(i: Int): Double = tops[i]
    fun bottom(i: Int): Double = tops[i] + sheets[i].height
    fun left(i: Int): Double = -sheets[i].width / 2.0

    /** The page whose sheet (with half the gap around it) holds [y]; the first or last one outside the feed, -1 in an empty feed. */
    fun nearest(y: Double): Int {
        if (sheets.isEmpty()) return -1
        var lo = 0
        var hi = sheets.lastIndex
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (bottom(mid) + gap / 2 < y) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /** The page whose sheet holds ([x], [y]) with [slack] units around it (never past half the gap above and below); null beside the sheets. */
    fun pageAt(x: Double, y: Double, slack: Float): Int? {
        val i = nearest(y).takeIf { it >= 0 } ?: return null
        val v = minOf(slack, gap / 2)
        if (y < top(i) - v || y > bottom(i) + v) return null
        return i.takeIf { abs(x) <= sheets[i].width / 2 + slack }
    }

    /** The pages whose sheets show in [top]..[bottom] (one that only touches it does not); the nearest one when only a gap (or nothing) is in it. */
    fun visible(top: Double, bottom: Double): IntRange {
        if (sheets.isEmpty()) return IntRange.EMPTY
        val first = nearest(top).let { if (bottom(it) < top + TOUCH && it < sheets.lastIndex) it + 1 else it }
        val last = nearest(bottom).let { if (top(it) > bottom - TOUCH && it > 0) it - 1 else it }
        return if (last < first) nearest((top + bottom) / 2).let { it..it } else first..last
    }

    /** The page the view [top]..[bottom] shows most of; of equally shown ones the closest to the middle. -1 in an empty feed. */
    fun current(top: Double, bottom: Double): Int {
        val mid = (top + bottom) / 2
        var best = -1
        var bestShown = 0.0
        var bestAway = 0.0
        for (i in visible(top, bottom)) {
            val shown = (minOf(bottom(i), bottom) - maxOf(top(i), top)).coerceAtLeast(0.0)
            val away = abs((top(i) + bottom(i)) / 2 - mid)
            if (best < 0 || shown > bestShown + 1 || (shown > bestShown - 1 && away < bestAway)) {
                best = i; bestShown = shown; bestAway = away
            }
        }
        return best
    }

    private companion object {
        /** A sheet showing less than this (units) is not on screen: the page above one that was jumped to ends exactly at the screen's top. */
        const val TOUCH = 0.5
    }
}

/** Pan and zoom of the feed: screen = feed × [scale] + ([x], [y]). */
data class FeedView(val scale: Float, val x: Double, val y: Double) {
    fun feedX(screenX: Float): Double = (screenX - x) / scale
    fun feedY(screenY: Float): Double = (screenY - y) / scale

    /** Where page [i]'s own origin (the sheet's top-left corner) is on screen. */
    fun pageX(layout: FeedLayout, i: Int): Float = (x + layout.left(i) * scale).toFloat()
    fun pageY(layout: FeedLayout, i: Int): Float = (y + layout.top(i) * scale).toFloat()

    /** A screen point in the world units of page [i]. */
    fun toPage(layout: FeedLayout, i: Int, screenX: Float, screenY: Float): FeedPoint =
        FeedPoint(i, (feedX(screenX) - layout.left(i)).toFloat(), (feedY(screenY) - layout.top(i)).toFloat())

    /** The page under a screen point and the point in its units; null beside the sheets. */
    fun pageAt(layout: FeedLayout, screenX: Float, screenY: Float, slack: Float = 0f): FeedPoint? =
        layout.pageAt(feedX(screenX), feedY(screenY), slack)?.let { toPage(layout, it, screenX, screenY) }

    /** A page's point on screen (x, y). */
    fun toScreen(layout: FeedLayout, p: FeedPoint): Pair<Float, Float> =
        ((layout.left(p.page) + p.x) * scale + x).toFloat() to ((layout.top(p.page) + p.y) * scale + y).toFloat()

    /** Zoomed to [newScale] with the feed point under ([fx], [fy]) kept in place. */
    fun zoomed(newScale: Float, fx: Float, fy: Float): FeedView {
        val k = newScale.toDouble() / scale
        return FeedView(newScale, fx - (fx - x) * k, fy - (fy - y) * k)
    }
}

/** Where the feed may be scrolled to on a screen of some size. */
object FeedLimits {
    /** The last page may be scrolled up until this much of the screen's height is left above its end, so its bottom is comfortable to write on. */
    private const val END = 0.75f

    /** The offset of the feed scrolled to its start: a gap above the first page. */
    fun maxY(layout: FeedLayout, scale: Float): Double = layout.gap.toDouble() * scale

    /** The offset of the feed scrolled to its end. */
    fun minY(layout: FeedLayout, scale: Float, screenH: Float): Double =
        minOf(maxY(layout, scale), screenH * END - layout.height * scale)

    /** [v] with the sheets kept on screen: centred while they fit its width, never past their edges otherwise. */
    fun clamp(v: FeedView, layout: FeedLayout, screenW: Float, screenH: Float): FeedView {
        val half = layout.width / 2.0 * v.scale
        val x = if (half * 2 <= screenW) screenW / 2.0 else v.x.coerceIn(screenW - half, half)
        return FeedView(v.scale, x, v.y.coerceIn(minY(layout, v.scale, screenH), maxY(layout, v.scale)))
    }

    /** How far the feed is scrolled: 0 at its start, 1 at its end. */
    fun fraction(v: FeedView, layout: FeedLayout, screenH: Float): Float {
        val max = maxY(layout, v.scale)
        val range = max - minY(layout, v.scale, screenH)
        return if (range <= 0) 0f else ((max - v.y) / range).toFloat().coerceIn(0f, 1f)
    }

    /** The offset at [fraction] ([fraction] reversed). */
    fun yAt(fraction: Float, layout: FeedLayout, scale: Float, screenH: Float): Double {
        val max = maxY(layout, scale)
        return max - (max - minY(layout, scale, screenH)) * fraction.coerceIn(0f, 1f)
    }

    /** What a finger's move by [dy] does near the end of the feed: how much scrolls, and the pull past the end afterwards. */
    data class Pull(val scroll: Float, val over: Float)

    /**
     * A move by [dy] px with [over] px already pulled past the end and [room] px left to scroll up: what does not fit
     * into the room becomes pull, and a move back down releases the pull before it scrolls.
     */
    fun pull(over: Float, room: Float, dy: Float): Pull {
        if (dy >= 0) {
            val back = minOf(over, dy)
            return Pull(dy - back, over - back)
        }
        val scroll = minOf(-dy, room.coerceAtLeast(0f))
        return Pull(0f - scroll, over + (-dy - scroll))
    }
}

/** Geometry of the quick-scroll thumb on a track of [length] px with a thumb of [thumb] px. */
object FeedScrub {
    fun thumbTop(fraction: Float, length: Float, thumb: Float): Float = (length - thumb).coerceAtLeast(0f) * fraction.coerceIn(0f, 1f)

    /** The fraction for a thumb whose top is at [top]. */
    fun fraction(top: Float, length: Float, thumb: Float): Float =
        if (length <= thumb) 0f else (top / (length - thumb)).coerceIn(0f, 1f)
}

/** Keeps a moved lasso selection on its page. */
object FeedSelection {
    /** The move [m] of a selection with bounds [b] shortened so that the selection's centre stays inside [sheet]. */
    fun limit(m: InkAffine, b: InkRect, sheet: InkRect): InkAffine {
        val (x, y) = m.apply(b.centerX, b.centerY)
        val dx = x.coerceIn(sheet.left, sheet.right) - x
        val dy = y.coerceIn(sheet.top, sheet.bottom) - y
        return if (dx == 0f && dy == 0f) m else m.then(InkAffine.translate(dx, dy))
    }
}
