package app.wanki.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/*
 * Only system families (Roboto / Noto Serif with the platform's CJK fallback), so Cyrillic and Japanese need no
 * bundled fonts. Body text keeps the system sans in every style, for long texts and Japanese content.
 */

private val Base = Typography()

/** Display, headline and title styles changed by [title], the rest as in the Material defaults. */
private fun headings(title: TextStyle.() -> TextStyle): Typography = Base.copy(
    displayLarge = Base.displayLarge.title(),
    displayMedium = Base.displayMedium.title(),
    displaySmall = Base.displaySmall.title(),
    headlineLarge = Base.headlineLarge.title(),
    headlineMedium = Base.headlineMedium.title(),
    headlineSmall = Base.headlineSmall.title(),
    titleLarge = Base.titleLarge.title(),
    titleMedium = Base.titleMedium.title(),
    titleSmall = Base.titleSmall.title(),
)

private val MinimalTypography = headings { copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp) }

// dense: smaller headings, tight tracking
private val StudioTypography = headings { copy(fontWeight = FontWeight.Medium, letterSpacing = (-0.1).sp) }.let {
    it.copy(
        headlineSmall = it.headlineSmall.copy(fontSize = 20.sp, lineHeight = 26.sp),
        titleLarge = it.titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp),
        titleMedium = it.titleMedium.copy(fontSize = 15.sp, lineHeight = 20.sp),
        bodyLarge = it.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp, letterSpacing = 0.sp),
        bodyMedium = it.bodyMedium.copy(letterSpacing = 0.sp),
    )
}

private val PaperTypography = headings { copy(fontFamily = FontFamily.Serif, letterSpacing = 0.sp) }

private val ExpressiveTypography = headings { copy(fontWeight = FontWeight.Bold) }.let {
    it.copy(titleLarge = it.titleLarge.copy(fontSize = 24.sp, lineHeight = 30.sp))
}

fun typographyOf(style: AppStyle): Typography = when (style) {
    AppStyle.MINIMAL -> MinimalTypography
    AppStyle.STUDIO -> StudioTypography
    AppStyle.PAPER -> PaperTypography
    AppStyle.EXPRESSIVE -> ExpressiveTypography
}
