package app.wanki.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * «Режим фокуса»: only the paper is left — no system bars (`MainActivity`), no navigation rail (`MainShell`), no header
 * or panels (the page screen, which turns it on and off).
 */
class FocusMode(on: Boolean = false) {
    var on by mutableStateOf(on)

    companion object {
        val Saver: Saver<FocusMode, Boolean> = Saver(save = { it.on }, restore = { FocusMode(it) })
    }
}

val LocalFocusMode = staticCompositionLocalOf { FocusMode() }
