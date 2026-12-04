package app.wanki.pdf

import app.wanki.ink.BrushKind
import app.wanki.ink.InkBrush
import app.wanki.ink.InkPoint
import app.wanki.ink.InkRect
import app.wanki.ink.InkStroke
import app.wanki.ink.ShapeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The smart highlighter on synthetic text layers: three lines 30 high with gaps of 20. */
class SmartHighlightTest {
    private val l0 = InkRect(100f, 100f, 700f, 130f)
    private val l1 = InkRect(100f, 150f, 700f, 180f)
    private val l2 = InkRect(100f, 200f, 500f, 230f)
    private val lines = listOf(l2, l0, l1) // in any order

    private fun path(vararg xy: Pair<Float, Float>, steps: Int = 10): List<InkPoint> {
        val out = ArrayList<InkPoint>()
        var t = 0L
        for (i in 0 until xy.size - 1) {
            val (x0, y0) = xy[i]
            val (x1, y1) = xy[i + 1]
            for (k in 0 until steps) out += InkPoint(x0 + (x1 - x0) * k / steps, y0 + (y1 - y0) * k / steps, t++)
        }
        out += InkPoint(xy.last().first, xy.last().second, t)
        return out
    }

    @Test
    fun aStrokeAlongOneLineBecomesOneBarFromWhereItStartedToWhereItEnded() {
        val bars = SmartHighlight.bars(path(200f to 112f, 400f to 120f, 600f to 116f), lines)!!
        assertEquals(listOf(SmartHighlight.Bar(l0, 200f, 600f)), bars)
    }

    @Test
    fun aBackwardStrokeGivesTheSameBar() {
        val bars = SmartHighlight.bars(path(600f to 116f, 200f to 114f), lines)!!
        assertEquals(listOf(SmartHighlight.Bar(l0, 200f, 600f)), bars)
    }

    @Test
    fun aStrokePastTheEndsOfTheLineStopsAtThem() {
        val bars = SmartHighlight.bars(path(80f to 115f, 400f to 115f, 705f to 115f), lines)!!
        assertEquals(listOf(SmartHighlight.Bar(l0, 100f, 700f)), bars)
    }

    @Test
    fun aStrokeDownOverAParagraphCoversTheLinesBetweenWhole() {
        val bars = SmartHighlight.bars(path(300f to 115f, 350f to 165f, 400f to 215f), lines)!!
        assertEquals(
            listOf(SmartHighlight.Bar(l0, 300f, 700f), SmartHighlight.Bar(l1, 100f, 700f), SmartHighlight.Bar(l2, 100f, 400f)),
            bars,
        )
    }

    @Test
    fun aStrokeUpOverTheLinesStartsOnTheTopLineWhereItEnded() {
        val bars = SmartHighlight.bars(path(400f to 165f, 250f to 115f), lines)!!
        assertEquals(listOf(SmartHighlight.Bar(l0, 250f, 700f), SmartHighlight.Bar(l1, 100f, 400f)), bars)
    }

    @Test
    fun aStrokeAwayFromTheTextStaysAsDrawn() {
        assertNull(SmartHighlight.bars(path(200f to 400f, 600f to 420f), lines))
        // mostly in the margin, only a little on a line
        assertNull(SmartHighlight.bars(path(720f to 50f, 720f to 300f, 650f to 115f), lines))
        assertNull(SmartHighlight.bars(path(200f to 115f, 300f to 115f), emptyList()))
    }

    @Test
    fun aLineOfTheOtherColumnOutsideTheStrokeIsLeftOut() {
        val left = InkRect(50f, 100f, 300f, 130f)
        val right = InkRect(350f, 100f, 600f, 130f)
        val left2 = InkRect(50f, 150f, 300f, 180f)
        val right2 = InkRect(350f, 150f, 600f, 180f)
        val bars = SmartHighlight.bars(path(100f to 115f, 150f to 165f), listOf(left, right, left2, right2))!!
        assertEquals(listOf(left, left2), bars.map { it.line })
    }

    @Test
    fun aHighlighterStrokeSnapsIntoStraightBarsAsHighAsTheLines() {
        val brush = InkBrush(kind = BrushKind.HIGHLIGHTER, color = 0x80FFEB3B.toInt(), size = 20f)
        val stroke = InkStroke(path(300f to 115f, 350f to 165f), brush = brush)
        val snapped = SmartHighlight.snap(stroke, lines)
        assertNotNull(snapped)
        assertEquals(2, snapped!!.size)
        val first = snapped[0]
        assertEquals(2, first.points.size)
        assertEquals(115f, first.points[0].y, 0.01f)
        assertEquals(300f, first.points[0].x, 0.01f)
        assertEquals(700f, first.points[1].x, 0.01f)
        assertEquals(33f, first.brush.size, 0.01f)
        assertEquals(brush.color, first.brush.color)
        assertEquals(BrushKind.HIGHLIGHTER, first.brush.kind)
    }

    @Test
    fun otherPensAndShapesAreNotSnapped() {
        val pen = InkStroke(path(200f to 115f, 600f to 115f))
        assertNull(SmartHighlight.snap(pen, lines))
        val shape = InkStroke(path(200f to 115f, 600f to 115f), brush = InkBrush(kind = BrushKind.HIGHLIGHTER), shape = ShapeKind.LINE)
        assertNull(SmartHighlight.snap(shape, lines))
    }
}
