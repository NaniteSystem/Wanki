package app.wanki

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
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding()) { MainShell() }
                }
            }
        }
    }

    /** Tile bitmaps are a cache: give their memory back when the system asks. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        InkTiles.trimAll()
    }
}
