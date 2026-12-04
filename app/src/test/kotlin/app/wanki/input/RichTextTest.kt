package app.wanki.input

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RichTextTest {
    @Test fun paragraphs() {
        val r = RichText("ab\n\ncd")
        assertEquals(listOf(0 until 2, 3 until 3, 4 until 6), r.paragraphs())
        assertEquals(3, r.paragraphCount)
        assertEquals(0, r.paragraphAt(2))
        assertEquals(1, r.paragraphAt(3))
        assertEquals(2, r.paragraphAt(6))
    }

    @Test fun styleAndUnstyle() {
        val r = RichText("hello world").styled(SpanKind.BOLD, 0, 5)
        assertTrue(r.has(SpanKind.BOLD, 0, 5))
        assertFalse(r.has(SpanKind.BOLD, 0, 6))
        val joined = r.styled(SpanKind.BOLD, 5, 11)
        assertEquals(listOf(TextSpan(0, 11, SpanKind.BOLD)), joined.spans)
        val holed = joined.styled(SpanKind.BOLD, 3, 7, on = false)
        assertEquals(listOf(TextSpan(0, 3, SpanKind.BOLD), TextSpan(7, 11, SpanKind.BOLD)), holed.spans)
    }

    @Test fun aColourReplacesTheOneUnderIt() {
        val r = RichText("abcdef").styled(SpanKind.COLOR, 0, 6, value = 1).styled(SpanKind.COLOR, 2, 4, value = 2)
        assertEquals(
            listOf(TextSpan(0, 2, SpanKind.COLOR, 1), TextSpan(2, 4, SpanKind.COLOR, 2), TextSpan(4, 6, SpanKind.COLOR, 1)),
            r.spans,
        )
    }

    @Test fun typingAtTheEndOfASpanGoesOnInIt() {
        val r = RichText("ab cd").styled(SpanKind.BOLD, 0, 2)
        assertEquals(listOf(TextSpan(0, 3, SpanKind.BOLD)), r.replaced(2, 2, "x").spans)
        // at its start it does not
        assertEquals(listOf(TextSpan(1, 3, SpanKind.BOLD)), r.replaced(0, 0, "x").spans)
        // a deleted run takes its span with it
        assertTrue(r.replaced(0, 2, "").spans.isEmpty())
    }

    @Test fun enterSplitsAParagraphWithItsStyle() {
        val r = RichText("один два", paras = listOf(ParaStyle(ParaKind.CHECK, checked = true)))
        val s = r.replaced(4, 5, "\n")
        assertEquals("один\nдва", s.text)
        assertEquals(listOf(ParaStyle(ParaKind.CHECK, checked = true), ParaStyle(ParaKind.CHECK)), s.paras)
        // joining two paragraphs keeps the first one's style
        val j = RichText("a\nb", paras = listOf(ParaStyle(ParaKind.H2), ParaStyle(ParaKind.BULLET))).replaced(1, 2, "")
        assertEquals("ab", j.text)
        assertEquals(listOf(ParaStyle(ParaKind.H2)), j.paras)
    }

    @Test fun numbering() {
        val n = ParaStyle(ParaKind.NUMBER)
        val deep = ParaStyle(ParaKind.NUMBER, indent = 1)
        val r = RichText("a\nb\nb1\nb2\nc\nx\nd", paras = listOf(n, n, deep, deep, n, ParaStyle.DEFAULT, n))
        assertEquals(listOf(1, 2, 1, 2, 3, 0, 1), (0 until r.paragraphCount).map(r::numberOf))
    }

    @Test fun subAndJoin() {
        val r = RichText(
            "Заголовок\nтекст абзаца",
            spans = listOf(TextSpan(0, 9, SpanKind.BOLD), TextSpan(16, 22, SpanKind.ITALIC)),
            paras = listOf(ParaStyle(ParaKind.H1), ParaStyle(ParaKind.BULLET)),
        )
        val tail = r.sub(10, r.text.length)
        assertEquals("текст абзаца", tail.text)
        assertEquals(listOf(TextSpan(6, 12, SpanKind.ITALIC)), tail.spans)
        assertEquals(listOf(ParaStyle(ParaKind.BULLET)), tail.paras)
        assertEquals(r, r.sub(0, 9).join(tail))
    }

    @Test fun indentStaysInRange() {
        val r = RichText("a\nb").indent(0, 1, 1)
        assertEquals(listOf(1, 1), r.paras.map { it.indent })
        assertTrue(r.indent(0, 1, -5).isPlain)
        assertEquals(ParaStyle.MAX_INDENT, RichText("a").indent(0, 0, 99).para(0).indent)
    }

    @Test fun aChecklistItemIsFoundInTheTextBeingTyped() {
        val check = ParaStyle(ParaKind.CHECK)
        val stored = RichText("мел\nотчёт", paras = listOf(check, check))
        assertEquals(1, stored.checkMatching(stored, 1))
        // a paragraph typed above: the item moved down
        val typed = RichText("новое\nмел\nотчёт", paras = listOf(ParaStyle.DEFAULT, check, check))
        assertEquals(2, typed.checkMatching(stored, 1))
        assertEquals(1, typed.checkMatching(stored, 0))
        // the item's words changed, or it is no checklist item any more: nothing to tick
        assertEquals(null, RichText("мел\nотчёт!", paras = listOf(check, check)).checkMatching(stored, 1))
        assertEquals(null, RichText("мел\nотчёт ", paras = listOf(check)).checkMatching(stored, 1))
        assertEquals(null, typed.checkMatching(RichText("мел"), 0))
        // the same words twice: the nearest
        val twice = RichText("а\nа\nб\nа", paras = listOf(check, check, check, check))
        assertEquals(3, twice.checkMatching(RichText("б\nа\nx\nа", paras = listOf(check, check, check, check)), 3))
    }
}
