package app.wanki.ink

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ZoomFrameTest {
    private val area = ZoomFrame.Area(100f, 960f, 0f, 1414f, 56f)
    private val rtl = ZoomFrame.Area(40f, 900f, 0f, 1414f, 56f, rtl = true)
    private fun ink(l: Float, r: Float, y: Float = 150f) = InkRect(l, y, r, y + 20f)
    private val first = ZoomFrame.at(null, 170f, 300f, 100f, area, 120f)

    @Test
    fun startsOnTheNearestLine() {
        assertEquals(100f, first.left)
        assertEquals(400f, first.right)
        // the line at 176 is in the lower part of the frame
        assertEquals(176f - 62f, first.top, 0.01f)
        assertEquals(350f, ZoomFrame.at(500f, 170f, 300f, 100f, area, 120f).left)
        assertEquals(600f, ZoomFrame.at(null, 170f, 300f, 100f, rtl, 120f).left)
        // above the first line
        assertEquals(58f, ZoomFrame.at(null, 0f, 300f, 100f, area, 120f).top, 0.01f)
    }

    @Test
    fun writingAtTheEndMovesItOn() {
        assertFalse(ZoomFrame.reaches(first, ink(120f, 300f), area))
        assertTrue(ZoomFrame.reaches(first, ink(280f, 330f), area))
        // written on the page outside the frame
        assertFalse(ZoomFrame.reaches(first, ink(280f, 330f, y = 900f), area))
        val next = ZoomFrame.advance(first, ink(280f, 350f), area)!!
        assertEquals(305f, next.left, 0.01f)
        assertEquals(first.top, next.top)
        assertEquals(300f, next.width, 0.01f)
    }

    @Test
    fun atTheEndOfTheLineComesTheNext() {
        var f = first
        f = ZoomFrame.advance(f, ink(300f, 700f), area)!!
        assertEquals(960f, ZoomFrame.advance(f, ink(700f, 950f), area)!!.right, 0.01f)
        val last = ZoomFrame.advance(f, ink(700f, 950f), area)!!
        // the last frame of a line is written to its edge
        assertFalse(ZoomFrame.reaches(last, ink(800f, 930f), area))
        assertTrue(ZoomFrame.reaches(last, ink(800f, 950f), area))
        val line = ZoomFrame.advance(last, ink(800f, 950f), area)!!
        assertEquals(100f, line.left)
        assertEquals(first.top + 56f, line.top, 0.01f)
    }

    @Test
    fun fromRightToLeft() {
        val f = ZoomFrame.at(null, 170f, 300f, 100f, rtl, 120f)
        assertFalse(ZoomFrame.reaches(f, ink(700f, 880f), rtl))
        assertTrue(ZoomFrame.reaches(f, ink(650f, 700f), rtl))
        val next = ZoomFrame.advance(f, ink(650f, 700f), rtl)!!
        assertEquals(395f, next.left, 0.01f)
        val end = ZoomFrame.advance(next, ink(40f, 100f), rtl)!!
        assertEquals(40f, end.left)
        assertEquals(900f, ZoomFrame.advance(end, ink(40f, 100f), rtl)!!.right)
        assertEquals(end.left + 180f, ZoomFrame.back(end, rtl).left, 0.01f)
    }

    @Test
    fun theLastLineOfThePage() {
        var f: InkRect? = first
        var n = 0
        while (f != null) {
            assertTrue(f.bottom <= 1414f)
            f = ZoomFrame.newLine(f, area)
            n++
        }
        assertTrue(n in 22..25, "$n lines")
    }

    @Test
    fun backGoesToTheLineAbove() {
        val second = ZoomFrame.newLine(first, area)!!
        val up = ZoomFrame.back(second, area)
        assertEquals(960f, up.right, 0.01f)
        assertEquals(first.top, up.top, 0.01f)
        assertEquals(780f, ZoomFrame.back(up, area).right, 0.01f)
        val top = first.copy(top = 0f, bottom = 100f)
        assertEquals(top, ZoomFrame.back(top, area))
    }

    @Test
    fun staysOnThePage() {
        assertEquals(960f, ZoomFrame.moved(first, 5000f, 0f, area).right)
        assertEquals(0f, ZoomFrame.moved(first, 0f, -5000f, area).top)
        val wide = ZoomFrame.resized(first, 2000f, area)
        assertEquals(100f, wide.left)
        val narrow = ZoomFrame.resized(first, 150f, area)
        assertEquals(50f, narrow.height, 0.01f)
        assertEquals(first.top + 62f, narrow.top + 31f, 0.01f)
        assertNull(ZoomFrame.newLine(first.copy(top = 1314f, bottom = 1414f), area))
    }
}
