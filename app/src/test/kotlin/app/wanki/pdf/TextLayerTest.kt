package app.wanki.pdf

import app.wanki.ink.InkRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextLayerTest {
    private val box = TextLayer.Box(0f, 0f, 1f, 1f)

    @Test
    fun encodeAndDecodeKeepTheLinesAndTheAspect() {
        val lines = listOf(
            TextLine("Теорема 1.\tКоши", 0.1f, 0.2f, 0.9f, 0.25f),
            TextLine("a\\b\nc", 0.1f, 0.3f, 0.5f, 0.35f),
        )
        val s = TextLayer.encode(lines, 0.7071f)
        assertEquals(lines, TextLayer.decode(s))
        assertEquals(0.7071f, TextLayer.aspect(s)!!, 1e-4f)
        assertEquals("Теорема 1.\tКоши\na\\b\nc", TextLayer.text(lines))
        assertNull(TextLayer.aspect(TextLayer.encode(lines)))
        assertEquals(lines, TextLayer.decode(TextLayer.encode(lines)))
    }

    @Test
    fun anotherVersionOrBrokenRowsAreLeftOut() {
        assertEquals(emptyList<TextLine>(), TextLayer.decode("2\n0 0 1 1\tx"))
        assertEquals(emptyList<TextLine>(), TextLayer.decode(null))
        assertEquals(listOf(TextLine("ok", 0f, 0f, 1f, 1f)), TextLayer.decode("1\n0 0 1\tbad\nno tab\n0 0 1 1\tok"))
    }

    @Test
    fun aPdfWithOneBoxPerRowIsZipped() {
        val lines = TextLayer.fromPdf(
            "Первая строка\nВторая строка",
            listOf(TextLayer.Box(50f, 100f, 300f, 120f), TextLayer.Box(50f, 130f, 250f, 150f)), 500f, 1000f,
        )
        assertEquals(listOf("Первая строка", "Вторая строка"), lines.map { it.text })
        assertEquals(TextLine("Первая строка", 0.1f, 0.1f, 0.6f, 0.12f), lines[0])
    }

    @Test
    fun aPdfWithOneBoxPerCharacterIsPutTogetherIntoLines() {
        // «ab cd» on one line, «ef» on the next; the space has an empty box
        val text = "ab cd\nef"
        val boxes = listOf(
            TextLayer.Box(10f, 10f, 18f, 20f), TextLayer.Box(18f, 10f, 26f, 20f), TextLayer.Box(0f, 0f, 0f, 0f),
            TextLayer.Box(30f, 10f, 38f, 20f), TextLayer.Box(38f, 10f, 46f, 20f), TextLayer.Box(0f, 0f, 0f, 0f),
            TextLayer.Box(10f, 30f, 18f, 40f), TextLayer.Box(18f, 30f, 26f, 40f),
        )
        val lines = TextLayer.fromPdf(text, boxes, 100f, 100f)
        assertEquals(listOf("ab cd", "ef"), lines.map { it.text })
        assertEquals(0.1f, lines[0].left, 1e-4f)
        assertEquals(0.46f, lines[0].right, 1e-4f)
        assertEquals(0.3f, lines[1].top, 1e-4f)
    }

    @Test
    fun visibleCharactersOnlyAlsoMakeLines() {
        val text = "ab c"
        val boxes = listOf(TextLayer.Box(10f, 10f, 18f, 20f), TextLayer.Box(18f, 10f, 26f, 20f), TextLayer.Box(10f, 30f, 18f, 40f))
        assertEquals(listOf("ab", "c"), TextLayer.fromPdf(text, boxes, 100f, 100f).map { it.text })
    }

    @Test
    fun otherPiecesAreMergedIntoLinesAndGetTheWords() {
        // three runs on two lines, the text without line breaks
        val boxes = listOf(TextLayer.Box(10f, 10f, 50f, 20f), TextLayer.Box(52f, 10f, 90f, 20f), TextLayer.Box(10f, 30f, 50f, 40f))
        assertEquals(2, TextLayer.mergeBoxes(boxes).size)
        val lines = TextLayer.fromPdf("one two three four five six", boxes, 100f, 100f)
        assertEquals(2, lines.size)
        assertEquals("one two three four five six", lines.joinToString(" ") { it.text })
    }

    @Test
    fun ocrRowsGoIntoTheUnitSquare() {
        val lines = TextLayer.fromBoxes(listOf("Hello" to TextLayer.Box(100f, 50f, 300f, 80f), " " to TextLayer.Box(0f, 0f, 5f, 5f)), 1000f, 500f)
        assertEquals(listOf(TextLine("Hello", 0.1f, 0.1f, 0.3f, 0.16f)), lines)
        assertEquals(emptyList<TextLine>(), TextLayer.fromBoxes(listOf("x" to box), 0f, 10f))
    }

    @Test
    fun aLineIsPlacedWhereTheBackgroundIsDrawn() {
        // a portrait PDF page (aspect 0.5) in a 1000 × 1000 box: 500 wide, centred
        val l = TextLine("x", 0f, 0f, 1f, 0.1f)
        assertEquals(InkRect(250f, 0f, 750f, 100f), TextLayer.toWorld(l, 0.5f, 0, InkRect(0f, 0f, 1000f, 1000f)))
        // turned a quarter clockwise: the page is 1000 wide and 500 high, its top row is now the right column
        assertEquals(InkRect(900f, 250f, 1000f, 750f), TextLayer.toWorld(l, 0.5f, 1, InkRect(0f, 0f, 1000f, 1000f)))
        // half a turn: the top row is at the bottom
        assertEquals(InkRect(250f, 900f, 750f, 1000f), TextLayer.toWorld(l, 0.5f, 2, InkRect(0f, 0f, 1000f, 1000f)))
        assertEquals(InkRect(0f, 250f, 100f, 750f), TextLayer.toWorld(l, 0.5f, 3, InkRect(0f, 0f, 1000f, 1000f)))
    }

    @Test
    fun theTextInAnAreaTakesWholeLinesAndTheCoveredWordsOfPartOnes() {
        val lines = listOf(
            WorldLine("второй ряд текста", InkRect(0f, 50f, 300f, 70f)),
            WorldLine("первый ряд текста", InkRect(0f, 10f, 300f, 30f)),
            WorldLine("ниже области", InkRect(0f, 200f, 300f, 220f)),
        )
        assertEquals("первый ряд текста\nвторой ряд текста", TextLayer.textIn(lines, InkRect(-5f, 0f, 310f, 80f)))
        // only the right half of the first line: its last word
        assertEquals("текста", TextLayer.textIn(lines, InkRect(200f, 5f, 310f, 35f)))
        assertTrue(TextLayer.textIn(lines, InkRect(0f, 100f, 300f, 150f)).isEmpty())
    }
}
