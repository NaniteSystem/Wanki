package app.wanki.ui.texts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import app.wanki.ui.theme.AppTheme

/**
 * Colours of the «Печать» mode (after the Speech Practice page): typed right in plain ink, wrong red, skipped
 * orange, extra red and struck through, IME composition blue, the sample faint, hints and marks in the accent.
 */
@Immutable
data class TypingColors(
    val ok: Color,
    val wrong: Color,
    val skipped: Color,
    val extra: Color,
    val composing: Color,
    val faint: Color,
    val accent: Color,
)

@Composable
fun typingColors(): TypingColors {
    val t = AppTheme.tokens
    return remember(t) {
        TypingColors(
            ok = t.colors.onSurface,
            wrong = t.status.wrong,
            skipped = t.status.warning,
            extra = t.status.wrong,
            composing = t.status.info,
            faint = t.colors.onSurfaceVariant.copy(alpha = 0.5f),
            accent = t.colors.primary,
        )
    }
}
