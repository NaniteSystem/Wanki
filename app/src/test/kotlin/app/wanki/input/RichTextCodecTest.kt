package app.wanki.input

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RichTextCodecTest {
    private val sample = RichText(
        text = "Пределы\nопределение\nсвойства\nпример",
        spans = listOf(
            TextSpan(0, 7, SpanKind.BOLD),
            TextSpan(8, 19, SpanKind.ITALIC),
            TextSpan(8, 12, SpanKind.COLOR, 0xFFD23C3C.toInt()),
            TextSpan(20, 28, SpanKind.HIGHLIGHT, 0x80FFEB3B.toInt()),
            TextSpan(29, 35, SpanKind.SIZE, 150),
            TextSpan(29, 35, SpanKind.FONT, TextFont.MONO.ordinal),
            TextSpan(20, 24, SpanKind.UNDERLINE),
            TextSpan(24, 28, SpanKind.STRIKE),
        ),
        paras = listOf(
            ParaStyle(ParaKind.H1, align = TextAlign.CENTER),
            ParaStyle(ParaKind.NUMBER),
            ParaStyle(ParaKind.CHECK, indent = 2, checked = true),
            ParaStyle(ParaKind.BULLET, indent = 1, align = TextAlign.JUSTIFY),
        ),
        font = TextFont.SERIF,
        spacing = 150,
        column = true,
    )

    @Test fun roundTrip() {
        val stored = RichTextCodec.encode(sample)!!
        assertEquals(sample.normalized(), RichTextCodec.decode(sample.text, stored))
    }

    @Test fun plainBlocksStoreNothing() {
        assertNull(RichTextCodec.encode(RichText("просто текст\nи вторая строка")))
        assertNull(RichTextCodec.encode(RichText("a", paras = listOf(ParaStyle.DEFAULT, ParaStyle.DEFAULT))))
    }

    @Test fun oldBlocksDecodeAsPlain() {
        val r = RichTextCodec.decode("старый блок", null)
        assertTrue(r.isPlain)
        assertEquals("старый блок", r.text)
        assertTrue(RichTextCodec.decode("x", "что-то не то").isPlain)
    }

    @Test fun onlyChangedParagraphsAreStored() {
        val r = RichText("a\nb\nc", paras = listOf(ParaStyle.DEFAULT, ParaStyle(ParaKind.BULLET)))
        val stored = RichTextCodec.encode(r)!!
        assertEquals(1, stored.lines().count { it.startsWith("para") })
        assertEquals(r.normalized(), RichTextCodec.decode(r.text, stored))
    }

    @Test fun aTextChangedElsewhereDoesNotBreak() {
        val stored = RichTextCodec.encode(sample)!!
        // an older version (or a card) shortened the text: spans are cut, paragraphs past the end dropped
        val r = RichTextCodec.decode("Пред", stored)
        assertEquals("Пред", r.text)
        assertTrue(r.spans.all { it.end <= 4 })
        assertEquals(listOf(ParaStyle(ParaKind.H1, align = TextAlign.CENTER)), r.paras)
    }

    @Test fun unknownLinesAndNamesAreSkipped() {
        val stored = "rich 1\nfont FANCY\nshadow 3\nspan 0 2 BOLD 0\nspan 0 2 GLOW 1\npara 0 QUOTE 0 START 0\nspacing 9999"
        val r = RichTextCodec.decode("abc", stored)
        assertEquals(listOf(TextSpan(0, 2, SpanKind.BOLD)), r.spans)
        assertEquals(TextFont.SYSTEM, r.font)
        assertEquals(RichTextCodec.MAX_SPACING, r.spacing)
        assertTrue(r.paras.isEmpty())
    }

    @Test fun cyrillicAndEmojiOffsets() {
        val r = RichText("Ёж 🦔 и ёлка", spans = listOf(TextSpan(3, 5, SpanKind.BOLD), TextSpan(8, 12, SpanKind.ITALIC)))
        assertEquals(r, RichTextCodec.decode(r.text, RichTextCodec.encode(r)))
    }
}
