package app.wanki.input

import app.wanki.input.MarkdownShortcuts.Enter
import app.wanki.input.MarkdownShortcuts.Prefix
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MarkdownShortcutsTest {
    @Test fun paragraphPrefixes() {
        assertEquals(Prefix(ParaKind.H1, 2), MarkdownShortcuts.prefix("# "))
        assertEquals(Prefix(ParaKind.H2, 3), MarkdownShortcuts.prefix("## "))
        assertEquals(Prefix(ParaKind.H3, 4), MarkdownShortcuts.prefix("### "))
        assertEquals(Prefix(ParaKind.BULLET, 2), MarkdownShortcuts.prefix("- "))
        assertEquals(Prefix(ParaKind.BULLET, 2), MarkdownShortcuts.prefix("* "))
        assertEquals(Prefix(ParaKind.NUMBER, 3), MarkdownShortcuts.prefix("1. "))
        assertEquals(Prefix(ParaKind.NUMBER, 4), MarkdownShortcuts.prefix("12) "))
        assertEquals(Prefix(ParaKind.CHECK, 3), MarkdownShortcuts.prefix("[] "))
        assertEquals(Prefix(ParaKind.CHECK, 4), MarkdownShortcuts.prefix("[ ] "))
        assertEquals(Prefix(ParaKind.CHECK, 4, checked = true), MarkdownShortcuts.prefix("[x] "))
        assertEquals(Prefix(ParaKind.CHECK, 4, checked = true), MarkdownShortcuts.prefix("[х] "), "the Cyrillic х too")
    }

    @Test fun notPrefixes() {
        assertNull(MarkdownShortcuts.prefix("#"))
        assertNull(MarkdownShortcuts.prefix("#### "))
        assertNull(MarkdownShortcuts.prefix("a - "))
        assertNull(MarkdownShortcuts.prefix("1.5 "))
        assertNull(MarkdownShortcuts.prefix("2026. "))
        assertNull(MarkdownShortcuts.prefix("- ", ParaKind.BULLET), "a list item stays")
    }

    @Test fun applyingAPrefix() {
        val r = RichText("первая\n- ")
        val p = MarkdownShortcuts.prefix("- ")!!
        val done = MarkdownShortcuts.apply(r, 1, p)
        assertEquals("первая\n", done.text)
        assertEquals(ParaKind.BULLET, done.para(1).kind)
        assertEquals(ParaKind.BODY, done.para(0).kind)
    }

    @Test fun bold() {
        val t = "это **важно**"
        val m = MarkdownShortcuts.inline(t, t.length)!!
        assertEquals(SpanKind.BOLD, m.kind)
        val r = MarkdownShortcuts.apply(RichText(t), m)
        assertEquals("это важно", r.text)
        assertEquals(listOf(TextSpan(4, 9, SpanKind.BOLD)), r.spans)
    }

    @Test fun italicStrikeAndUnderscores() {
        fun kind(t: String) = MarkdownShortcuts.inline(t, t.length)?.kind
        assertEquals(SpanKind.ITALIC, kind("*курсив*"))
        assertEquals(SpanKind.ITALIC, kind("a _b_"))
        assertEquals(SpanKind.BOLD, kind("__b__"))
        assertEquals(SpanKind.STRIKE, kind("~~нет~~"))
        val r = MarkdownShortcuts.apply(RichText("x ~~нет~~"), MarkdownShortcuts.inline("x ~~нет~~", 9)!!)
        assertEquals("x нет", r.text)
        assertEquals(listOf(TextSpan(2, 5, SpanKind.STRIKE)), r.spans)
    }

    @Test fun notInline() {
        fun none(t: String) = assertNull(MarkdownShortcuts.inline(t, t.length), t)
        none("**")
        none("****")
        none("a * b *")
        none("** a**")
        none("snake_case_name_")
        none("2 * 3 * 4")
        none("**b*") // half of a double mark: wait for the second
        none("*a\nb*") // across paragraphs
    }

    @Test fun cursorInTheMiddle() {
        val t = "**a** и дальше"
        assertEquals(SpanKind.BOLD, MarkdownShortcuts.inline(t, 5)?.kind)
        assertNull(MarkdownShortcuts.inline(t, 4))
    }

    @Test fun enter() {
        val item = ParaStyle(ParaKind.CHECK, indent = 0, checked = true)
        assertEquals(Enter.Next(item.copy(checked = false)), MarkdownShortcuts.enter(item, empty = false))
        assertEquals(Enter.Leave(ParaStyle()), MarkdownShortcuts.enter(item, empty = true))
        val deep = ParaStyle(ParaKind.BULLET, indent = 2)
        assertEquals(Enter.Leave(deep.copy(indent = 1)), MarkdownShortcuts.enter(deep, empty = true))
        assertEquals(Enter.Next(ParaStyle(align = TextAlign.CENTER)), MarkdownShortcuts.enter(ParaStyle(ParaKind.H1, align = TextAlign.CENTER), false))
        assertEquals(Enter.Next(ParaStyle(indent = 1)), MarkdownShortcuts.enter(ParaStyle(indent = 1), true))
    }

    @Test fun backspace() {
        assertEquals(ParaStyle(indent = 1), MarkdownShortcuts.backspaceAtStart(ParaStyle(ParaKind.NUMBER, indent = 1)))
        assertEquals(ParaStyle(), MarkdownShortcuts.backspaceAtStart(ParaStyle(indent = 1)))
        assertNull(MarkdownShortcuts.backspaceAtStart(ParaStyle()))
    }
}
