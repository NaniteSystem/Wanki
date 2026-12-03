package app.wanki.input

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PalettesTest {
    @Test fun builtInOnes() {
        assertEquals(ToolSelection.PALETTE, Palettes.BuiltIn[0].colors)
        assertTrue(Palettes.BuiltIn.size in 2..3)
        for (p in Palettes.BuiltIn) assertTrue(p.colors.toSet().size == p.colors.size && p.colors.all { it ushr 24 == 0xFF }, p.name)
    }

    @Test fun ownOnesAreStored() {
        var own = Palettes.added(emptyList(), 1)
        own = Palettes.added(own, 2)
        assertEquals(listOf("Мой набор 1", "Мой набор 2"), own.map { it.name })
        own = Palettes.with(own, 1, 3)
        own = Palettes.with(own, 1, 3)
        assertEquals(listOf(2, 3), own[1].colors)
        assertEquals(own, Palettes.decode(Palettes.encode(own)))
        own = Palettes.without(own, 0, 0)
        assertEquals(listOf("Мой набор 2"), own.map { it.name })
        assertEquals("Мой набор 1", Palettes.added(own, 5).last().name)
        assertEquals(listOf(3), Palettes.without(own, 0, 0)[0].colors)
    }

    @Test fun bounds() {
        var own = emptyList<ColorPalette>()
        repeat(40) { own = Palettes.added(own, it) }
        assertEquals(Palettes.MAX_OWN, own.size)
        repeat(40) { own = Palettes.with(own, 0, 100 + it) }
        assertEquals(Palettes.MAX_COLORS, own[0].colors.size)
        assertEquals(emptyList(), Palettes.decode(""))
        assertEquals(listOf(ColorPalette("a", listOf(1))), Palettes.decode("a:1;b;c:x;:2"))
        assertEquals("a b", Palettes.clean(" a;:b "))
    }

    @Test fun hexCodes() {
        assertEquals("#1E5BD8", HexColor.format(0xFF1E5BD8.toInt()))
        assertEquals("#0000000A".length, HexColor.format(0x0000000A).length)
        for (c in listOf(0xFF1E5BD8.toInt(), 0x66FFEE00, 0x00000001, -1, 0xFF000000.toInt())) assertEquals(c, HexColor.parse(HexColor.format(c)))
        assertEquals(0xFFAABBCC.toInt(), HexColor.parse("abc"))
        assertEquals(0xFF1E5BD8.toInt(), HexColor.parse(" 1e5bd8 "))
        for (bad in listOf("", "#", "12345", "ggg", "#1234567", "-12345")) assertNull(HexColor.parse(bad), bad)
    }
}
