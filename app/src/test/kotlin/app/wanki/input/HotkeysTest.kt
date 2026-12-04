package app.wanki.input

import android.view.KeyEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HotkeysTest {
    private fun key(code: Int, ctrl: Boolean = false, shift: Boolean = false, alt: Boolean = false, inText: Boolean = false) =
        Hotkeys.of(code, ctrl, shift, alt, inText)

    @Test fun onThePage() {
        assertEquals(Hotkey.Undo, key(KeyEvent.KEYCODE_Z, ctrl = true))
        assertEquals(Hotkey.Redo, key(KeyEvent.KEYCODE_Z, ctrl = true, shift = true))
        assertEquals(Hotkey.Redo, key(KeyEvent.KEYCODE_Y, ctrl = true))
        assertEquals(Hotkey.Search, key(KeyEvent.KEYCODE_F, ctrl = true))
        assertEquals(Hotkey.NewPage, key(KeyEvent.KEYCODE_N, ctrl = true))
        assertEquals(Hotkey.NewEntry, key(KeyEvent.KEYCODE_N, ctrl = true, shift = true))
        assertEquals(Hotkey.PageUp, key(KeyEvent.KEYCODE_PAGE_UP))
        assertEquals(Hotkey.PageDown, key(KeyEvent.KEYCODE_PAGE_DOWN))
        assertEquals(Hotkey.Help, key(KeyEvent.KEYCODE_SLASH, ctrl = true))
        assertEquals(Hotkey.Escape, key(KeyEvent.KEYCODE_ESCAPE))
    }

    @Test fun tools() {
        assertEquals(Hotkey.Tool(1), key(KeyEvent.KEYCODE_1))
        assertEquals(Hotkey.Tool(7), key(KeyEvent.KEYCODE_7))
        assertEquals(Hotkey.Tool(3), key(KeyEvent.KEYCODE_NUMPAD_3))
        assertNull(key(KeyEvent.KEYCODE_8))
        assertNull(key(KeyEvent.KEYCODE_0))
        assertNull(key(KeyEvent.KEYCODE_1, shift = true))
        assertNull(key(KeyEvent.KEYCODE_1, inText = true), "a digit types in a text block")
    }

    @Test fun inAText() {
        assertEquals(Hotkey.Bold, key(KeyEvent.KEYCODE_B, ctrl = true, inText = true))
        assertEquals(Hotkey.Italic, key(KeyEvent.KEYCODE_I, ctrl = true, inText = true))
        assertEquals(Hotkey.Underline, key(KeyEvent.KEYCODE_U, ctrl = true, inText = true))
        assertEquals(Hotkey.Strike, key(KeyEvent.KEYCODE_X, ctrl = true, shift = true, inText = true))
        assertEquals(Hotkey.Indent, key(KeyEvent.KEYCODE_TAB, inText = true))
        assertEquals(Hotkey.Outdent, key(KeyEvent.KEYCODE_TAB, shift = true, inText = true))
        assertEquals(Hotkey.Escape, key(KeyEvent.KEYCODE_ESCAPE, inText = true))
        assertEquals(Hotkey.Search, key(KeyEvent.KEYCODE_F, ctrl = true, inText = true))
        // the field's own undo, cursor keys and cut
        assertNull(key(KeyEvent.KEYCODE_Z, ctrl = true, inText = true))
        assertNull(key(KeyEvent.KEYCODE_PAGE_DOWN, inText = true))
        assertNull(key(KeyEvent.KEYCODE_X, ctrl = true, inText = true))
        assertNull(key(KeyEvent.KEYCODE_B, ctrl = true), "nothing to make bold outside a text")
        assertNull(key(KeyEvent.KEYCODE_TAB))
    }

    @Test fun altIsLeftAlone() = assertNull(key(KeyEvent.KEYCODE_Z, ctrl = true, alt = true))
}
