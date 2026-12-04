package app.wanki

import android.content.Intent
import android.view.KeyEvent
import app.wanki.launch.Launch
import app.wanki.launch.LaunchRequest
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.wanki.input.PenKeys
import app.wanki.ui.notebooks.PageKeys
import app.wanki.ui.common.FocusMode
import app.wanki.ui.common.LocalFocusMode
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import app.wanki.input.InkTiles
import app.wanki.ui.MainShell
import app.wanki.ui.theme.WankiTheme
import app.wanki.ui.theme.currentStyle
import app.wanki.ui.theme.isDarkTheme
import app.wanki.ui.theme.rememberAppTokens

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // a shortcut, the tile or a notification: the shell carries it out (not again when the activity is made anew or the task
        // comes back from «Недавние» with the intent that began it)
        if (LaunchRequest.freshLaunch(savedInstanceState != null, intent?.flags ?: 0)) Launch.post(intent)
        enableEdgeToEdge()
        setContent {
            val style = currentStyle()
            val dark = isDarkTheme(style)
            val tokens = rememberAppTokens(style, dark)
            // status/navigation bar icons follow the app theme, which may differ from the system's; the scrim is its background
            val scrim = tokens.colors.background.copy(alpha = if (dark) 0.5f else 0.9f).toArgb()
            DisposableEffect(dark, scrim) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(scrim, scrim) { dark },
                )
                onDispose { }
            }
            WankiTheme(tokens) {
                val focus = rememberSaveable(saver = FocusMode.Saver) { FocusMode() }
                DisposableEffect(focus.on) {
                    val bars = WindowCompat.getInsetsController(window, window.decorView)
                    if (focus.on) {
                        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        bars.hide(WindowInsetsCompat.Type.systemBars())
                    } else bars.show(WindowInsetsCompat.Type.systemBars())
                    onDispose { }
                }
                Surface(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalFocusMode provides focus) {
                        Box(if (focus.on) Modifier else Modifier.safeDrawingPadding()) { MainShell() }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        Launch.post(intent)
    }

    /**
     * Some pens send their side button as a key, whatever has the focus. A page screen's keyboard shortcuts: those of a text block
     * being typed before its field, the rest only when the focused view (a field of the screen, say) did not take the key.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        PenKeys.onKey(event) || PageKeys.dispatch(this, event) { super.dispatchKeyEvent(it) }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) PenKeys.release()
    }

    /** Tile bitmaps are a cache: give their memory back when the system asks. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        InkTiles.trimAll()
    }
}
