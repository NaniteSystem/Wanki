package app.wanki.ui.notebooks

import app.wanki.ink.InkRect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SnapshotAreaTest {
    private val sheet = InkRect(0f, 0f, 1000f, 1414f)

    @Test
    fun aroundTheSelectionWithinTheSheet() {
        assertEquals(InkRect(92f, 92f, 208f, 158f), snapshotArea(InkRect(100f, 100f, 200f, 150f), sheet))
        assertEquals(InkRect(0f, 0f, 58f, 58f), snapshotArea(InkRect(-20f, 2f, 50f, 50f), sheet))
        assertNull(snapshotArea(InkRect(1100f, 0f, 1200f, 50f), sheet))
        // a straight line has an area too
        assertEquals(16f, snapshotArea(InkRect(100f, 100f, 200f, 100f), sheet)!!.height)
        assertEquals(InkRect(-58f, -8f, 8f, 8f), snapshotArea(InkRect(-50f, 0f, 0f, 0f), null))
    }
}
