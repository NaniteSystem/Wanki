package app.wanki.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Gaps, from between icons ([xs]) to between sections ([xl]); [l] is the screen margin. */
@Immutable
data class AppSpacing(val xs: Dp, val s: Dp, val m: Dp, val l: Dp, val xl: Dp)

/** [hairline] outlines cards, bars, menus and dialogs (0 = no outline), [focus] the chosen one; shadows by kind of surface. */
@Immutable
data class AppLines(val hairline: Dp, val focus: Dp, val cardShadow: Dp, val barShadow: Dp, val menuShadow: Dp)

/**
 * The page on its desk. [desk]: around the sheet; [paper]: a sheet's default paper, light in both modes because ink
 * colours are chosen for light paper; [shadow]: one of its three layers; [edge]: the sheet's outline (Unspecified =
 * none); [highlight]: lines a search matched.
 */
@Immutable
data class PagePaint(val desk: Color, val paper: Color, val shadow: Color, val edge: Color, val highlight: Color = Color(0x55FFD54F)) {
    companion object {
        /** What is drawn apart from a theme: PDF files, tests. */
        val Neutral = PagePaint(desk = Color(0xFFE6E3DC), paper = Color(0xFFFFFEFA), shadow = Color(0x0E000000), edge = Color.Unspecified)
    }
}

/** Colours with a fixed meaning: card counts (new, learning, due, suspended) and results; readable as text on cards and screens. */
@Immutable
data class StatusColors(
    val new: Color, val learn: Color, val due: Color, val suspended: Color,
    val ok: Color, val wrong: Color, val warning: Color, val info: Color,
)

/** Everything a style defines for one mode. [accent] and [accent2] are the style's signature colours, for fills and icons. */
@Immutable
data class AppTokens(
    val style: AppStyle,
    val dark: Boolean,
    val colors: ColorScheme,
    val typography: Typography,
    val shapes: Shapes,
    val spacing: AppSpacing,
    val lines: AppLines,
    val page: PagePaint,
    val status: StatusColors,
    val accent: Color,
    val accent2: Color,
) {
    /** The outline of cards, bars, menus and dialogs; null when the style has none. */
    val border: BorderStroke? get() = if (lines.hairline > 0.dp) BorderStroke(lines.hairline, colors.outlineVariant) else null
}

private val LightStatus = StatusColors(
    new = Color(0xFF1B52C4), learn = Color(0xFFAD2F22), due = Color(0xFF1B6B3C), suspended = Color(0xFF6A5C1E),
    ok = Color(0xFF1B6B3C), wrong = Color(0xFFB92B2B), warning = Color(0xFF8A4B00), info = Color(0xFF1B52C4),
)
private val DarkStatus = StatusColors(
    new = Color(0xFF8AB4F8), learn = Color(0xFFFF9A8F), due = Color(0xFF6FD39A), suspended = Color(0xFFD6C88A),
    ok = Color(0xFF6FD39A), wrong = Color(0xFFFF8F8F), warning = Color(0xFFFBBF24), info = Color(0xFF8AB4F8),
)

private val Regular = AppSpacing(4.dp, 8.dp, 12.dp, 16.dp, 24.dp)
private val Dense = AppSpacing(2.dp, 6.dp, 8.dp, 12.dp, 16.dp)
private val Roomy = AppSpacing(4.dp, 10.dp, 14.dp, 18.dp, 28.dp)

private fun spacingOf(style: AppStyle) = when (style) {
    AppStyle.MINIMAL, AppStyle.PAPER -> Regular
    AppStyle.STUDIO -> Dense
    AppStyle.EXPRESSIVE -> Roomy
}

