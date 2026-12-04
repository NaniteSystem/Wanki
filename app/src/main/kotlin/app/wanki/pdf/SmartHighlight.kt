package app.wanki.pdf

import app.wanki.ink.BrushKind
import app.wanki.ink.InkPoint
import app.wanki.ink.InkRect
import app.wanki.ink.InkStroke

/**
 * The «умный» highlighter of a PDF page: a highlighter stroke drawn over lines of the text layer becomes straight bars on
 * those lines, as high as the line, from where the pen came onto the first line to where it left the last one. Pure.
 */
object SmartHighlight {
    /** A bar on [line] from [x0] to [x1] (world units). */
    data class Bar(val line: InkRect, val x0: Float, val x1: Float)

    /** At least this share of the stroke's points must lie on lines of text, or the stroke stays as it was drawn. */
    const val ON_TEXT = 0.6f

    /** How far around a line (a share of its height) a point still counts as on it. */
    private const val SLACK = 0.35f

    /**
     * The bars [points] make on [lines], or null when the stroke is not over text: fewer than [ON_TEXT] of its points on a
     * line. Lines between the first and the last touched one that lie under the stroke's span across are covered whole
     * (a stroke that goes down over a paragraph).
     */
    fun bars(points: List<InkPoint>, lines: List<InkRect>): List<Bar>? {
        if (points.size < 2 || lines.isEmpty()) return null
        val order = lines.sortedWith(compareBy({ it.top }, { it.left }))
        val hits = IntArray(points.size) { -1 }
        var on = 0
        points.forEachIndexed { i, p ->
            val j = lineAt(order, p.x, p.y)
            if (j >= 0) { hits[i] = j; on++ }
        }
        if (on < points.size * ON_TEXT) return null
        val touched = hits.filter { it >= 0 }
        val first = touched.first()
        val last = touched.last()
        if (first == last) {
            val l = order[first]
            // points level with the line count even past its ends: a stroke begun in the margin covers the line from its start
            val slack = l.height * SLACK
            val xs = points.filter { it.y >= l.top - slack && it.y <= l.bottom + slack }.map { it.x }
            val x0 = xs.min().coerceIn(l.left, l.right)
            val x1 = xs.max().coerceIn(l.left, l.right)
            return if (x1 - x0 < 1f) null else listOf(Bar(l, x0, x1))
        }
        val (lo, hi) = if (first < last) first to last else last to first
        val seen = touched.toSet()
        val spanL = points.minOf { it.x }
        val spanR = points.maxOf { it.x }
        val bars = ArrayList<Bar>()
        for (j in lo..hi) {
            val l = order[j]
            if (j !in seen && (l.right < spanL || l.left > spanR)) continue
            // the pen came onto the first line (top one when going down) at its first point there and left the last at its last point
            val start = if (j == lo) entryX(points, hits, j, fromStart = first == lo) else l.left
            val end = if (j == hi) entryX(points, hits, j, fromStart = first == hi) else l.right
            val x0 = if (j == lo) start.coerceIn(l.left, l.right) else l.left
            val x1 = if (j == hi) end.coerceIn(l.left, l.right) else l.right
            if (x1 - x0 >= 1f) bars += Bar(l, x0, x1)
        }
        return bars.takeIf { it.isNotEmpty() }
    }

    /** The x where the stroke is first (or last) on line [j]. */
    private fun entryX(points: List<InkPoint>, hits: IntArray, j: Int, fromStart: Boolean): Float {
        val idx = if (fromStart) hits.indexOfFirst { it == j } else hits.indexOfLast { it == j }
        return points[idx].x
    }

    /** The index of the line at [x], [y] (the nearest middle when two are close), or -1. */
    private fun lineAt(lines: List<InkRect>, x: Float, y: Float): Int {
        var best = -1
        var bestD = Float.MAX_VALUE
        lines.forEachIndexed { i, l ->
            val slack = l.height * SLACK
            if (x < l.left - slack || x > l.right + slack || y < l.top - slack || y > l.bottom + slack) return@forEachIndexed
            val d = kotlin.math.abs(y - (l.top + l.bottom) / 2)
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    /**
     * [stroke] as bars on [lines] when it is a highlighter stroke over text; otherwise null (keep it). Each bar is a
     * straight stroke along the line's middle, its width the line's height.
     */
    fun snap(stroke: InkStroke, lines: List<InkRect>): List<InkStroke>? {
        if (stroke.brush.kind != BrushKind.HIGHLIGHTER || stroke.shape != null) return null
        val bars = bars(stroke.points, lines) ?: return null
        val t0 = stroke.points.first()
        val t1 = stroke.points.last()
        return bars.map { b ->
            val y = (b.line.top + b.line.bottom) / 2
            val size = (b.line.height * 1.1f).coerceAtLeast(4f)
            InkStroke(
                listOf(t0.copy(x = b.x0, y = y), t1.copy(x = b.x1, y = y)),
                stroke.tool, stroke.brush.copy(size = size),
            )
        }
    }
}
