package app.wanki.input

import kotlin.test.Test
import kotlin.test.assertEquals

class ToolSelectionCodecTest {
    @Test fun roundTripsMarker() {
        val t = ToolSelection(ToolKind.MARKER, 0xFF8E44AD.toInt(), 7f)
        assertEquals(t, ToolSelection.decode(t.encode()))
    }

    @Test fun opacityOfEachTool() {
        val t = ToolSelection(ToolKind.HIGHLIGHTER).withOpacity(0.25f).copy(kind = ToolKind.PEN).withOpacity(0.5f)
        assertEquals(t, ToolSelection.decode(t.encode()))
        assertEquals(0.5f, t.opacity)
        assertEquals(0.25f, t.copy(kind = ToolKind.HIGHLIGHTER).opacity)
        assertEquals(1f, t.copy(kind = ToolKind.MARKER).opacity)
        assertEquals(ToolSelection.MIN_OPACITY, t.withOpacity(0f).opacity)
    }

    @Test fun aToolStoredBeforeOpacitiesPaintsAsItDid() {
        val t = ToolSelection.decode("HIGHLIGHTER:${0xFF2E9E5B.toInt()}:4.0")
        assertEquals(0x662E9E5B, t.brush().color)
        assertEquals(0xFF2E9E5B.toInt(), t.copy(kind = ToolKind.PEN).brush().color)
    }

    @Test fun aColourIsForATool() {
        assertEquals(ToolKind.PEN, ToolSelection(ToolKind.ERASER).withColor(1).kind)
        assertEquals(ToolKind.HIGHLIGHTER, ToolSelection(ToolKind.HIGHLIGHTER).withColor(1).kind)
        assertEquals(ToolKind.TEXT, ToolSelection(ToolKind.TEXT).withColor(1).kind)
    }

    @Test fun badInputGivesDefault() {
        assertEquals(ToolSelection(), ToolSelection.decode(null))
        assertEquals(ToolSelection(), ToolSelection.decode(""))
        assertEquals(ToolSelection(), ToolSelection.decode("BOGUS:1:2"))
        assertEquals(ToolSelection(), ToolSelection.decode("PEN:x:2"))
    }

    @Test fun eraserAndLassoKeepColourAndSize() {
        for (k in listOf(ToolKind.ERASER, ToolKind.LASSO)) {
            val t = ToolSelection(k, 0xFFD23C3C.toInt(), 2.5f)
            assertEquals(t, ToolSelection.decode(t.encode()))
        }
    }

    @Test fun paletteAndSizes() {
        assertEquals(8, ToolSelection.PALETTE.size)
        assertEquals(listOf(1.5f, 2.5f, 4f, 7f, 11f), ToolSelection.SIZES)
    }
}
