package app.wanki.input

import app.wanki.data.PageEntity
import app.wanki.data.PageSize
import app.wanki.ui.common.PageGeometry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CropBoxTest {
    private val start = CropBox.start(1000f, 800f)

    @Test
    fun theFrameStartsInsideThePhoto() {
        assertEquals(CropBox(50f, 40f, 950f, 760f, 1000f, 800f), start)
        assertFalse(start.whole)
        assertTrue(CropBox(0f, 0f, 1000f, 800f, 1000f, 800f).whole)
    }

    @Test
    fun cornersAndTheInsideAreHandles() {
        assertEquals(CropBox.Handle.TOP_LEFT, start.handleAt(60f, 50f, 30f))
        assertEquals(CropBox.Handle.BOTTOM_RIGHT, start.handleAt(940f, 770f, 30f))
        assertEquals(CropBox.Handle.MOVE, start.handleAt(500f, 400f, 30f))
        assertNull(start.handleAt(10f, 10f, 30f))
    }

    @Test
    fun dragsStayInsideThePhotoAndKeepAMinimumSize() {
        val moved = start.drag(CropBox.Handle.MOVE, -500f, 100f)
        assertEquals(CropBox(0f, 80f, 900f, 800f, 1000f, 800f), moved)
        val corner = start.drag(CropBox.Handle.TOP_LEFT, 2000f, 2000f)
        assertEquals(950f - CropBox.MIN_SIDE, corner.left, 0.01f)
        assertEquals(760f - CropBox.MIN_SIDE, corner.top, 0.01f)
        val out = start.drag(CropBox.Handle.BOTTOM_RIGHT, 500f, 500f)
        assertEquals(1000f, out.right, 0.01f)
        assertEquals(800f, out.bottom, 0.01f)
    }

    @Test
    fun thePixelsToCutAreWholeAndInside() {
        assertArrayEquals(intArrayOf(50, 40, 900, 720), start.pixels())
        assertArrayEquals(intArrayOf(0, 0, 1000, 800), CropBox(-3f, -2f, 1003f, 802f, 1000f, 800f).pixels())
    }

    @Test
    fun marginsGrowInStepsUpToTheirLimit() {
        assertEquals(PageMargins.STEP, PageMargins.grown(0f))
        assertEquals(PageMargins.MAX, PageMargins.grown(PageMargins.MAX - 10f))
        assertNull(PageMargins.grown(PageMargins.MAX))
        assertFalse(PageMargins.canGrowBottom(endless = true, current = 0f))
        assertTrue(PageMargins.canGrowBottom(endless = false, current = 0f))
        assertTrue(PageMargins.canGrowRight(0f))
    }

    @Test
    fun aPageWithMarginsIsLargerButItsBackgroundBoxStays() {
        val page = PageEntity(notebookId = "n", pageIndex = 0, template = "BLANK", marginRight = 350f, marginBottom = 700f)
        assertEquals(1350f, PageGeometry.size(page).width, 0.01f)
        assertEquals(2114f, PageGeometry.size(page).height, 0.01f)
        assertEquals(PageGeometry.BOUNDS, PageGeometry.base(false))
        val wide = page.copy(landscape = true)
        assertEquals(1764f, PageGeometry.bounds(wide).right, 0.01f)
        // an endless sheet takes only the margin at the right
        assertEquals(1414f, PageGeometry.size(page, PageSize.ENDLESS).height, 0.01f)
        assertEquals(1350f, PageGeometry.size(page, PageSize.ENDLESS).width, 0.01f)
        assertTrue(page.hasMargins)
        assertFalse(page.copy(marginRight = 0f, marginBottom = 0f).hasMargins)
    }
}
