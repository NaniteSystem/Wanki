package app.wanki.ui.notebooks

import android.app.Activity
import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.wanki.input.Hotkey
import app.wanki.input.Hotkeys
import app.wanki.ui.common.AppDialog

/**
 * The keys of a physical keyboard ([Hotkeys]) for the page screen on display. A text block being typed takes its keys
 * (formatting, Tab, Esc) before its field would type them ([beforeFocus]); every other key goes to the focused view first and
 * comes here only when nobody took it ([afterFocus]), so fields of the screen (the correction of a recognised line, search) keep
 * their digits, Page Up/Down and Ctrl+Z/Y. Main thread.
 */
object PageKeys {
    private var handler: ((Hotkey) -> Boolean)? = null

    internal fun put(h: (Hotkey) -> Boolean) { handler = h }

    internal fun remove(h: (Hotkey) -> Boolean) { if (handler === h) handler = null }

    /**
     * A key event of [activity]'s window: a text block's keys first, then the window's views ([window], the activity's own
     * dispatch), then what nobody took. True when someone took it.
     */
    fun dispatch(activity: Activity, e: KeyEvent, window: (KeyEvent) -> Boolean): Boolean =
        beforeFocus(e) || window(e) || afterFocus(e, activity.currentFocus?.onCheckIsTextEditor() == true)

    /** Before the focused view: true when the text block with the focus gave the key to the page. */
    fun beforeFocus(e: KeyEvent): Boolean {
        if (e.action != KeyEvent.ACTION_DOWN || RichEditors.current?.focused != true) return false
        val h = handler ?: return false
        val key = Hotkeys.of(e.keyCode, e.isCtrlPressed, e.isShiftPressed, e.isAltPressed, inText = true) ?: return false
        return h(key)
    }

    /**
     * A key the focused view did not take; [textField]: the focus is in a field that takes text (whose typing keys are left to it).
     * True when the page took it.
     */
    fun afterFocus(e: KeyEvent, textField: Boolean): Boolean {
        if (e.action != KeyEvent.ACTION_DOWN) return false
        val h = handler ?: return false
        val inText = textField || RichEditors.current?.focused == true
        val key = Hotkeys.of(e.keyCode, e.isCtrlPressed, e.isShiftPressed, e.isAltPressed, inText) ?: return false
        return h(key)
    }
}

/** «Клавиши» (Ctrl+/): what the keys of a physical keyboard do. */
@Composable
internal fun HotkeysDialog(onDismiss: () -> Unit) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Клавиши") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("hotkeys-help"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Hotkeys.help.forEach { (keys, what) ->
                    Row {
                        Text(keys, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(150.dp))
                        Text(what, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}
