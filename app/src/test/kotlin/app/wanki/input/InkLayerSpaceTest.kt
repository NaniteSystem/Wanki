package app.wanki.input

import app.wanki.data.PageObjectKind
import app.wanki.ink.InkAffine
import app.wanki.ink.InkPoint
import app.wanki.ink.InkStroke
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** «Вставить место», the scratch-out, the order of things and the hooks of undo. */
class InkLayerSpaceTest {
    private fun line(y: Float, x: Float = 100f) = InkStroke(listOf(InkPoint(x, y, 0), InkPoint(x + 100f, y + 20f, 8)))
    private fun obj(id: String, y: Float, kind: PageObjectKind = PageObjectKind.IMAGE, z: Int = 0) =
        PageObject(id, kind, 300f, y, 50f, 40f, 0f, z, "", 0, 0f, null)

    private val above = line(100f)
    private val below = line(300f)
    private val low = line(1300f)
    private fun page() = InkLayer(listOf(above, below, low)).apply {
        resetObjects(listOf(obj("up", 90f), obj("down", 310f), obj("tape", 700f, PageObjectKind.MASK)))
    }

    private fun InkLayer.drag(y: Float, dy: Float, bottom: Float? = null, end: Float? = null): InkLayer.Spaced? {
        beginSpace(y, 0f, 1000f, 0f, bottom)
        moveSpace(dy)
        return endSpace(end)
    }

    private fun InkLayer.tops() = strokes.map { it.bounds()!!.top }
    private fun InkLayer.places() = objects.sortedBy { it.id }.map { it.id to it.y }

    @Test
    fun everythingBelowTheLineMoves() {
        val layer = page()
        val v = layer.version
        assertNotNull(layer.drag(200f, 60f))
        assertEquals(listOf(100f, 360f, 1360f), layer.tops())
        assertEquals(listOf("down" to 370f, "tape" to 760f, "up" to 90f), layer.places())
        assertEquals(v + 1, layer.version)
        assertNull(layer.space)
        assertTrue(layer.lifted.isEmpty())
        assertTrue(layer.undo())
        assertEquals(listOf(above, below, low), layer.strokes.toList())
        assertEquals(listOf("down" to 310f, "tape" to 700f, "up" to 90f), layer.places())
        assertTrue(layer.redo())
        assertEquals(listOf(100f, 360f, 1360f), layer.tops())
        assertEquals(listOf("down" to 370f, "tape" to 760f, "up" to 90f), layer.places())
    }

    @Test
    fun placeIsTakenAwayDownToTheWritingAbove() {
        val layer = page()
        layer.drag(200f, -500f)
        // the picture above ends at 130, the one below begins at 310; the writing above ends at 120
        assertEquals(listOf(100f, 120f, 1120f), layer.tops())
        assertEquals(listOf("down" to 130f, "tape" to 520f, "up" to 90f), layer.places())
    }

    @Test
    fun whileItIsDraggedNothingIsChanged() {
        val layer = page()
        val v = layer.version
        layer.beginSpace(200f, 0f, 1000f, 0f, null)
        layer.moveSpace(40f)
        assertEquals(listOf(below, low), layer.lifted)
        assertEquals(InkAffine.translate(0f, 40f), layer.liveTransform)
        assertTrue(layer.isTransforming("down"))
        assertFalse(layer.isTransforming("up"))
        assertEquals(listOf(above, below, low), layer.strokes.toList())
        assertFalse(layer.undo(), "a gesture is open")
        layer.cancelTransform()
        assertNull(layer.space)
        assertEquals(v, layer.version)
        assertFalse(layer.canUndo)
    }

    @Test
    fun aLineNotDraggedWaits() {
        val layer = page()
        assertNull(layer.drag(200f, 0f))
        assertEquals(200f, layer.space?.y)
        assertFalse(layer.canUndo)
        // nothing below it: only the line
        assertNull(InkLayer(listOf(above)).drag(200f, 50f))
    }

    @Test
    fun aPageWithoutANextOneIsFilledToItsEnd() {
        val layer = page()
        layer.drag(200f, 500f, bottom = 1414f)
        assertEquals(listOf(100f, 394f, 1394f), layer.tops())
    }

