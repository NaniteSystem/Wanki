package app.wanki.ui.notebooks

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
 * The keys of a physical keyboard ([Hotkeys]) go to the page screen on display, whatever has the focus (the activity
 * hands every key here first). With the focus in a text block, the keys that type there are left to it. Main thread.
 */
object PageKeys {
    private var handler: ((Hotkey) -> Boolean)? = null

    internal fun put(h: (Hotkey) -> Boolean) { handler = h }

    internal fun remove(h: (Hotkey) -> Boolean) { if (handler === h) handler = null }

    /** True when the page took the key. */
    fun onKey(e: KeyEvent): Boolean {
        if (e.action != KeyEvent.ACTION_DOWN) return false
        val h = handler ?: return false
        val inText = RichEditors.current?.focused == true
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
