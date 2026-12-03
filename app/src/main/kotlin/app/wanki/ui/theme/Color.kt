package app.wanki.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/*
 * Colour schemes of the four styles. Every text pair meets WCAG 4.5 (AppStyleTest); where a style's accent is too
 * light for text, `primary` is a darker shade of it and the accent itself is AppTokens.accent.
 */

/** A Material colour role: the colour, text on it, its container and text on that. */
private class Role(val color: Long, val on: Long, val container: Long, val onContainer: Long)

private fun scheme(
    primary: Role, secondary: Role, tertiary: Role, error: Role,
    background: Long, text: Long, textMuted: Long, variant: Long,
    outline: Long, line: Long, tint: Long,
    inverse: Long, onInverse: Long, inversePrimary: Long,
    bright: Long, dim: Long, lowest: Long, low: Long, container: Long, high: Long, highest: Long,
): ColorScheme = ColorScheme(
    primary = Color(primary.color),
    onPrimary = Color(primary.on),
    primaryContainer = Color(primary.container),
    onPrimaryContainer = Color(primary.onContainer),
    inversePrimary = Color(inversePrimary),
    secondary = Color(secondary.color),
    onSecondary = Color(secondary.on),
    secondaryContainer = Color(secondary.container),
    onSecondaryContainer = Color(secondary.onContainer),
    tertiary = Color(tertiary.color),
    onTertiary = Color(tertiary.on),
    tertiaryContainer = Color(tertiary.container),
    onTertiaryContainer = Color(tertiary.onContainer),
    background = Color(background),
    onBackground = Color(text),
    surface = Color(background),
    onSurface = Color(text),
    surfaceVariant = Color(variant),
    onSurfaceVariant = Color(textMuted),
    surfaceTint = Color(tint),
    inverseSurface = Color(inverse),
    inverseOnSurface = Color(onInverse),
    error = Color(error.color),
    onError = Color(error.on),
    errorContainer = Color(error.container),
    onErrorContainer = Color(error.onContainer),
    outline = Color(outline),
    outlineVariant = Color(line),
    scrim = Color(0xFF000000),
    surfaceBright = Color(bright),
    surfaceDim = Color(dim),
    surfaceContainer = Color(container),
    surfaceContainerHigh = Color(high),
    surfaceContainerHighest = Color(highest),
    surfaceContainerLow = Color(low),
    surfaceContainerLowest = Color(lowest),
    // the fixed roles keep one tone in both modes: the light container
    primaryFixed = Color(primary.container),
    primaryFixedDim = Color(primary.container),
    onPrimaryFixed = Color(primary.onContainer),
    onPrimaryFixedVariant = Color(primary.onContainer),
    secondaryFixed = Color(secondary.container),
    secondaryFixedDim = Color(secondary.container),
    onSecondaryFixed = Color(secondary.onContainer),
    onSecondaryFixedVariant = Color(secondary.onContainer),
    tertiaryFixed = Color(tertiary.container),
    tertiaryFixedDim = Color(tertiary.container),
    onTertiaryFixed = Color(tertiary.onContainer),
    onTertiaryFixedVariant = Color(tertiary.onContainer),
)

// «Светлый минимализм»: white sheets on light grey, hairlines, system blue; graphite in the dark
private val MinimalLight = scheme(
    primary = Role(0xFF0A63D8, 0xFFFFFFFF, 0xFFDCE9FB, 0xFF06336F),
    secondary = Role(0xFF59616C, 0xFFFFFFFF, 0xFFE6E8ED, 0xFF1C1C1E),
    tertiary = Role(0xFF1F7370, 0xFFFFFFFF, 0xFFD6EFED, 0xFF05302E),
    error = Role(0xFFC4281C, 0xFFFFFFFF, 0xFFFCE0DD, 0xFF5C0F09),
    background = 0xFFF5F5F7, text = 0xFF1C1C1E, textMuted = 0xFF5C5C63, variant = 0xFFEAEAEE,
    outline = 0xFF85858C, line = 0xFFE5E5EA, tint = 0xFF8E8E93,
    inverse = 0xFF2C2C2E, onInverse = 0xFFF5F5F7, inversePrimary = 0xFF6CB0FF,
    bright = 0xFFFFFFFF, dim = 0xFFE5E5EA,
    lowest = 0xFFFFFFFF, low = 0xFFFFFFFF, container = 0xFFFFFFFF, high = 0xFFFFFFFF, highest = 0xFFECECF0,
)

