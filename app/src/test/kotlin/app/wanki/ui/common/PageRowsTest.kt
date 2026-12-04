package app.wanki.ui.common

import app.wanki.data.PageTemplate
import app.wanki.ink.ZoomFrame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PageRowsTest {
    @Test
    fun everyPaperCanBeWrittenOn() {
        for (t in PageTemplate.entries) for ((w, h) in listOf(1000f to 1414f, 1414f to 1000f)) {
            val r = PageRows.of(t, w)
            assertTrue(r.pitch in 30f..200f, "$t: ${r.pitch}")
            assertTrue(r.left >= 0f && r.right <= w && r.right - r.left > 600f, "$t")
            val area = r.area(h)
            val f = ZoomFrame.at(null, r.first, 320f, 100f, area, r.first)
            assertEquals(if (r.rtl) r.right else r.left, if (r.rtl) f.right else f.left, 0.01f, "$t")
            assertEquals(f.top + r.pitch, assertNotNull(ZoomFrame.newLine(f, area)).top, 0.01f, "$t")
        }
    }

    @Test
    fun theLinesOfThePaper() {
        assertEquals(56f, PageRows.of(PageTemplate.LINED, 1000f).pitch)
        assertEquals(120f, PageRows.of(PageTemplate.CORNELL, 1000f).first)
        assertEquals(50f, PageRows.of(PageTemplate.GRID, 1000f).pitch)
        assertEquals(84f, PageRows.of(PageTemplate.ARABIC, 1000f).pitch)
        assertTrue(PageRows.of(PageTemplate.ARABIC, 1000f).rtl && PageRows.of(PageTemplate.LINED_RTL, 1000f).rtl)
        assertEquals(115f, PageRows.of(PageTemplate.TIANZIGE, 1000f).pitch)
    }
}
