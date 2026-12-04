package app.wanki.input

import android.view.KeyEvent

/** What a key of a physical keyboard does on a page screen. */
sealed interface Hotkey {
    data object Undo : Hotkey
    data object Redo : Hotkey
    data object Search : Hotkey
    data object NewPage : Hotkey
    data object NewEntry : Hotkey
    data object PageUp : Hotkey
    data object PageDown : Hotkey
    data object Help : Hotkey
    /** Leaves the text block being typed in (or drops the selection). */
    data object Escape : Hotkey
    /** The [n]-th tool of the toolbar (1-based). */
    data class Tool(val n: Int) : Hotkey
    // in a text block
    data object Bold : Hotkey
    data object Italic : Hotkey
    data object Underline : Hotkey
    data object Strike : Hotkey
    data object Indent : Hotkey
    data object Outdent : Hotkey
}

/**
 * The keyboard shortcuts of page screens. Pure: key codes are `KeyEvent.KEYCODE_*`. With the focus in a text block or another field
 * ([inText]) the keys that type or move the cursor there (digits, Page Up/Down, Ctrl+Z/Y — the field's own undo) are left to it.
 */
object Hotkeys {
    const val TOOLS = 7

    fun of(keyCode: Int, ctrl: Boolean, shift: Boolean, alt: Boolean, inText: Boolean): Hotkey? {
        if (alt) return null
        if (ctrl) return when (keyCode) {
            KeyEvent.KEYCODE_Z -> if (inText) null else if (shift) Hotkey.Redo else Hotkey.Undo
            KeyEvent.KEYCODE_Y -> if (inText) null else Hotkey.Redo
            KeyEvent.KEYCODE_F -> Hotkey.Search
            KeyEvent.KEYCODE_N -> if (shift) Hotkey.NewEntry else Hotkey.NewPage
            KeyEvent.KEYCODE_SLASH -> Hotkey.Help
            KeyEvent.KEYCODE_B -> if (inText) Hotkey.Bold else null
            KeyEvent.KEYCODE_I -> if (inText) Hotkey.Italic else null
            KeyEvent.KEYCODE_U -> if (inText) Hotkey.Underline else null
            KeyEvent.KEYCODE_X -> if (inText && shift) Hotkey.Strike else null
            else -> null
        }
        return when (keyCode) {
            KeyEvent.KEYCODE_ESCAPE -> Hotkey.Escape
            KeyEvent.KEYCODE_TAB -> if (inText) (if (shift) Hotkey.Outdent else Hotkey.Indent) else null
            KeyEvent.KEYCODE_PAGE_UP -> if (inText) null else Hotkey.PageUp
            KeyEvent.KEYCODE_PAGE_DOWN -> if (inText) null else Hotkey.PageDown
            else -> if (inText || shift) null else toolNumber(keyCode)?.let { Hotkey.Tool(it) }
        }
    }

    private fun toolNumber(keyCode: Int): Int? = when (keyCode) {
        in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_7 -> keyCode - KeyEvent.KEYCODE_1 + 1
        in KeyEvent.KEYCODE_NUMPAD_1..KeyEvent.KEYCODE_NUMPAD_7 -> keyCode - KeyEvent.KEYCODE_NUMPAD_1 + 1
        else -> null
    }

    /** The help window's rows: keys and what they do. */
    val help: List<Pair<String, String>> = listOf(
        "Ctrl+Z" to "Отменить",
        "Ctrl+Y, Ctrl+Shift+Z" to "Повторить",
        "Ctrl+F" to "Поиск",
        "Ctrl+N" to "Новая страница",
        "Ctrl+Shift+N" to "Новая запись",
        "PgUp / PgDn" to "Предыдущая / следующая страница",
        "1–$TOOLS" to "Инструменты панели по порядку (вне текста)",
        "Ctrl+B / I / U" to "Жирный / курсив / подчёркнутый (в тексте)",
        "Ctrl+Shift+X" to "Зачёркнутый (в тексте)",
        "Tab / Shift+Tab" to "Отступ больше / меньше (в тексте)",
        "Esc" to "Выйти из текстового блока, снять выделение",
        "Ctrl+/" to "Эта справка",
    )
}
