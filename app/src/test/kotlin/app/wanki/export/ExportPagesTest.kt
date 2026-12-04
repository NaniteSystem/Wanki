package app.wanki.export

import app.wanki.data.PageEntity
import app.wanki.data.PageObjectKind
import app.wanki.data.PageSize
import app.wanki.ui.common.PageGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportPagesTest {
    // a notebook in reading order: section s1 (entries e1: 3 pages, e2: 2 pages), section s2 (entry e3: 1 page)
    private val pages = listOf(
        PageRef("a1", "e1", "s1"), PageRef("a2", "e1", "s1"), PageRef("a3", "e1", "s1"),
        PageRef("b1", "e2", "s1"), PageRef("b2", "e2", "s1"),
        PageRef("c1", "e3", "s2"),
    )

    private fun ids(list: List<PageRef>) = list.map { it.id }

    @Test
    fun eachRangeTakesItsPagesInTheNotebooksOrder() {
        val current = pages[3]
        assertEquals(listOf("b1"), ids(ExportPages.pick(ExportRange.PAGE, current, pages)))
        assertEquals(listOf("b1", "b2"), ids(ExportPages.pick(ExportRange.ENTRY, current, pages)))
        assertEquals(listOf("a1", "a2", "a3", "b1", "b2"), ids(ExportPages.pick(ExportRange.SECTION, current, pages)))
        assertEquals(ids(pages), ids(ExportPages.pick(ExportRange.NOTEBOOK, current, pages)))
        // picked in any order, exported in the notebook's
        assertEquals(listOf("a2", "c1"), ids(ExportPages.pick(ExportRange.SELECTED, current, pages, setOf("c1", "a2", "gone"))))
    }

    @Test
    fun aPageWithoutEntryHasTheEntryAndSectionToItself() {
        val day = PageRef("d", null, null)
        assertEquals(listOf("d"), ids(ExportPages.pick(ExportRange.ENTRY, day, listOf(day))))
        assertEquals(listOf("d"), ids(ExportPages.pick(ExportRange.SECTION, day, listOf(day))))
        assertEquals(listOf("d"), ids(ExportPages.pick(ExportRange.NOTEBOOK, day, emptyList())))
    }

    @Test
    fun pageNumbersAreReadAsTheScreenNumbersThem() {
        assertEquals(listOf(0, 1, 2, 4), ExportPages.parseRanges("1-3, 5", 6))
        assertEquals(listOf(1, 2, 3, 7, 8, 9), ExportPages.parseRanges("8 – 10; 4–2", 10))
        assertEquals(listOf(0, 1), ExportPages.parseRanges("2 1 2", 3))
        assertNull(ExportPages.parseRanges("", 3))
        assertNull(ExportPages.parseRanges("0", 3))
        assertNull(ExportPages.parseRanges("2-4", 3))
        assertNull(ExportPages.parseRanges("1-2-3", 3))
        assertNull(ExportPages.parseRanges("одна", 3))
    }

    @Test
    fun indexesAreWrittenBackAsRanges() {
        assertEquals("1-3, 5", ExportPages.formatRanges(listOf(4, 0, 2, 1)))
        assertEquals("2", ExportPages.formatRanges(listOf(1)))
        assertEquals("", ExportPages.formatRanges(emptyList()))
        assertEquals(listOf(0, 1, 2, 4), ExportPages.parseRanges(ExportPages.formatRanges(listOf(0, 1, 2, 4)), 5))
    }

    @Test
    fun picturesOfOneExportAreNumbered() {
        assertEquals("Матан.png", ExportPages.pictureName("Матан", 0, 1, "png"))
        assertEquals("Матан 03.jpg", ExportPages.pictureName("Матан", 2, 12, "jpg"))
    }

    @Test
    fun onlyMarksLeavesEverythingButTheInkOut() {
        val all = ExportLayers.ALL
        assertTrue(all.drawBackground && all.drawTexts && all.drawPictures && all.drawPaper)
        assertTrue(all.takes(PageObjectKind.TEXT) && all.takes(PageObjectKind.IMAGE))
        assertFalse("tape is never exported", all.takes(PageObjectKind.MASK))
        val marks = ExportLayers(onlyMarks = true)
        assertFalse(marks.drawBackground || marks.drawTexts || marks.drawPictures || marks.drawPaper)
        val noBackground = ExportLayers(background = false)
        assertFalse(noBackground.drawBackground)
        assertTrue(noBackground.drawPaper && noBackground.drawTexts)
        assertFalse(ExportLayers(pictures = false).takes(PageObjectKind.IMAGE))
        assertTrue(ExportFormat.PDF.isPdf && ExportFormat.PDF_OUTLINE.isPdf && !ExportFormat.PNG.isPdf)
    }

    @Test
    fun marginsGrowTheExportedSheetAtTheSameScale() {
        val page = PageEntity(notebookId = "n", pageIndex = 0, template = "BLANK", marginRight = 500f)
        val world = PageGeometry.size(page, PageSize.A4)
        assertEquals(1500f, world.width, 0.01f)
        assertEquals(893 to 842, PdfGeometry.sheetPoints(PageSize.A4, page, world))
        val plain = page.copy(marginRight = 0f)
        assertEquals(595 to 842, PdfGeometry.sheetPoints(PageSize.A4, plain, PageGeometry.size(plain, PageSize.A4)))
        assertEquals(0.595f, PdfGeometry.pointsPerUnit(PageSize.A4, false), 1e-4f)
    }
}
