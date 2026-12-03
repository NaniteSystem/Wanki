package app.wanki.input

import app.wanki.ink.BrushKind
import app.wanki.ink.InkBrush
import app.wanki.ink.LineStyle
import app.wanki.ink.Smoothing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PensTest {
    private val red = 0xFFD23C3C.toInt()
    private val blue = 0xFF1E5BD8.toInt()

    @Test fun everyPenKeepsItsColourAndWidth() {
        val pen = ToolSelection(color = blue, size = 2.5f)
        // a pen taken for the first time writes as the one before it
        val marker = pen.pick(ToolKind.MARKER)
        assertEquals(blue to 2.5f, marker.color to marker.size)
        val back = marker.copy(color = red, size = 7f).pick(ToolKind.PEN)
        assertEquals(blue to 2.5f, back.color to back.size)
        assertEquals(red to 7f, back.pick(ToolKind.MARKER).let { it.color to it.size })
        val brush = back.pick(ToolKind.PEN, BrushKind.BRUSH).withColor(red)
        assertEquals(blue, brush.pick(ToolKind.PEN, BrushKind.PEN).color)
        assertEquals(red, brush.pick(ToolKind.PEN, BrushKind.PEN).pick(ToolKind.PEN, BrushKind.BRUSH).color)
    }

    @Test fun aToolWithoutInkKeepsThePen() {
        val pen = ToolSelection(color = blue).pick(ToolKind.PEN, BrushKind.PENCIL).withColor(red)
        val eraser = pen.pick(ToolKind.ERASER)
        assertEquals(red, eraser.color)
        assertEquals(pen.brush(), eraser.pick(ToolKind.PEN).brush())
        assertEquals(blue, eraser.withColor(blue).color)
        assertEquals(ToolKind.PEN to BrushKind.PENCIL, eraser.withColor(blue).let { it.kind to it.pen })
    }

    @Test fun whatAPenIsSetToReachesItsBrush() {
        val t = ToolSelection(pen = BrushKind.BRUSH).with { it.copy(pressure = 0.8f, sharpness = 0.3f, style = LineStyle.DASHED, smoothing = Smoothing.STRONG) }
        assertEquals(InkBrush(BrushKind.BRUSH, ToolSelection.DEFAULT_INK, 4f, LineStyle.DASHED, 0.8f, 0.3f), t.brush())
        // a ballpoint feels nothing
        val b = t.pick(ToolKind.PEN, BrushKind.BALLPOINT).with { it.copy(pressure = 1f, sharpness = 1f, angle = 20) }.brush()
        assertEquals(InkBrush(BrushKind.BALLPOINT, ToolSelection.DEFAULT_INK, 4f), b)
        assertEquals(135, ToolSelection(pen = BrushKind.CALLIGRAPHY).brush().angle)
        assertEquals(90, ToolSelection(ToolKind.HIGHLIGHTER).with { it.copy(angle = 90) }.brush().angle)
    }

    @Test fun theUsualToolsDrawAsBefore() {
        assertEquals(InkBrush(), ToolSelection().brush())
        assertEquals(InkBrush(BrushKind.MARKER, red, 6.4f), ToolSelection(ToolKind.MARKER, red).brush())
        assertEquals(InkBrush(BrushKind.HIGHLIGHTER, 0x66D23C3C, 20f), ToolSelection(ToolKind.HIGHLIGHTER, red).brush())
    }

    @Test fun aHighlighterNeverCovers() {
        val t = ToolSelection(ToolKind.HIGHLIGHTER, red, highlighterOpacity = 1f)
        assertEquals(ToolSelection.HIGHLIGHT_MAX, t.opacity)
        assertEquals(153, t.brush().color ushr 24)
        assertEquals(ToolSelection.HIGHLIGHT_MAX, t.withOpacity(1f).highlighterOpacity)
    }

    @Test fun pensAreStored() {
        val t = ToolSelection(ToolKind.PEN, red, 2.3f, pen = BrushKind.CALLIGRAPHY)
            .with { it.copy(angle = 30, smoothing = Smoothing.WEAK, style = LineStyle.DOTTED, slots = listOf(red, blue, -1)) }
            .pick(ToolKind.HIGHLIGHTER).with { it.copy(angle = 90, pressure = 0.35f) }
        assertEquals(t, ToolSelection.decode(t.encode()))
        // as older versions read it, and wrote it
        assertEquals("PEN:$red:4.0:1.0:1.0:0.4", ToolSelection(color = red).encode())
    }

    @Test fun damagedPensAreAsUsual() {
        val base = "PEN:$red:4.0:1.0:1.0:0.4"
        assertEquals(ToolSelection(color = red), ToolSelection.decode("$base:MARKER:"))
        assertEquals(ToolSelection(color = red, pen = BrushKind.BRUSH), ToolSelection.decode("$base:BRUSH:FEATHER,1;PEN,1,2"))
        val odd = ToolSelection.decode("$base:BRUSH:BRUSH,x,-,7,x,NONE,999,WAVY,x+y").traits
        assertEquals(PenTraits.usual(BrushKind.BRUSH), odd)
    }

    @Test fun widthsGoInTenths() {
        assertEquals(2.4f, ToolSelection(size = 2.5f).withSize(2.5f - 0.1f).size)
        assertEquals(0.3f, PenSize.snap(0f))
        assertEquals(20f, PenSize.snap(99f))
        assertEquals(1.3f, PenSize.snap(1.2999f))
        var s = 1f
        repeat(10) { s = PenSize.snap(s + 0.1f) }
        assertEquals(2f, s)
    }

    @Test fun aTranslucentCodeSetsTheOpacity() {
        val t = ToolSelection().withArgb(0x80112233.toInt())
        assertEquals(0xFF112233.toInt(), t.color)
        assertEquals(0.5f, t.opacity, 0.01f)
        assertEquals(1f, ToolSelection().withArgb(red).opacity)
    }

    // --- favourites

    @Test fun aFavouriteIsTakenAsItWas() {
        val t = ToolSelection(ToolKind.PEN, red, 3.3f, penOpacity = 0.7f, pen = BrushKind.BRUSH).with { it.copy(sharpness = 0.9f, slots = listOf(1, 2, 3)) }
        val f = FavoritePens.of(t)
        assertTrue(f.isIn(t))
        val other = ToolSelection(ToolKind.ERASER, blue).with { it.copy(slots = listOf(4, 5, 6)) }
        val taken = f.take(other)
        assertEquals(t.brush(), taken.brush())
        assertTrue(f.isIn(taken))
        assertFalse(f.isIn(taken.withSize(3.4f)))
        assertEquals(listOf(4, 5, 6), taken.pick(ToolKind.PEN, BrushKind.PEN).traits.slots)
        assertFalse(f.isIn(t.copy(kind = ToolKind.ERASER)))
    }

    @Test fun favouritesAreStoredUpToTwenty() {
        var list = emptyList<FavoritePen>()
        for (i in 1..30) list = FavoritePens.added(list, ToolSelection(size = i / 10f))
        assertEquals(FavoritePens.MAX, list.size)
        list = list.drop(2)
        for (k in listOf(ToolKind.MARKER, ToolKind.HIGHLIGHTER)) list = FavoritePens.added(list, ToolSelection(k, red, 2f))
        assertEquals(list, FavoritePens.added(list.dropLast(1), ToolSelection(ToolKind.HIGHLIGHTER, red, 2f)))
        assertEquals(list, FavoritePens.decode(FavoritePens.encode(list)))
        assertEquals(list, FavoritePens.added(list, ToolSelection(ToolKind.LASSO)))
        val few = list.take(3)
        assertEquals(few, FavoritePens.added(few, ToolSelection(size = few[0].size)))
    }

    @Test fun unreadableFavouritesAreLeftOut() {
        val ok = FavoritePens.of(ToolSelection(color = red))
        val s = FavoritePens.encode(listOf(ok))
        assertEquals(listOf(ok), FavoritePens.decode("x;LASSO:PEN:1:1:1:x;$s;MARKER:PEN" + s.removePrefix("PEN:PEN") + ";" + s))
        assertEquals(emptyList(), FavoritePens.decode(""))
    }

    // --- the pen's button and the hand

    @Test fun theButtonWhileHeld() {
        val pen = ToolSelection(color = red)
        val before = ToolSelection(ToolKind.HIGHLIGHTER)
        assertEquals(ToolKind.ERASER, PenButton.ERASER.tool(pen, before)?.kind)
        assertEquals(ToolKind.LASSO, PenButton.LASSO.tool(pen, before)?.kind)
        assertEquals(before, PenButton.PREVIOUS.tool(pen, before))
        assertNull(PenButton.UNDO.tool(pen, before))
        assertEquals(PenButton.entries, PenButton.entries.map { PenButton.decode(it.name) })
        assertEquals(PenButton.ERASER, PenButton.decode(""))
    }

    @Test fun aPressIsTakenOnce() {
        val b = ButtonPress()
        assertEquals(listOf(false, true, false, false, true), listOf(false, true, true, false, true).map(b::state))
    }

    @Test fun theHandRestsBelowThePenOnItsSide() {
        assertTrue(RestingHand.covers(200f, 300f, leftHanded = false, density = 2f))
        assertTrue(RestingHand.covers(-200f, 300f, leftHanded = true, density = 2f))
        assertFalse(RestingHand.covers(-200f, 300f, leftHanded = false, density = 2f))
        assertFalse(RestingHand.covers(200f, 300f, leftHanded = true, density = 2f))
        // above the tip, and far away
        assertFalse(RestingHand.covers(100f, -300f, leftHanded = false, density = 2f))
        assertFalse(RestingHand.covers(1500f, 100f, leftHanded = false, density = 2f))
    }
}