private val MinimalDark = scheme(
    primary = Role(0xFF6CB0FF, 0xFF00264D, 0xFF123E70, 0xFFD6E7FF),
    secondary = Role(0xFFB4BAC4, 0xFF23272E, 0xFF3A3D43, 0xFFE9EBEF),
    tertiary = Role(0xFF7FD3CE, 0xFF00302E, 0xFF124744, 0xFFD2F3F0),
    error = Role(0xFFFF8A80, 0xFF560B06, 0xFF7A1C15, 0xFFFFDAD6),
    background = 0xFF1C1C1E, text = 0xFFF2F2F7, textMuted = 0xFFB0B0B7, variant = 0xFF323235,
    outline = 0xFF7F7F86, line = 0xFF3A3A3C, tint = 0xFF8E8E93,
    inverse = 0xFFF2F2F7, onInverse = 0xFF1C1C1E, inversePrimary = 0xFF0A63D8,
    bright = 0xFF3A3A3C, dim = 0xFF151517,
    lowest = 0xFF151517, low = 0xFF252527, container = 0xFF262628, high = 0xFF2C2C2E, highest = 0xFF363639,
)

// «Тёмная студия»: near-black, dense, thin lines, violet with a mint second colour; cold light pair
private val StudioDark = scheme(
    primary = Role(0xFFA78BFA, 0xFF1D0F47, 0xFF35285F, 0xFFE4DAFF),
    secondary = Role(0xFF5EEAD4, 0xFF00382F, 0xFF17403B, 0xFFC0F7EC),
    tertiary = Role(0xFFF0A6CA, 0xFF4A1230, 0xFF5A2340, 0xFFFFD9E8),
    error = Role(0xFFFF8B8B, 0xFF4F0B0B, 0xFF6B1D1F, 0xFFFFDADA),
    background = 0xFF0F1013, text = 0xFFECEDF0, textMuted = 0xFFA1A5B0, variant = 0xFF22242A,
    outline = 0xFF6B6F7C, line = 0xFF24262C, tint = 0xFF8B8FA3,
    inverse = 0xFFECEDF0, onInverse = 0xFF16171B, inversePrimary = 0xFF6B46D9,
    bright = 0xFF2A2C33, dim = 0xFF0B0C0E,
    lowest = 0xFF0B0C0E, low = 0xFF16171B, container = 0xFF16171B, high = 0xFF1B1C21, highest = 0xFF22242A,
)

private val StudioLight = scheme(
    primary = Role(0xFF6B46D9, 0xFFFFFFFF, 0xFFE9E2FD, 0xFF2B1273),
    secondary = Role(0xFF0F6F67, 0xFFFFFFFF, 0xFFCFF5EE, 0xFF04332F),
    tertiary = Role(0xFF9C2F66, 0xFFFFFFFF, 0xFFFBDDEA, 0xFF45082A),
    error = Role(0xFFC0272D, 0xFFFFFFFF, 0xFFFBDEDF, 0xFF560B0E),
    background = 0xFFF7F8FA, text = 0xFF16181D, textMuted = 0xFF565B66, variant = 0xFFE8EAEF,
    outline = 0xFF808693, line = 0xFFDFE2E8, tint = 0xFF8B8FA3,
    inverse = 0xFF1B1C21, onInverse = 0xFFF1F2F5, inversePrimary = 0xFFA78BFA,
    bright = 0xFFFFFFFF, dim = 0xFFDFE2E8,
    lowest = 0xFFFFFFFF, low = 0xFFFFFFFF, container = 0xFFF1F2F5, high = 0xFFFFFFFF, highest = 0xFFE8EAEF,
)

// «Современная бумага»: warm cream, paper sheets, sienna and sage; dark coffee, not grey, in the dark
private val PaperLight = scheme(
    primary = Role(0xFF97501F, 0xFFFFF8F0, 0xFFF6DEC9, 0xFF45200A),
    secondary = Role(0xFF4F6A40, 0xFFFFFFFF, 0xFFDFE7D3, 0xFF1C2913),
    tertiary = Role(0xFF47596A, 0xFFFFFFFF, 0xFFD6E2EC, 0xFF0F1F2B),
    error = Role(0xFFB3392F, 0xFFFFFFFF, 0xFFF9DAD4, 0xFF410E0B),
    background = 0xFFF3EEE4, text = 0xFF2B2420, textMuted = 0xFF5E5246, variant = 0xFFE7DECF,
    outline = 0xFF86786A, line = 0xFFDDD3C1, tint = 0xFF8A6A4F,
    inverse = 0xFF3A322B, onInverse = 0xFFF7EEDF, inversePrimary = 0xFFFFB68A,
    bright = 0xFFFFFDF8, dim = 0xFFE4DBCA,
    lowest = 0xFFFFFDF8, low = 0xFFFFFDF8, container = 0xFFEFE8DB, high = 0xFFFBF7EE, highest = 0xFFE9E1D2,
)

