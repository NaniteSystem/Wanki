package app.wanki.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import app.wanki.graph

val LocalAppTokens = staticCompositionLocalOf { appTokens(AppStyle.DEFAULT, dark = false) }

/** The current style's tokens; colours, type and shapes are also in [MaterialTheme]. */
object AppTheme {
    val tokens: AppTokens
        @Composable @ReadOnlyComposable get() = LocalAppTokens.current
}

/** The style chosen in settings. */
@Composable
fun currentStyle(): AppStyle = AppStyle.of(LocalContext.current.graph.settings.style)

/** Whether [style] is shown dark: the mode chosen in settings (system, light, dark), or the style's own until one is chosen. */
@Composable
fun isDarkTheme(style: AppStyle = currentStyle()): Boolean =
    ThemeMode.resolve(LocalContext.current.graph.settings.theme, style).isDark(isSystemInDarkTheme())

private fun wallpaperScheme(context: Context, dark: Boolean): ColorScheme? = when {
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> null
    dark -> dynamicDarkColorScheme(context)
    else -> dynamicLightColorScheme(context)
}

/** The tokens of [style], with the wallpaper's colours where the style uses them (Android 12+). */
@Composable
fun rememberAppTokens(style: AppStyle, dark: Boolean): AppTokens {
    val context = LocalContext.current
    // a new wallpaper arrives as a configuration change
    val configuration = LocalConfiguration.current
    return remember(style, dark, context, configuration) {
        appTokens(style, dark, if (style == AppStyle.EXPRESSIVE) wallpaperScheme(context, dark) else null)
    }
}

/** The app's theme in the style and mode chosen in settings; a change applies at once. */
@Composable
fun WankiTheme(tokens: AppTokens = currentStyle().let { rememberAppTokens(it, isDarkTheme(it)) }, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAppTokens provides tokens) {
        MaterialTheme(colorScheme = tokens.colors, typography = tokens.typography, shapes = tokens.shapes, content = content)
    }
}

/** Pages are drawn inverted ([PaperInversion]): the dark theme with «Инвертированная» paper chosen in settings. */
@Composable
fun paperInverted(): Boolean = PaperInversion.applies(AppTheme.tokens.dark, DarkPaper.of(LocalContext.current.graph.settings.darkPaper))

private val inversionPaint = Paint().apply { colorFilter = ColorFilter.colorMatrix(ColorMatrix(PaperInversion.MATRIX)) }

/** Draws the content (children too) through [PaperInversion.MATRIX] when [on]; what is transparent stays transparent. */
fun Modifier.invertedPaper(on: Boolean): Modifier = if (!on) this else drawWithContent {
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(Offset.Zero, size), inversionPaint)
        drawContent()
        canvas.restore()
    }
}

/**
 * The paint of pages drawn under [invertedPaper]: no desk (the screen puts it behind the inverted layer, so it shows as the
 * style's), no shadow or outline (they would turn into a glow).
 */
fun PagePaint.underInversion(): PagePaint = copy(desk = Color.Transparent, shadow = Color.Transparent, edge = Color.Unspecified)
