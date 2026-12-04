package app.wanki.recognition

import app.wanki.data.PageLineEntity
import app.wanki.ink.BrushKind
import app.wanki.ink.InkAffine
import app.wanki.ink.InkBrush
import app.wanki.ink.InkCodec
import app.wanki.ink.InkPoint
import app.wanki.ink.InkStroke
import app.wanki.ink.LineKeys
import app.wanki.ink.ShapeKind
import java.util.IdentityHashMap
import kotlin.test.Test
import kotlin.test.assertEquals

class MovedLinesTest {
    private fun word(x: Float, y: Float) = InkStroke(listOf(InkPoint(x, y, 0), InkPoint(x + 30f, y + 30f, 8)))
    private fun key(s: InkStroke) = InkCodec.strokeKey(InkCodec.encodeStroke(s))
    private val first = listOf(word(0f, 0f), word(50f, 0f))
    private val second = listOf(word(0f, 200f), word(50f, 200f))
    private val strokes = first + second
    private fun row(l: List<InkStroke>, i: Int, text: String, fix: String? = null) =
        PageLineEntity("p", LineKeys.key(l.map(::key)), i, 0f, i * 200f, 80f, i * 200f + 30f, text, fix, 1L)

    private val rows = listOf(row(first, 0, "one"), row(second, 1, "two", "Two!"))
    private val down = InkAffine.translate(0f, 100f)

    @Test
    fun aMovedLineKeepsItsTextAndCorrection() {
        val to = IdentityHashMap<InkStroke, InkStroke>().apply { second.forEach { put(it, down.apply(it)) } }
        val next = MovedLines.follow(rows, PageRecognizer.lines(strokes), ::key, to::get, 100f)
        assertEquals(rows[0], next[0])
        assertEquals("Two!", next[1].corrected)
        assertEquals(300f, next[1].top)
        assertEquals(LineKeys.key(second.map { key(down.apply(it)) }), next[1].lineKey)
        // so the page as it is now needs nothing read again
        val now = first + second.map(down::apply)
        val inputs = PageRecognizer.lines(now).mapIndexed { i, l -> LinePlan.LineInput(LineKeys.key(l.map(::key)), i, l.first().bounds()!!) }
        assertEquals(emptyList(), LinePlan.plan(inputs, next).recognize)
    }

    @Test
    fun aLineMovedInPartIsReadAgain() {
        val to = IdentityHashMap<InkStroke, InkStroke>().apply { put(second[0], down.apply(second[0])) }
        assertEquals(rows, MovedLines.follow(rows, PageRecognizer.lines(strokes), ::key, to::get, 100f))
    }

    @Test
    fun cleanShapesAndHighlightingAreNoWriting() {
        val shape = word(0f, 0f).copy(shape = ShapeKind.RECTANGLE)
        val marked = word(0f, 0f).copy(brush = InkBrush(BrushKind.HIGHLIGHTER))
        assertEquals(listOf(first), PageRecognizer.lines(listOf(shape) + first + marked))
    }
}
