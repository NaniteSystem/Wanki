package app.wanki.ink

import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PaintOrderTest {
    private fun s(kind: BrushKind, x: Float) = InkStroke(listOf(InkPoint(x, 0f, 0)), InkTool.STYLUS, InkBrush(kind))

    @Test fun highlightersGoUnder() {
        val list = listOf(s(BrushKind.PEN, 1f), s(BrushKind.HIGHLIGHTER, 2f), s(BrushKind.MARKER, 3f), s(BrushKind.HIGHLIGHTER, 4f))
        assertEquals(listOf(2f, 4f, 1f, 3f), PaintOrder.of(list).map { it.points[0].x })
    }

    @Test fun anOrderedListIsItself() {
        for (list in listOf(emptyList(), listOf(s(BrushKind.PEN, 1f), s(BrushKind.BRUSH, 2f)), listOf(s(BrushKind.HIGHLIGHTER, 1f), s(BrushKind.PEN, 2f)))) {
            assertSame(list, PaintOrder.of(list))
        }
    }

    @Test fun aLyingPencilIsPaler() {
        assertEquals(1f, PencilShade.opacity(Float.NaN))
        assertEquals(1f, PencilShade.opacity(0.2f))
        assertTrue(PencilShade.opacity(0.8f) < 1f)
        assertEquals(0.45f, PencilShade.opacity((PI / 2).toFloat()), 1e-4f)
        assertEquals(0x80112233.toInt(), PencilShade.color(0x80112233.toInt(), 0f))
        assertTrue(PencilShade.color(0xFF112233.toInt(), 1.2f) ushr 24 in 110..120)
    }
}
