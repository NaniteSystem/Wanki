package app.wanki.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.wanki.input.ToolSelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PaperInversionTest {
    private fun rgb(c: Int) = Triple(c shr 16 and 0xFF, c shr 8 and 0xFF, c and 0xFF)

    @Test
    fun whiteGoesDarkAndBlackGoesLight() {
        val d = PaperInversion.DARK
        val l = PaperInversion.LIGHT
        assertEquals(Triple(d, d, d), rgb(PaperInversion.invert(0xFFFFFFFF.toInt())))
        assertEquals(Triple(l, l, l), rgb(PaperInversion.invert(0xFF000000.toInt())))
        // greys stay grey
        val (r, g, b) = rgb(PaperInversion.invert(0xFF808080.toInt()))
        assertTrue(r == g && g == b, "$r $g $b")
    }

    @Test
    fun alphaIsKept() {
        assertEquals(0x55, PaperInversion.invert(0x55FFD54F) ushr 24)
        assertEquals(0, PaperInversion.invert(0x00FFFFFF) ushr 24)
    }

    @Test
    fun huesAreKept() {
        // blue ink stays blue, red stays red, only lighter
        val (br, bg, bb) = rgb(PaperInversion.invert(0xFF1E5BD8.toInt()))
        assertTrue(bb > br && bb > bg, "blue: $br $bg $bb")
        val (rr, rg, rb) = rgb(PaperInversion.invert(0xFFD23C3C.toInt()))
        assertTrue(rr > rg && rr > rb, "red: $rr $rg $rb")
    }

    @Test
    fun theMatrixIsWhatInvertComputes() {
        val m = PaperInversion.MATRIX
        assertEquals(20, m.size)
        assertEquals(1f, m[18], "alpha passes through")
        for (r in 0 until 3) assertEquals(PaperInversion.LIGHT.toFloat(), m[r * 5 + 4])
    }

    @Test
    fun invertedPaperOfEveryStyleIsDarkAndInkReadableOnIt() {
        for (s in AppStyle.entries) for (dark in listOf(false, true)) {
            val t = appTokens(s, dark)
            val paper = Color(PaperInversion.invert(t.page.paper.toArgb()))
            assertTrue(relativeLuminance(paper) < 0.05, "$s $dark paper ${relativeLuminance(paper)}")
            for (ink in ToolSelection.PALETTE.take(4)) {
                val c = contrastRatio(Color(PaperInversion.invert(ink)), paper)
                assertTrue(c >= 3.0, "$s $dark ink %08x: %.2f".format(ink, c))
            }
        }
    }

    @Test
    fun onlyTheDarkThemeWithInvertedPaperInverts() {
        assertTrue(PaperInversion.applies(dark = true, paper = DarkPaper.INVERTED))
        assertFalse(PaperInversion.applies(dark = true, paper = DarkPaper.LIGHT))
        assertFalse(PaperInversion.applies(dark = false, paper = DarkPaper.INVERTED))
        assertEquals(DarkPaper.LIGHT, DarkPaper.of(""))
        assertEquals(DarkPaper.LIGHT, DarkPaper.of("SEPIA"))
        assertEquals(DarkPaper.INVERTED, DarkPaper.of("INVERTED"))
    }
}
