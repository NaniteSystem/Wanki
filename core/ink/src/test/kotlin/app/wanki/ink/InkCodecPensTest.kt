package app.wanki.ink

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

/** The pens and what they are set to, after the points of a v3 chunk. */
class InkCodecPensTest {
    private val points = listOf(InkPoint(1f, 2f, 5))

    private fun stroke(brush: InkBrush) = InkStroke(points, InkTool.STYLUS, brush)
    private fun back(s: InkStroke) = InkCodec.decode(InkCodec.encode(InkDrawing(listOf(s)))).strokes.single()
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    /** What was stored before there were extras: tool, channels, kind, colour, size, one point. */
    private val before = bytes(1, 0, 0, 0x1A, 0x1A, 0x1A, 0xFF, 0, 0, 0x80, 0x40, 1, 32, 64, 10)

    @Test fun aStrokeOfAnOldPenIsStoredAsBefore() = assertContentEquals(before, InkCodec.encodeStroke(stroke(InkBrush())))

    @Test fun anOldStrokeIsRead() {
        val s = InkCodec.decode(InkCodec.assemble(listOf(before))).strokes.single()
        assertEquals(stroke(InkBrush()), s)
        assertEquals(InkCodec.strokeKey(before), InkCodec.strokeKey(InkCodec.encodeStroke(s)))
    }

    @Test fun everyPenRoundTrips() {
        for (kind in BrushKind.entries) for (style in LineStyle.entries) for (angle in listOf(InkBrush.AUTO_ANGLE, 0, 45, 179)) for (p in listOf(0f, 0.5f, 0.35f, 1f)) {
            val b = InkBrush(kind, 0x80123456.toInt(), 3.7f, style, p, p, angle)
            assertEquals(b, back(stroke(b)).brush)
            // stored again it is the same: its key stays
            assertContentEquals(InkCodec.encodeStroke(stroke(b)), InkCodec.encodeStroke(back(stroke(b))))
        }
    }

    @Test fun settingsAreContent() {
        val keys = listOf(
            InkBrush(), InkBrush(BrushKind.BALLPOINT), InkBrush(style = LineStyle.DASHED), InkBrush(style = LineStyle.DOTTED),
            InkBrush(pressure = 0.2f), InkBrush(sharpness = 0.2f), InkBrush(angle = 20),
        ).map { InkCodec.strokeKey(InkCodec.encodeStroke(stroke(it))) }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test fun strokesWithExtrasDoNotDisturbTheirNeighbours() {
        val list = listOf(stroke(InkBrush()), stroke(InkBrush(BrushKind.BRUSH, style = LineStyle.DOTTED, angle = 3)), stroke(InkBrush(BrushKind.MARKER)))
        assertEquals(list, InkCodec.decode(InkCodec.encode(InkDrawing(list))).strokes)
    }

    @Test fun ordinalsStay() {
        assertEquals(listOf("PEN", "MARKER", "HIGHLIGHTER", "BALLPOINT", "BRUSH", "PENCIL", "CALLIGRAPHY"), BrushKind.entries.map { it.name })
        assertEquals(listOf("SOLID", "DASHED", "DOTTED"), LineStyle.entries.map { it.name })
    }

    @Test fun whatALaterVersionAddsIsSkipped() {
        val chunk = before + bytes(200, 3, 1, 2, 3, /* dashed */ 1, 1, 1, /* a longer angle */ 4, 2, 1, 1)
        assertEquals(InkBrush(style = LineStyle.DASHED), InkCodec.decode(InkCodec.assemble(listOf(chunk))).strokes.single().brush)
        val kind = before.copyOf().also { it[2] = 99 }
        assertEquals(BrushKind.PEN, InkCodec.decode(InkCodec.assemble(listOf(kind))).strokes.single().brush.kind)
        val style = before + bytes(1, 1, 77)
        assertEquals(LineStyle.SOLID, InkCodec.decode(InkCodec.assemble(listOf(style))).strokes.single().brush.style)
    }

    @Test fun damagedExtrasFail() {
        for (tail in listOf(bytes(1), bytes(1, 1), bytes(1, 9, 0))) {
            assertFailsWith<IllegalArgumentException> { InkCodec.decode(InkCodec.assemble(listOf(before + tail))) }
        }
    }

    @Test fun theNibTurnsWithThePage() {
        val s = stroke(InkBrush(BrushKind.CALLIGRAPHY, angle = 135))
        val quarter = InkAffine(0f, 1f, -1f, 0f, 1000f, 0f)
        assertEquals(45, quarter.apply(s).brush.angle)
        assertContentEquals(InkCodec.encodeStroke(s), InkCodec.encodeStroke(InkAffine(0f, -1f, 1f, 0f, 0f, 1000f).apply(quarter.apply(s))))
        assertEquals(InkBrush.AUTO_ANGLE, quarter.apply(stroke(InkBrush(BrushKind.HIGHLIGHTER))).brush.angle)
        assertNotEquals(135, InkAffine.rotateAbout(0f, 0f, 0.2f).apply(s).brush.angle)
    }
}
