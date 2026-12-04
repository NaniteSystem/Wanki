package app.wanki.input

import androidx.compose.ui.geometry.Offset
import app.wanki.data.PageObjectKind
import app.wanki.ink.InkPoint
import app.wanki.ink.InkStroke
import app.wanki.ink.ShapeKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LassoCodecTest {
    private fun stroke(x: Float, shape: ShapeKind? = null) = InkStroke(listOf(InkPoint(x, 10f, 0), InkPoint(x + 10f, 20f, 8)), shape = shape)
    private fun obj(id: String, kind: PageObjectKind, x: Float) = PageObject(id, kind, x, 10f, 20f, 10f, 0f, 0, "t", 0, 20f, null)

    @Test
    fun roundTrip() {
        assertEquals("FREE", LassoSettings().encode())
        for (l in listOf(LassoSettings(), LassoSettings(LassoMode.RECT), LassoSettings(LassoMode.RECT, setOf(LassoTarget.TEXT, LassoTarget.TAPE)))) {
            assertEquals(l, LassoSettings.decode(l.encode()))
        }
        assertEquals(LassoSettings(), LassoSettings.decode(null))
        assertEquals(LassoSettings(), LassoSettings.decode("CIRCLE:NOTHING"))
        assertEquals(LassoSettings(targets = setOf(LassoTarget.SHAPES)), LassoSettings.decode("FREE:SHAPES,LATER"))
    }

    @Test
    fun theLastTargetStays() {
        var l = LassoSettings()
        for (t in LassoTarget.entries) l = l.with(t, false)
        assertEquals(setOf(LassoTarget.TAPE), l.targets)
        assertEquals(setOf(LassoTarget.TAPE, LassoTarget.TEXT), l.with(LassoTarget.TEXT, true).targets)
    }

    @Test
    fun takesOnlyWhatIsChosen() {
        val written = stroke(10f)
        val drawn = stroke(40f, ShapeKind.CIRCLE)
        val layer = InkLayer(listOf(written, drawn))
        layer.resetObjects(listOf(obj("t", PageObjectKind.TEXT, 70f), obj("p", PageObjectKind.IMAGE, 100f), obj("m", PageObjectKind.MASK, 130f)))
        val all = listOf(Offset(0f, 0f), Offset(500f, 0f), Offset(500f, 100f), Offset(0f, 100f))
        fun select(vararg t: LassoTarget) = layer.selectInside(all, LassoSettings(LassoMode.RECT, t.toSet()))
        select(LassoTarget.WRITING)
        assertEquals(listOf(written), layer.selection.toList())
        assertTrue(layer.selectedObjects.isEmpty())
        select(LassoTarget.SHAPES, LassoTarget.TAPE)
        assertEquals(listOf(drawn), layer.selection.toList())
        assertEquals(listOf("m"), layer.selectedObjects.toList())
        select(LassoTarget.PICTURES)
        assertEquals(listOf("p"), layer.selectedObjects.toList())
        assertTrue(layer.selection.isEmpty())
        select(LassoTarget.TEXT)
        assertEquals(listOf("t"), layer.selectedObjects.toList())
        layer.selectInside(all)
        assertEquals(2, layer.selection.size)
        assertEquals(3, layer.selectedObjects.size)
    }

    @Test
    fun aCircledAreaGoesWithTheSelection() {
        val layer = InkLayer()
        layer.circled = app.wanki.ink.InkRect(0f, 0f, 10f, 10f)
        layer.clearSelection()
        assertEquals(null, layer.circled)
        assertFalse(layer.hasSelection)
    }
}
