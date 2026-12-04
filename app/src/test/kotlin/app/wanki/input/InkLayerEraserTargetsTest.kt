package app.wanki.input

import androidx.compose.ui.geometry.Offset
import app.wanki.data.PageObjectKind
import app.wanki.ink.BrushKind
import app.wanki.ink.InkBrush
import app.wanki.ink.InkPoint
import app.wanki.ink.InkStroke
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the eraser takes, circling, «Очистить страницу». */
class InkLayerEraserTargetsTest {
    private fun stroke(x: Float, kind: BrushKind = BrushKind.PEN) =
        InkStroke(listOf(InkPoint(x, 0f, 0), InkPoint(x, 10f, 10)), brush = InkBrush(kind))

    private val pen = stroke(0f)
    private val mark = stroke(3f, BrushKind.HIGHLIGHTER)
    private val far = stroke(500f)

    private fun obj(id: String, kind: PageObjectKind, x: Float = 0f, rotation: Float = 0f) =
        PageObject(id, kind, x, 0f, 40f, 20f, rotation, 0, if (kind == PageObjectKind.TEXT) "t" else "", 0, 20f, null)

    private fun layer() = InkLayer(listOf(pen, mark, far)).apply {
        resetObjects(listOf(obj("text", PageObjectKind.TEXT), obj("tape", PageObjectKind.MASK), obj("picture", PageObjectKind.IMAGE)))
    }

    private val around = listOf(Offset(-50f, -50f), Offset(60f, -50f), Offset(60f, 60f), Offset(-50f, 60f))
    private val ids get() = { l: InkLayer -> l.objects.map { it.id }.toSet() }

    @Test fun onlyHighlighters() {
        val l = layer()
        assertTrue(l.eraseAlong(0f, 5f, 4f, 5f, 4f, EraserMode.WHOLE, EraserTarget.HIGHLIGHTER::takes))
        assertEquals(listOf(pen, far), l.strokes.toList())
        l.undo()
        assertEquals(listOf(pen, mark, far), l.strokes.toList())
        assertFalse(l.eraseAlong(500f, 5f, 500f, 5f, 4f, EraserMode.PARTIAL, EraserTarget.HIGHLIGHTER::takes))
    }

    @Test fun aDragOverTapeIsOneStep() {
        val l = layer()
        l.resetObjects(listOf(obj("a", PageObjectKind.MASK), obj("b", PageObjectKind.MASK, 100f), obj("picture", PageObjectKind.IMAGE)))
        val v = l.version
        l.beginErase()
        assertTrue(l.eraseObjectsAlong(-30f, 10f, -5f, 10f, 8f, EraserTarget.TAPE::takes))
        assertTrue(l.eraseObjectsAlong(50f, 10f, 120f, 10f, 8f, EraserTarget.TAPE::takes))
        assertFalse(l.eraseObjectsAlong(0f, 10f, 120f, 10f, 8f, EraserTarget.TAPE::takes))
        assertEquals(v, l.version)
        assertTrue(l.endErase())
        assertEquals(v + 1, l.version)
        assertEquals(setOf("picture"), ids(l))
        assertEquals(3, l.strokes.size)
        l.undo()
        assertEquals(setOf("a", "b", "picture"), ids(l))
        assertFalse(l.canUndo)
        l.redo()
        assertEquals(setOf("picture"), ids(l))
    }

    @Test fun aCancelledDragPutsTapeBack() {
        val l = layer()
        l.beginErase()
        l.eraseObjectsAlong(10f, 10f, 10f, 10f, 8f, EraserTarget.TAPE::takes)
        assertFalse("tape" in ids(l))
        val v = l.version
        l.cancelErase()
        assertTrue("tape" in ids(l))
        assertFalse(l.canUndo)
        assertTrue(l.version > v, "a save in between is made good")
        // the next drag knows nothing of it
        l.beginErase()
        assertFalse(l.endErase())
    }

    @Test fun inkAndTapeInOneStep() {
        // a delete from elsewhere during the drag splits it, and nothing is lost
        val l = layer()
        l.beginErase()
        l.eraseObjectsAlong(10f, 10f, 10f, 10f, 8f, EraserTarget.TAPE::takes)
        l.add(stroke(900f))
        l.endErase()
        l.undo()
        l.undo()
        assertTrue("tape" in ids(l))
        assertEquals(listOf(pen, mark, far), l.strokes.toList())
    }

    @Test fun anObjectIsReachedAtItsTurnedEdge() {
        val o = obj("o", PageObjectKind.IMAGE, rotation = 90f) // now 20 wide and 40 high about (20, 10)
        assertTrue(o.reachedBy(20f, 32f, 20f, 32f, 4f))
        assertFalse(o.reachedBy(36f, 10f, 36f, 10f, 4f))
        assertTrue(o.reachedBy(-100f, 10f, 100f, 10f, 1f))
        assertFalse(o.reachedBy(-100f, 80f, 100f, 80f, 1f))
    }

    @Test fun circledAndErased() {
        val l = layer()
        assertTrue(l.eraseInside(around, EraserTarget.INK))
        assertEquals(listOf(far), l.strokes.toList())
        assertEquals(setOf("text", "tape", "picture"), ids(l))
        assertTrue(l.eraseInside(around, EraserTarget.PICTURES))
        assertEquals(setOf("text", "tape"), ids(l))
        assertFalse(l.eraseInside(around, EraserTarget.PICTURES))
        assertFalse(l.eraseInside(around.take(2), EraserTarget.INK))
        l.undo()
        l.undo()
        assertEquals(listOf(pen, mark, far), l.strokes.toList())
        assertEquals(setOf("text", "tape", "picture"), ids(l))
        assertTrue(l.eraseInside(around, EraserTarget.HIGHLIGHTER))
        assertEquals(listOf(pen, far), l.strokes.toList())
    }

    @Test fun clearPageAndBack() {
        for (n in listOf(0, 200)) { // few strokes, and many
            val l = layer()
            repeat(n) { l.add(stroke(1000f + it)) }
            val all = l.strokes.toList()
            l.selection.add(pen)
            assertTrue(l.clearPage())
            assertTrue(l.strokes.isEmpty() && l.objects.isEmpty() && !l.hasSelection)
            assertFalse(l.clearPage())
            l.undo()
            assertEquals(all, l.strokes.toList())
            assertEquals(setOf("text", "tape", "picture"), ids(l))
            l.redo()
            assertTrue(l.strokes.isEmpty() && l.objects.isEmpty())
        }
    }

    @Test fun clearOnlyWhatIsTaken() {
        val l = layer()
        assertTrue(l.clearPage(EraserTarget.TAPE))
        assertEquals(setOf("text", "picture"), ids(l))
        assertEquals(3, l.strokes.size)
        assertTrue(l.clearPage(EraserTarget.HIGHLIGHTER))
        assertEquals(listOf(pen, far), l.strokes.toList())
    }

    @Test fun aWidePencilPaintsWide() {
        val l = InkLayer(listOf(stroke(0f, BrushKind.PENCIL)))
        val s = l.strokes[0]
        assertTrue(l.paintedArea(s)!!.right >= s.brush.size * 1.5f)
        assertEquals(4f, l.paintedArea(pen)!!.right) // as before
    }
}
