package app.wanki.input

import app.wanki.ink.InkPoint
import app.wanki.ink.InkStroke
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InkLayerFeedTest {
    private fun stroke(x: Float) = InkStroke(listOf(InkPoint(x, 0f, 0), InkPoint(x, 10f, 10)))

    @Test
    fun everyNewStepIsReportedOnceAndUndoIsNot() {
        val layer = InkLayer(listOf(stroke(0f)))
        var edits = 0
        val written = ArrayList<InkStroke>()
        layer.onEdit = { edits++ }
        layer.onWritten = { written += it }
        val s = stroke(100f)
        layer.add(s)
        assertEquals(1, edits)
        assertEquals(listOf(s), written)
        layer.beginErase()
        layer.eraseAt(0f, 5f, 5f)
        layer.endErase()
        assertEquals(2, edits)
        layer.undo(); layer.redo()
        assertEquals(2, edits)
        assertEquals(1, written.size)
        // loading a page is no edit
        layer.adoptLoaded(InkLayer.prepare(listOf(stroke(5f))))
        assertEquals(2, edits)
    }

    @Test
    fun storedInkArrivesAsOneStepWithoutASelection() {
        val layer = InkLayer(listOf(stroke(0f)))
        val moved = listOf(stroke(50f), stroke(60f))
        layer.addStored(moved, emptyList())
        assertEquals(3, layer.strokes.size)
        assertFalse(layer.hasSelection)
        assertEquals(2, layer.removeByKeys(moved.map(layer::strokeKey)))
        layer.undo()
        assertTrue(layer.undo())
        assertEquals(1, layer.strokes.size)
        layer.addStored(emptyList(), emptyList())
        assertFalse(layer.canUndo)
    }
}
