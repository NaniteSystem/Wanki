package app.wanki.ui.toolbar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wanki.data.Settings
import app.wanki.input.FavoritePen
import app.wanki.input.FavoritePens
import app.wanki.input.ToolSelection
import app.wanki.ui.common.icon
import app.wanki.ui.common.label
import app.wanki.ui.common.sizeText
import app.wanki.ui.theme.AppTheme

/** The favourite pens: a tap takes one, a long press takes it out; the pen in hand can be added. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FavoritesPanel(settings: Settings, tool: ToolSelection, onTool: (ToolSelection) -> Unit, onDone: () -> Unit) {
    val pens = settings.favoritePens
    Column(Modifier.padding(horizontal = 8.dp).width(PANEL_WIDTH).testTag("favorites")) {
        if (pens.isEmpty()) Text(
            "Здесь будут избранные перья — с типом, цветом и толщиной",
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp),
        )
        FlowRow {
            pens.forEachIndexed { i, f ->
                FavoriteCell(f, f.isIn(tool), "favorite-$i", onRemove = { settings.favoritePens = pens.filterIndexed { at, _ -> at != i } }) {
                    onTool(f.take(tool))
                    onDone()
                }
            }
        }
        if (pens.isNotEmpty()) Text(
            "Долгое нажатие — убрать", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp),
        )
        TextButton(
            onClick = { settings.favoritePens = FavoritePens.added(pens, tool) },
            enabled = tool.kind.draws && pens.size < FavoritePens.MAX && FavoritePens.of(tool) !in pens,
            modifier = Modifier.heightIn(min = 48.dp).testTag("favorite-add"),
        ) { Text(if (pens.size >= FavoritePens.MAX) "Больше ${FavoritePens.MAX} не поместится" else "Добавить перо в руке") }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteCell(f: FavoritePen, selected: Boolean, tag: String, onRemove: () -> Unit, onTake: () -> Unit) {
    val shape = MaterialTheme.shapes.small
    Column(
        Modifier.size(width = 52.dp, height = 64.dp).clip(shape)
            .border(
                if (selected) AppTheme.tokens.lines.focus + 1.dp else AppTheme.tokens.lines.hairline,
                if (selected) AppTheme.tokens.accent else Color.Transparent, shape,
            )
            .semantics { contentDescription = "Избранное: ${f.pen.label()}, толщина ${sizeText(f.size)}"; this.selected = selected }
            .combinedClickable(onLongClickLabel = "Убрать из избранного", onLongClick = onRemove, onClick = onTake).testTag(tag)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { Icon(painterResource(f.pen.icon()), contentDescription = null, modifier = Modifier.size(20.dp)) }
        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size((4f + f.size).coerceIn(5f, 16f).dp).background(Color(f.color).copy(alpha = f.opacity.coerceAtLeast(0.3f)), CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
        }
        Text(sizeText(f.size), style = MaterialTheme.typography.labelSmall)
    }
}

private val PANEL_WIDTH = 276.dp
