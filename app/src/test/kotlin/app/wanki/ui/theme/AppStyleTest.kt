package app.wanki.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AppStyleTest {
    private val all = AppStyle.entries.flatMap { s -> listOf(appTokens(s, dark = false), appTokens(s, dark = true)) }

    private fun AppTokens.name() = "$style ${if (dark) "dark" else "light"}"

    /** Every pair below [min], so one run shows all that must change. */
    private fun assertContrast(min: Double, pairs: (AppTokens) -> List<Triple<String, Color, Color>>) {
        val bad = all.flatMap { t ->
            pairs(t).mapNotNull { (what, a, b) -> contrastRatio(a, b).takeIf { it < min }?.let { "${t.name()}: $what %.2f".format(it) } }
        }
        assertTrue(bad.isEmpty(), bad.joinToString("\n", "\n"))
    }

    private fun backgrounds(c: ColorScheme) = listOf(
        "surface" to c.surface, "background" to c.background, "lowest" to c.surfaceContainerLowest, "low" to c.surfaceContainerLow,
        "container" to c.surfaceContainer, "high" to c.surfaceContainerHigh, "highest" to c.surfaceContainerHighest,
    )

    @Test
    fun wcagContrast() {
        assertEquals(21.0, contrastRatio(Color.Black, Color.White), 0.01)
        assertEquals(21.0, contrastRatio(Color.White, Color.Black), 0.01)
        assertEquals(1.0, contrastRatio(Color.Red, Color.Red), 0.001)
        // the reference grey: #767676 on white is the lightest that passes 4.5
        assertEquals(4.54, contrastRatio(Color(0xFF767676), Color.White), 0.01)
    }

    @Test
    fun everyStyleHasALightAndADarkScheme() {
        for (s in AppStyle.entries) {
            val light = colorSchemeOf(s, dark = false)
            val dark = colorSchemeOf(s, dark = true)
            assertTrue(relativeLuminance(light.surface) > 0.5, "$s light")
            assertTrue(relativeLuminance(dark.surface) < 0.1, "$s dark")
        }
        assertEquals(AppStyle.entries.size * 2, all.map { it.colors.surface to it.colors.primary }.distinct().size)
    }

    @Test
    fun onSurfaceIsReadable() = assertContrast(4.5) { t ->
        backgrounds(t.colors).flatMap { (n, b) -> listOf(Triple("onSurface/$n", t.colors.onSurface, b), Triple("onSurfaceVariant/$n", t.colors.onSurfaceVariant, b)) }
    }

    @Test
    fun rolesAreReadable() = assertContrast(4.5) { t ->
        val c = t.colors
        listOf(
            Triple("onPrimary", c.onPrimary, c.primary), Triple("onPrimaryContainer", c.onPrimaryContainer, c.primaryContainer),
            Triple("onSecondary", c.onSecondary, c.secondary), Triple("onSecondaryContainer", c.onSecondaryContainer, c.secondaryContainer),
            Triple("onTertiary", c.onTertiary, c.tertiary), Triple("onTertiaryContainer", c.onTertiaryContainer, c.tertiaryContainer),
            Triple("onError", c.onError, c.error), Triple("onErrorContainer", c.onErrorContainer, c.errorContainer),
            Triple("inverse", c.inverseOnSurface, c.inverseSurface), Triple("inversePrimary", c.inversePrimary, c.inverseSurface),
            // text buttons on screens, cards and dialogs
            Triple("primary/surface", c.primary, c.surface), Triple("primary/low", c.primary, c.surfaceContainerLow),
            Triple("primary/high", c.primary, c.surfaceContainerHigh), Triple("error/surface", c.error, c.surface),
            Triple("error/high", c.error, c.surfaceContainerHigh),
        )
    }

    @Test
    fun statusColoursAreReadableOnScreensAndCards() = assertContrast(4.5) { t ->
        val s = t.status
        val colors = listOf(
            "new" to s.new, "learn" to s.learn, "due" to s.due, "suspended" to s.suspended,
            "ok" to s.ok, "wrong" to s.wrong, "warning" to s.warning, "info" to s.info,
        )
        colors.flatMap { (n, c) -> listOf(Triple("$n/surface", c, t.colors.surface), Triple("$n/card", c, t.colors.surfaceContainerLow)) }
    }

    @Test
    fun accentsShowOnScreensAndCards() = assertContrast(3.0) { t ->
        listOf(Triple("accent/surface", t.accent, t.colors.surface), Triple("accent/card", t.accent, t.colors.surfaceContainerLow))
    }

    @Test
    fun paperIsLightAndTheDeskFollowsTheMode() {
        for (t in all) {
            assertTrue(relativeLuminance(t.page.paper) > 0.95, t.name())
            val desk = relativeLuminance(t.page.desk)
            assertTrue(if (t.dark) desk < 0.05 else desk > 0.6, "${t.name()} desk $desk")
        }
    }

    @Test
    fun agreedColours() {
        val minimal = appTokens(AppStyle.MINIMAL, dark = false)
        assertEquals(Color(0xFFF5F5F7), minimal.colors.background)
        assertEquals(Color(0xFFE5E5EA), minimal.colors.outlineVariant)
        assertEquals(Color(0xFF0A63D8), minimal.colors.primary)
        val studio = appTokens(AppStyle.STUDIO, dark = true)
        assertEquals(Color(0xFF0F1013), studio.colors.background)
        assertEquals(Color(0xFF16171B), studio.colors.surfaceContainerLow)
        assertEquals(Color(0xFF1B1C21), studio.colors.surfaceContainerHigh)
        assertEquals(Color(0xFF24262C), studio.colors.outlineVariant)
        assertEquals(Color(0xFFA78BFA), studio.accent)
        assertEquals(Color(0xFF5EEAD4), studio.accent2)
        val paper = appTokens(AppStyle.PAPER, dark = false)
        assertEquals(Color(0xFFF3EEE4), paper.colors.background)
        assertEquals(Color(0xFFFFFDF8), paper.page.paper)
        assertEquals(Color(0xFFC2703D), paper.accent)
        assertEquals(Color(0xFF6C8A5B), paper.accent2)
        val expressive = appTokens(AppStyle.EXPRESSIVE, dark = false)
        assertEquals(Color(0xFF3F5BD8), expressive.accent)
        assertEquals(Color(0xFFFFB86B), expressive.accent2)
    }

    @Test
    fun agreedShapesTypeAndDensity() {
        with(appTokens(AppStyle.MINIMAL, false).shapes) {
            for (s in listOf(extraSmall, small, medium, large, extraLarge)) assertTrue(s == RoundedCornerShape(10.dp) || s == RoundedCornerShape(12.dp))
        }
        with(appTokens(AppStyle.EXPRESSIVE, false).shapes) {
            for (s in listOf(extraSmall, small, medium, large, extraLarge)) {
                assertTrue(s in listOf(RoundedCornerShape(16.dp), RoundedCornerShape(20.dp), RoundedCornerShape(24.dp)))
            }
        }
        assertEquals(FontFamily.Serif, typographyOf(AppStyle.PAPER).titleLarge.fontFamily)
        assertNotEquals<FontFamily?>(FontFamily.Serif, typographyOf(AppStyle.PAPER).bodyLarge.fontFamily)
        assertNotEquals<FontFamily?>(FontFamily.Serif, typographyOf(AppStyle.MINIMAL).titleLarge.fontFamily)
        assertTrue(appTokens(AppStyle.STUDIO, true).spacing.l < appTokens(AppStyle.MINIMAL, true).spacing.l)
    }

    @Test
    fun wallpaperColoursOnlyForExpressive() {
        val wallpaper = lightColorScheme(primary = Color(0xFF006E1C))
        val t = appTokens(AppStyle.EXPRESSIVE, dark = false, dynamic = wallpaper)
        assertSame(wallpaper, t.colors)
        assertEquals(wallpaper.primary, t.accent)
        assertEquals(wallpaper.surfaceContainerHighest, t.page.desk)
        // the paper does not follow the wallpaper
        assertEquals(appTokens(AppStyle.EXPRESSIVE, false).page.paper, t.page.paper)
        for (s in AppStyle.entries - AppStyle.EXPRESSIVE) assertEquals(appTokens(s, true), appTokens(s, true, dynamic = darkColorScheme()))
    }

    @Test
    fun storedStyle() {
        for (s in AppStyle.entries) assertEquals(s, AppStyle.of(s.name))
        assertEquals(AppStyle.PAPER, AppStyle.of(""))
        assertEquals(AppStyle.PAPER, AppStyle.of("NEON"))
    }

    @Test
    fun modeIsTheUsersOrTheStylesOwn() {
        // never chosen: the studio starts dark, the rest follow the system
        assertEquals(ThemeMode.DARK, ThemeMode.resolve("", AppStyle.STUDIO))
        for (s in AppStyle.entries - AppStyle.STUDIO) assertEquals(ThemeMode.SYSTEM, ThemeMode.resolve("", s))
        // a choice (also one stored before styles existed) holds in every style
        for (s in AppStyle.entries) for (m in ThemeMode.entries) assertEquals(m, ThemeMode.resolve(m.key, s))
        assertEquals(listOf("system", "light", "dark"), ThemeMode.entries.map { it.key })
        assertTrue(ThemeMode.SYSTEM.isDark(systemDark = true))
        assertFalse(ThemeMode.SYSTEM.isDark(systemDark = false))
        assertFalse(ThemeMode.LIGHT.isDark(systemDark = true))
        assertTrue(ThemeMode.DARK.isDark(systemDark = false))
    }
}
