package app.wanki.input

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TextFlowTest {
    @Test fun cut() {
        val starts = listOf(0, 10, 20, 30)
        val bottoms = listOf(40f, 80f, 120f, 160f)
        assertNull(TextFlow.cut(starts, bottoms, 200f))
        assertEquals(30, TextFlow.cut(starts, bottoms, 130f))
        assertEquals(10, TextFlow.cut(starts, bottoms, 50f))
        // the first line stays even when it does not fit
        assertEquals(10, TextFlow.cut(starts, bottoms, 10f))
        assertNull(TextFlow.cut(listOf(0), listOf(500f), 10f))
    }

    @Test fun splitAtAParagraph() {
        val r = RichText("один\nдва\nтри", paras = listOf(ParaStyle(ParaKind.H1), ParaStyle.DEFAULT, ParaStyle(ParaKind.BULLET)), column = true)
        val (head, tail) = TextFlow.split(r, 9)
        assertEquals("один\nдва", head.text)
        assertEquals("три", tail!!.text)
        assertEquals(ParaKind.BULLET, tail.para(0).kind)
        assertEquals(true, tail.column)
    }

    @Test fun splitInsideAParagraph() {
        val r = RichText("слово слово слово", spans = listOf(TextSpan(0, 17, SpanKind.BOLD)), paras = listOf(ParaStyle(ParaKind.NUMBER)))
        val (head, tail) = TextFlow.split(r, 12)
        assertEquals("слово слово", head.text)
        assertEquals("слово", tail!!.text)
        assertEquals(listOf(TextSpan(0, 5, SpanKind.BOLD)), tail.spans)
        assertEquals(ParaKind.NUMBER, tail.para(0).kind)
    }

    @Test fun onlySpaceDoesNotGoOn() {
        val (head, tail) = TextFlow.split(RichText("текст\n\n\n"), 6)
        assertEquals("текст", head.text)
        assertNull(tail)
    }

    @Test fun prependToTheNextColumn() {
        val tail = RichText("конец", spans = listOf(TextSpan(0, 5, SpanKind.ITALIC)))
        val next = RichText("начало", paras = listOf(ParaStyle(ParaKind.H2)), column = true)
        val r = TextFlow.prepend(tail, next)
        assertEquals("конец\nначало", r.text)
        assertEquals(ParaKind.H2, r.para(1).kind)
        assertEquals(listOf(TextSpan(0, 5, SpanKind.ITALIC)), r.spans)
        assertEquals(true, r.column)
        assertEquals("конец", TextFlow.prepend(tail, null).text)
    }

    @Test fun columnOfASheet() {
        val c = TextFlow.column(app.wanki.ink.InkRect(0f, 0f, 1000f, 1400f))
        assertEquals(app.wanki.ink.InkRect(80f, 80f, 920f, 1320f), c)
    }
}