private fun linesOf(style: AppStyle) = when (style) {
    AppStyle.MINIMAL -> AppLines(hairline = 1.dp, focus = 2.dp, cardShadow = 1.dp, barShadow = 2.dp, menuShadow = 6.dp)
    AppStyle.STUDIO -> AppLines(hairline = 1.dp, focus = 1.5.dp, cardShadow = 0.dp, barShadow = 0.dp, menuShadow = 8.dp)
    AppStyle.PAPER -> AppLines(hairline = 0.dp, focus = 2.dp, cardShadow = 1.dp, barShadow = 1.dp, menuShadow = 4.dp)
    AppStyle.EXPRESSIVE -> AppLines(hairline = 0.dp, focus = 3.dp, cardShadow = 0.dp, barShadow = 0.dp, menuShadow = 3.dp)
}

private fun pageOf(style: AppStyle, dark: Boolean): PagePaint = when (style) {
    AppStyle.MINIMAL ->
        if (dark) PagePaint(Color(0xFF131314), Color(0xFFFFFFFF), Color(0x30000000), Color.Unspecified)
        else PagePaint(Color(0xFFECECF0), Color(0xFFFFFFFF), Color(0x08000000), Color(0xFFE0E0E6))
    AppStyle.STUDIO ->
        if (dark) PagePaint(Color(0xFF0A0B0D), Color(0xFFFCFCFD), Color(0x40000000), Color(0xFF24262C))
        else PagePaint(Color(0xFFE6E8ED), Color(0xFFFFFFFF), Color(0x0A000000), Color(0xFFD5D8DF))
    AppStyle.PAPER ->
        if (dark) PagePaint(Color(0xFF181310), Color(0xFFFFFDF8), Color(0x30000000), Color.Unspecified)
        else PagePaint(Color(0xFFE6DFD1), Color(0xFFFFFDF8), Color(0x0E3A2A18), Color.Unspecified)
    AppStyle.EXPRESSIVE ->
        if (dark) PagePaint(Color(0xFF0D0E13), Color(0xFFFFFEFC), Color(0x30000000), Color.Unspecified)
        else PagePaint(Color(0xFFDFE2F7), Color(0xFFFFFEFC), Color(0x0C10164A), Color.Unspecified)
}

private fun accentsOf(style: AppStyle, dark: Boolean): Pair<Color, Color> = when (style) {
    AppStyle.MINIMAL -> if (dark) Color(0xFF6CB0FF) to Color(0xFF7FD3CE) else Color(0xFF0A63D8) to Color(0xFF1F7370)
    AppStyle.STUDIO -> if (dark) Color(0xFFA78BFA) to Color(0xFF5EEAD4) else Color(0xFF6B46D9) to Color(0xFF0F6F67)
    AppStyle.PAPER -> if (dark) Color(0xFFE39A6A) to Color(0xFFB4C9A3) else Color(0xFFC2703D) to Color(0xFF6C8A5B)
    AppStyle.EXPRESSIVE -> if (dark) Color(0xFFB9C3FF) to Color(0xFFFFB86B) else Color(0xFF3F5BD8) to Color(0xFFFFB86B)
}

/**
 * The tokens of [style] in one mode. [dynamic] (the wallpaper's scheme) replaces the colours of
 * [AppStyle.EXPRESSIVE], with its accents and desk; other styles ignore it.
 */
fun appTokens(style: AppStyle, dark: Boolean, dynamic: ColorScheme? = null): AppTokens {
    val (accent, accent2) = accentsOf(style, dark)
    val own = AppTokens(
        style = style,
        dark = dark,
        colors = colorSchemeOf(style, dark),
        typography = typographyOf(style),
        shapes = shapesOf(style),
        spacing = spacingOf(style),
        lines = linesOf(style),
        page = pageOf(style, dark),
        status = if (dark) DarkStatus else LightStatus,
        accent = accent,
        accent2 = accent2,
    )
    if (style != AppStyle.EXPRESSIVE || dynamic == null) return own
    return own.copy(
        colors = dynamic,
        page = own.page.copy(desk = if (dark) dynamic.surfaceContainerLowest else dynamic.surfaceContainerHighest),
        accent = dynamic.primary,
        accent2 = dynamic.tertiary,
    )
}
