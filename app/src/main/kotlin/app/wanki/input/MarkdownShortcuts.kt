package app.wanki.input

/**
 * Markdown shortcuts while typing in a text block. Pure: they say what to do, the editor does it.
 *
 * At the start of a paragraph, once the space after it is typed: «# », «## », «### » (headings), «- », «* », «• »
 * (bullets), «1. » or «1) » (numbers), «[] », «[ ] » (checklist), «[x] » (a ticked item). Inside a paragraph, once
 * the closing mark is typed: `**bold**`, `__bold__`, `*italic*`, `_italic_`, `~~strike~~`.
 */
object MarkdownShortcuts {
    /** A paragraph start to replace: its first [length] characters go, the paragraph becomes [kind] ([checked]). */
    data class Prefix(val kind: ParaKind, val length: Int, val checked: Boolean = false)

    /** Marks [markLength] long at [openStart] and [closeStart] to drop around a run that gets [kind]. */
    data class Inline(val openStart: Int, val closeStart: Int, val markLength: Int, val kind: SpanKind) {
        /** Where the styled run is once the marks are gone. */
        val contentStart: Int get() = openStart
        val contentEnd: Int get() = closeStart - markLength
    }

    private val NUMBERED = Regex("""^\d{1,3}[.)] $""")

    /**
     * The shortcut that [typed] (the paragraph's text from its start to the cursor, the space just typed included) makes;
     * null when there is none. Only a plain paragraph takes one (a list item stays as it is).
     */
    fun prefix(typed: String, current: ParaKind = ParaKind.BODY): Prefix? {
        if (current != ParaKind.BODY || !typed.endsWith(' ')) return null
        return when {
            typed == "# " -> Prefix(ParaKind.H1, 2)
            typed == "## " -> Prefix(ParaKind.H2, 3)
            typed == "### " -> Prefix(ParaKind.H3, 4)
            typed == "- " || typed == "* " || typed == "• " -> Prefix(ParaKind.BULLET, 2)
            typed == "[] " -> Prefix(ParaKind.CHECK, 3)
            typed == "[ ] " -> Prefix(ParaKind.CHECK, 4)
            typed == "[x] " || typed == "[X] " || typed == "[х] " || typed == "[Х] " -> Prefix(ParaKind.CHECK, 4, checked = true)
            NUMBERED.matches(typed) -> Prefix(ParaKind.NUMBER, typed.length)
            else -> null
        }
    }

    /**
     * The run that the mark just typed before [cursor] in [text] closes; null when there is none. The run lies within one
     * paragraph, is not empty and neither starts nor ends with a space; `_` opens only at the start of a word (snake_case stays).
     */
    fun inline(text: String, cursor: Int): Inline? {
        if (cursor <= 0 || cursor > text.length) return null
        for ((mark, kind) in MARKS) {
            if (!text.startsWith(mark, cursor - mark.length)) continue
            val closeStart = cursor - mark.length
            // a single mark closing is not the last half of a double one
            if (mark.length == 1 && closeStart > 0 && text[closeStart - 1] == mark[0]) continue
            val lineStart = text.lastIndexOf('\n', closeStart - 1) + 1
            var open = text.lastIndexOf(mark, closeStart - mark.length - 1)
            while (open >= lineStart) {
                val contentStart = open + mark.length
                val ok = !text[contentStart].isWhitespace() && !text[closeStart - 1].isWhitespace() &&
                    (mark.length == 2 || (
                        (open == 0 || text[open - 1] != mark[0]) && text[contentStart] != mark[0] &&
                            (mark != "_" || open == 0 || !text[open - 1].isLetterOrDigit())
                        ))
                if (ok) return Inline(open, closeStart, mark.length, kind)
                if (open == 0) break
                open = text.lastIndexOf(mark, open - 1)
            }
        }
        return null
    }

    /** [r] with the prefix [p] of its paragraph [para] taken away and the paragraph styled by it. */
    fun apply(r: RichText, para: Int, p: Prefix): RichText {
        val start = r.paragraphs().getOrNull(para)?.first ?: return r
        val cut = r.replaced(start, start + p.length, "")
        return cut.withPara(para, cut.para(para).copy(kind = p.kind, checked = p.checked))
    }

    /** [r] with the marks of [m] taken away and the run between them styled. */
    fun apply(r: RichText, m: Inline): RichText =
        r.replaced(m.closeStart, m.closeStart + m.markLength, "").replaced(m.openStart, m.openStart + m.markLength, "")
            .styled(m.kind, m.contentStart, m.contentEnd)

    /** Longer marks first, so `**` is not read as two `*`. */
    private val MARKS = listOf("**" to SpanKind.BOLD, "__" to SpanKind.BOLD, "~~" to SpanKind.STRIKE, "*" to SpanKind.ITALIC, "_" to SpanKind.ITALIC)

    /** What Enter at the end of a paragraph does. */
    sealed interface Enter {
        /** A new paragraph styled [style]. */
        data class Next(val style: ParaStyle) : Enter
        /** No new paragraph: the (empty) one the cursor is in becomes [style] (a list is left, or stepped out of). */
        data class Leave(val style: ParaStyle) : Enter
    }

    /**
     * Enter in a paragraph styled [style] that is [empty]: a list goes on with the next item (unticked), an empty item
     * steps out one level or leaves the list; after a heading comes plain text.
     */
    fun enter(style: ParaStyle, empty: Boolean): Enter = when {
        style.kind.list && empty ->
            Enter.Leave(if (style.indent > 0) style.copy(indent = style.indent - 1) else style.copy(kind = ParaKind.BODY, checked = false))
        style.kind.list -> Enter.Next(style.copy(checked = false))
        style.kind.heading -> Enter.Next(ParaStyle(align = style.align))
        else -> Enter.Next(style)
    }

    /** Backspace at the very start of a paragraph styled [style]: a list item or heading becomes plain text first. Null: delete as usual. */
    fun backspaceAtStart(style: ParaStyle): ParaStyle? = when {
        style.kind != ParaKind.BODY -> style.copy(kind = ParaKind.BODY, checked = false)
        style.indent > 0 -> style.copy(indent = style.indent - 1)
        else -> null
    }
}