    @Test
    fun whatDoesNotFitLeavesInTheSameStep() {
        val layer = page()
        val done = layer.drag(200f, 200f, end = 1414f)!!
        assertTrue(done.overflows)
        assertEquals(listOf(1500f), done.strokes.map { it.bounds()!!.top })
        assertTrue(done.objects.isEmpty())
        assertEquals(listOf(100f, 500f), layer.tops())
        assertEquals(1, done.moved.size)
        assertSame(below, done.moved.single().first)
        assertSame(layer.strokes[1], done.moved.single().second)
        layer.undo()
        assertEquals(listOf(above, below, low), layer.strokes.toList())

        val all = layer.drag(200f, 1200f, end = 1414f)!!
        assertEquals(listOf(1500f, 2500f), all.strokes.map { it.bounds()!!.top })
        assertEquals(setOf("down", "tape"), all.objects.map { it.id }.toSet())
        assertEquals(listOf("up" to 90f), layer.places())
        layer.undo()
        assertEquals(3, layer.objects.size)
    }

    @Test
    fun whatCameFromThePageBeforeTakesItsPlace() {
        val layer = page()
        var told = 0
        layer.onEdit = { told++ }
        val came = line(60f)
        layer.placeStored(listOf(came), listOf(obj("new", 60f, z = 9)), 112f, silent = true)
        assertEquals(0, told)
        assertEquals(listOf(212f, 412f, 1412f, 60f), layer.tops())
        assertEquals(listOf("down" to 422f, "new" to 60f, "tape" to 812f, "up" to 202f), layer.places())
        layer.undo()
        assertEquals(listOf(above, below, low), layer.strokes.toList())
        assertEquals(3, layer.objects.size)
    }

    @Test
    fun aHookedStepIsUndoneByItsHookOnce() {
        val layer = page()
        layer.add(line(500f))
        val step = layer.undoTop!!
        var ran = 0
        layer.hookUndo(step) { ran++ }
        assertTrue(layer.undo())
        assertEquals(1, ran)
        assertEquals(4, layer.strokes.size)
        assertTrue(layer.undo())
        assertEquals(1, ran)
        assertEquals(3, layer.strokes.size)
        assertTrue(layer.canRedo)
        layer.forgetRedo()
        assertFalse(layer.redo())
    }

    // --- the scratch-out

    private fun zigzag(x0: Float, x1: Float, y0: Float, y1: Float): InkStroke {
        val pts = ArrayList<InkPoint>()
        for (p in 0 until 6) for (k in 0..10) {
            val f = k / 10f
            pts += InkPoint(if (p % 2 == 0) x0 + (x1 - x0) * f else x1 - (x1 - x0) * f, y0 + (y1 - y0) * p / 6 + 2 * sin(f * PI).toFloat(), pts.size * 8L)
        }
        return InkStroke(pts)
    }

    @Test
    fun theScratchOutIsNotStoredAndUndoBringsTheInkBack() {
        val layer = page()
        assertEquals(1, layer.scratchOut(zigzag(90f, 210f, 295f, 330f)))
        assertEquals(listOf(above, low), layer.strokes.toList())
        assertTrue(layer.undo())
        assertEquals(listOf(above, below, low), layer.strokes.toList())
        // over nothing
        assertEquals(0, layer.scratchOut(zigzag(600f, 720f, 600f, 640f)))
        assertFalse(layer.canUndo)
    }

    // --- to the front, to the back

    @Test
    fun toTheFrontAndToTheBack() {
        val layer = page()
        layer.selection.add(above)
        layer.restack(front = true)
        assertEquals(listOf(below, low, above), layer.strokes.toList())
        assertEquals(listOf(above), layer.selection.toList())
        layer.restack(front = false)
        assertEquals(listOf(above, below, low), layer.strokes.toList())
        val v = layer.version
        layer.restack(front = false)
        assertEquals(v, layer.version, "already there")
        layer.undo()
        layer.undo()
        assertEquals(listOf(above, below, low), layer.strokes.toList())
        assertFalse(layer.canUndo)
    }

    @Test
    fun objectsAreRestackedAmongThemselves() {
        val layer = InkLayer()
        layer.resetObjects(listOf(obj("a", 0f, z = 0), obj("b", 0f, z = 1), obj("c", 0f, z = 2)))
        layer.selectedObjects.addAll(listOf("a", "b"))
        layer.restack(front = true)
        assertEquals(listOf("c", "a", "b"), layer.objects.map { it.id })
        layer.restack(front = false)
        assertEquals(listOf("a", "b", "c"), layer.objects.map { it.id })
        val v = layer.version
        layer.restack(front = false)
        assertEquals(v, layer.version)
        layer.undo()
        assertEquals(listOf("c", "a", "b"), layer.objects.map { it.id })
    }
}
