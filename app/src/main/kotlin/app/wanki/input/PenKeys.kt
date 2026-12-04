package app.wanki.input

import android.view.KeyEvent

/** The side button of pens that send it as a key: given to the canvas on screen. Main thread. */
object PenKeys {
    private var handler: InkInputHandler? = null

    internal fun put(h: InkInputHandler) {
        if (handler !== h) release()
        handler = h
    }

    internal fun remove(h: InkInputHandler) {
        if (handler !== h) return
        release()
        handler = null
    }

    /** The window lost the focus (the button may have opened something of the system's): the key's release goes elsewhere. */
    fun release() { handler?.releaseButtonKey() }

    /** True when the canvas took the key. */
    fun onKey(e: KeyEvent): Boolean {
        if (e.keyCode != KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY && e.keyCode != KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY) return false
        val h = handler ?: return false
        return when (e.action) {
            KeyEvent.ACTION_DOWN -> h.onButtonKey(true, e.eventTime)
            KeyEvent.ACTION_UP -> h.onButtonKey(false, e.eventTime)
            else -> false
        }
    }
}
