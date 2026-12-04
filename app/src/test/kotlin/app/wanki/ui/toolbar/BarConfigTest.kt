package app.wanki.ui.toolbar

import app.wanki.input.ToolSelection
import kotlin.test.Test
import kotlin.test.assertEquals

class BarConfigTest {
    @Test fun everythingIsOnItAtFirst() {
        assertEquals(BarItem.entries, BarConfig.decode("").shown)
        assertEquals(BarItem.entries - BarItem.TEXT - BarItem.MASK - BarItem.ZOOM, BarConfig().items(objects = false))
    }

    @Test fun orderAndHiddenItemsAreStored() {
        val c = BarConfig().move(0, 3).show(BarItem.MARKER, false)
        assertEquals(listOf(BarItem.MARKER, BarItem.HIGHLIGHTER, BarItem.ERASER, BarItem.PEN), c.order.take(4))
        assertEquals(BarItem.HIGHLIGHTER, c.shown.first())
        assertEquals(c, BarConfig.decode(c.encode()))
        assertEquals(BarConfig().order, c.show(BarItem.MARKER, true).move(3, 0).order)
    }

    @Test fun anotherVersionsItems() {
        val c = BarConfig.decode("UNDO,LASER,-PEN,PEN,ERASER")
        assertEquals(listOf(BarItem.UNDO, BarItem.PEN, BarItem.ERASER), c.order.take(3))
        assertEquals(BarItem.entries.toSet(), c.order.toSet())
        assertEquals(setOf(BarItem.PEN), c.hidden)
    }

    @Test fun theLastToolStays() {
        var c = BarConfig()
        for (i in BarItem.entries) c = c.show(i, false)
        // one a board has too
        assertEquals(1, c.items(objects = false).count { it.tool != null })
        assertEquals(1, BarConfig.decode(BarItem.entries.joinToString(",") { "-$it" }).items(objects = false).size)
    }

    @Test fun movesOutOfTheListDoNothing() = assertEquals(BarConfig(), BarConfig().move(0, 99))

    @Test fun quickColors() {
        assertEquals(QuickColors.Default, QuickColors.decode(QuickColors.encode(QuickColors.Default)))
        assertEquals(QuickColors.Default, QuickColors.decode("1,2"))
        assertEquals(QuickColors.Default, QuickColors.decode("1,2,x"))
        var c = QuickColors.Default
        c = QuickColors.more(QuickColors.more(c))
        assertEquals(QuickColors.MAX, c.size)
        assertEquals(c.size, c.toSet().size)
        assertEquals(c, QuickColors.decode(QuickColors.encode(c)))
        repeat(5) { c = QuickColors.fewer(c) }
        assertEquals(QuickColors.Default.take(QuickColors.MIN), c)
        assertEquals(ToolSelection.PALETTE[7], QuickColors.replace(c, 1, ToolSelection.PALETTE[7])[1])
    }
}