private val PaperDark = scheme(
    primary = Role(0xFFE39A6A, 0xFF4A2008, 0xFF6F3A18, 0xFFFFDCC6),
    secondary = Role(0xFFB4C9A3, 0xFF22301A, 0xFF3C4B31, 0xFFDCE9D0),
    tertiary = Role(0xFFA9C5DA, 0xFF133243, 0xFF2F4858, 0xFFD3E6F4),
    error = Role(0xFFEE9F92, 0xFF5C1610, 0xFF7E271E, 0xFFFFDAD4),
    background = 0xFF231D18, text = 0xFFEFE4D3, textMuted = 0xFFD6C6B4, variant = 0xFF463C32,
    outline = 0xFF9F8F7E, line = 0xFF463C32, tint = 0xFFC8A88A,
    inverse = 0xFFEFE4D3, onInverse = 0xFF362F29, inversePrimary = 0xFF97501F,
    bright = 0xFF4A4038, dim = 0xFF1C1713,
    lowest = 0xFF1A1511, low = 0xFF2B241E, container = 0xFF2F2822, high = 0xFF38302A, highest = 0xFF423932,
)

// «Яркий Material You»: coloured containers; used below Android 12, above it the wallpaper's colours replace it
private val ExpressiveLight = scheme(
    primary = Role(0xFF3F5BD8, 0xFFFFFFFF, 0xFFDDE1FF, 0xFF00145C),
    secondary = Role(0xFF7F4A00, 0xFFFFFFFF, 0xFFFFDDB8, 0xFF2C1600),
    tertiary = Role(0xFF76489C, 0xFFFFFFFF, 0xFFF3DAFF, 0xFF2D0050),
    error = Role(0xFFB3261E, 0xFFFFFFFF, 0xFFFFDAD6, 0xFF410002),
    background = 0xFFFBF8FF, text = 0xFF1A1B21, textMuted = 0xFF45464F, variant = 0xFFE2E2F0,
    outline = 0xFF767680, line = 0xFFC9CAD8, tint = 0xFF3F5BD8,
    inverse = 0xFF2F3036, onInverse = 0xFFF2F0F7, inversePrimary = 0xFFB9C3FF,
    bright = 0xFFFBF8FF, dim = 0xFFDAD9E2,
    lowest = 0xFFFFFFFF, low = 0xFFF0F1FF, container = 0xFFEAECFC, high = 0xFFE5E7FA, highest = 0xFFDFE2F7,
)

private val ExpressiveDark = scheme(
    primary = Role(0xFFB9C3FF, 0xFF0A2489, 0xFF2A41B4, 0xFFDDE1FF),
    secondary = Role(0xFFFFB86B, 0xFF4A2800, 0xFF673C00, 0xFFFFDDB8),
    tertiary = Role(0xFFE1B7FF, 0xFF45156B, 0xFF5D3083, 0xFFF3DAFF),
    error = Role(0xFFFFB4AB, 0xFF690005, 0xFF93000A, 0xFFFFDAD6),
    background = 0xFF121318, text = 0xFFE3E1E9, textMuted = 0xFFC6C5D0, variant = 0xFF454650,
    outline = 0xFF90909A, line = 0xFF454650, tint = 0xFFB9C3FF,
    inverse = 0xFFE3E1E9, onInverse = 0xFF2F3036, inversePrimary = 0xFF3751CC,
    bright = 0xFF38393F, dim = 0xFF121318,
    lowest = 0xFF0D0E13, low = 0xFF1C1D28, container = 0xFF20222E, high = 0xFF2A2C39, highest = 0xFF353744,
)

/** The style's own scheme (wallpaper colours are applied on top of it in [WankiTheme]). */
fun colorSchemeOf(style: AppStyle, dark: Boolean): ColorScheme = when (style) {
    AppStyle.MINIMAL -> if (dark) MinimalDark else MinimalLight
    AppStyle.STUDIO -> if (dark) StudioDark else StudioLight
    AppStyle.PAPER -> if (dark) PaperDark else PaperLight
    AppStyle.EXPRESSIVE -> if (dark) ExpressiveDark else ExpressiveLight
}
