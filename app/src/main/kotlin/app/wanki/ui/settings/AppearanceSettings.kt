package app.wanki.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wanki.data.Settings
import app.wanki.input.ToolSelection
import app.wanki.ui.theme.AppStyle
import app.wanki.ui.theme.AppTheme
import app.wanki.ui.theme.AppTokens
import app.wanki.ui.theme.DarkPaper
import app.wanki.ui.theme.ThemeMode
import app.wanki.ui.theme.currentStyle
import app.wanki.ui.theme.isDarkTheme
import app.wanki.ui.theme.rememberAppTokens

/** The style as preview cards (two in a row, four when wide), then light / dark / system. A choice applies at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppearanceSettings(s: Settings) {
    val current = currentStyle()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 560.dp) 4 else 2
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppStyle.entries.chunked(columns).forEach { row ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { style ->
                            StyleCard(style, selected = style == current, Modifier.weight(1f).fillMaxHeight()) { s.style = style.name }
                        }
                    }
                }
            }
        }
        val mode = ThemeMode.resolve(s.theme, current)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ThemeMode.entries.forEach { m ->
                FilterChip(mode == m, { s.theme = m.key }, { Text(m.label) }, modifier = Modifier.testTag("theme-${m.key}"))
            }
        }
        // ink colours are chosen for light paper: inverted pages turn lightness over and keep the hues
        Text("Бумага в тёмной теме", style = MaterialTheme.typography.labelLarge)
        val paper = DarkPaper.of(s.darkPaper)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DarkPaper.entries.forEach { p ->
                FilterChip(paper == p, { s.darkPaper = p.name }, { Text(p.label) }, modifier = Modifier.testTag("dark-paper-${p.name}"))
            }
        }
        Text(
            if (paper == DarkPaper.INVERTED) "Страницы в тёмной теме тёмные, чернила светлые (цвета сохраняют оттенок); экспорт и печать — как записано."
            else "Страницы светлые и в тёмной теме, как бумага.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One choice: the style's miniature screen (in the mode it would be shown in), its name and a line about it. */
@Composable
private fun StyleCard(style: AppStyle, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shown = AppTheme.tokens
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier.clip(shape)
            .border(
                if (selected) shown.lines.focus else 1.dp,
                if (selected) shown.colors.primary else shown.colors.outlineVariant,
                shape,
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .testTag("style-${style.name}")
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StylePreview(rememberAppTokens(style, isDarkTheme(style)))
        Text(
            style.title, style = MaterialTheme.typography.labelLarge,
            color = if (selected) shown.colors.primary else shown.colors.onSurface,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(style.subtitle, style = MaterialTheme.typography.bodySmall, color = shown.colors.onSurfaceVariant)
    }
}

/** A miniature of the notebooks screen next to an open page, drawn only from [t]. */
@Composable
private fun StylePreview(t: AppTokens) {
    val c = t.colors
    Row(
        Modifier.fillMaxWidth().height(112.dp).clip(MaterialTheme.shapes.small).background(c.background)
            .border(1.dp, c.outlineVariant, MaterialTheme.shapes.small)
            .clearAndSetSemantics {},
    ) {
        Column(
            Modifier.weight(1.1f).fillMaxHeight().padding(t.spacing.s),
            verticalArrangement = Arrangement.spacedBy(t.spacing.xs + 1.dp),
        ) {
            // a fixed size, so the miniature fits at any font scale
            Bar(44.dp, 7.dp, c.onBackground)
            repeat(2) { i ->
                Row(
                    Modifier.fillMaxWidth().weight(1f).clip(t.shapes.small).background(c.surfaceContainerLow)
                        .then(t.border?.let { Modifier.border(it, t.shapes.small) } ?: Modifier)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(8.dp).background(if (i == 0) t.accent else t.accent2, CircleShape))
                    Spacer(Modifier.width(5.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Bar(26.dp, 3.dp, c.onSurface)
                        Bar(18.dp, 3.dp, c.onSurfaceVariant)
                    }
                }
            }
            Box(
                Modifier.fillMaxWidth().height(18.dp).clip(t.shapes.large).background(c.primary),
                contentAlignment = Alignment.Center,
            ) { Bar(22.dp, 3.dp, c.onPrimary) }
        }
        Box(Modifier.weight(1f).fillMaxHeight().background(t.page.desk).padding(7.dp)) {
            Column(
                Modifier.fillMaxSize().background(t.page.paper)
                    .then(if (t.page.edge == Color.Unspecified) Modifier else Modifier.border(1.dp, t.page.edge))
                    .drawBehind {
                        // ruled lines, then a line of «ink»
                        val step = size.height / 6
                        for (i in 2..5) drawLine(RULE, Offset(6f, i * step), Offset(size.width - 6f, i * step), 1f)
                        drawLine(t.accent, Offset(10f, 3 * step - 6f), Offset(size.width * 0.7f, 3 * step - 6f), 4f)
                    }
                    .padding(6.dp),
            ) {
                // the style's heading face; the size ignores the font scale like the rest of the miniature
                val sp = (13f / LocalDensity.current.fontScale).sp
                Text("Аа", style = t.typography.titleMedium.copy(fontSize = sp, lineHeight = sp), color = INK, maxLines = 1, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// the page in the miniature: light paper in every mode, so its ink and rules do not follow the scheme
private val INK = Color(ToolSelection.DEFAULT_INK)
private val RULE = INK.copy(alpha = 0.15f)

@Composable
private fun Bar(width: Dp, height: Dp, color: Color) {
    Box(Modifier.width(width).height(height).background(color, CircleShape))
}
