package app.wanki.data

import app.wanki.ink.InkAffine
import app.wanki.ink.InkCodec
import app.wanki.ink.InkDrawing
import app.wanki.ink.InkPoint
import app.wanki.ink.InkRect
import app.wanki.ink.InkStroke
import app.wanki.ui.common.PageGeometry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PageTurnTest {
    @Test
    fun cornersGoClockwise() {
        val m = PageTurn.map(landscape = false, turns = 1)
        // portrait 1000 × 1414 → landscape 1414 × 1000
        assertEquals(1414f to 0f, m.apply(0f, 0f))
        assertEquals(1414f to 1000f, m.apply(1000f, 0f))
        assertEquals(0f to 1000f, m.apply(1000f, 1414f))
        assertEquals(1000f to 1414f, PageTurn.map(false, 2).apply(0f, 0f))
        assertEquals(0f to 1000f, PageTurn.map(false, -1).apply(0f, 0f))
        assertEquals(1000f to 0f, PageTurn.map(true, 1).apply(0f, 0f))
    }

    @Test
    fun fourQuarterTurnsAreNone() {
        for (wide in listOf(false, true)) {
            assertEquals(InkAffine.identity, PageTurn.map(wide, 0))
            assertEquals(InkAffine.identity, PageTurn.map(wide, 4))
            assertEquals(PageTurn.map(wide, 3), PageTurn.map(wide, -1))
        }
        assertEquals(true, PageTurn.landscape(false, 1))
        assertEquals(false, PageTurn.landscape(true, -1))
        assertEquals(true, PageTurn.landscape(true, 2))
    }

    @Test
    fun inkTurnedThereAndBackIsStoredAsItWas() {
        val strokes = (0 until 20).map { i ->
            InkStroke((0..60).map { k -> InkPoint(13.37f * k + i * 0.773f, 1414f * ((k * 37 + i) % 61) / 61f, k * 8L, 0.1f + k / 100f, 0.3f, 1f + k / 20f) })
        }
        val blob = InkCodec.encode(InkDrawing(strokes))
        for (wide in listOf(false, true)) for (turns in 1..3) {
            val there = PageTurn.map(wide, turns)
            val turned = InkCodec.encode(InkDrawing(InkCodec.decode(blob).strokes.map(there::apply)))
            val back = PageTurn.map(PageTurn.landscape(wide, turns), -turns)
            val again = InkCodec.decode(InkCodec.encode(InkDrawing(InkCodec.decode(turned).strokes.map(back::apply)))).strokes
            val old = InkCodec.decode(blob).strokes
            assertEquals(old.map { s -> s.points.map { Triple(it.x, it.y, it.timeMs) } }, again.map { s -> s.points.map { Triple(it.x, it.y, it.timeMs) } })
            assertEquals(old.map { it.brush }, again.map { it.brush })
        }
    }

    @Test
    fun whatIsOnThePageStaysOnIt() {
        val areas = listOf(InkRect(0f, 0f, 10f, 10f), InkRect(900f, 1300f, 1000f, 1414f), InkRect(120f, 300f, 480f, 360f))
        for (turns in 1..3) {
            val m = PageTurn.map(false, turns)
            val sheet = PageGeometry.size(PageTurn.landscape(false, turns))
            for (a in areas) {
                val r = PageTurn.rect(m, a)
                assertTrue(r.left >= 0f && r.top >= 0f && r.right <= sheet.width && r.bottom <= sheet.height, "$a turned $turns: $r")
                assertEquals(a, PageTurn.rect(PageTurn.map(PageTurn.landscape(false, turns), -turns), r))
            }
        }
        assertEquals(InkRect(1054f, 120f, 1114f, 480f), PageTurn.rect(PageTurn.map(false, 1), areas[2]))
    }

    @Test
    fun objectsTurnAboutTheirMovedCentre() {
        val o = PageObjectEntity(id = "m", pageId = "p", kind = "MASK", x = 100f, y = 200f, w = 300f, h = 40f, rotation = 350f, updatedAt = 1)
        val t = PageTurn.turned(PageTurn.map(false, 1), 1, o)
        // the centre (250, 220) is now (1414 − 220, 250); the size is the object's own
        assertEquals(listOf(1194f - 150f, 250f - 20f, 300f, 40f, 80f), listOf(t.x, t.y, t.w, t.h, t.rotation))
        assertEquals("m", t.id)
        assertEquals(o, PageTurn.turned(PageTurn.map(true, -1), -1, t))
        val line = PageLineEntity("p", 7L, 0, 120f, 300f, 480f, 360f, "текст", "правка", 1)
        val l = PageTurn.turned(PageTurn.map(false, 1), line)
        assertEquals(listOf(1054f, 120f, 1114f, 480f), listOf(l.left, l.top, l.right, l.bottom))
        assertEquals("правка", l.corrected)
    }
}
