package app.wanki.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wanki.R
import app.wanki.graph
import app.wanki.ink.BrushKind
import app.wanki.ink.InkBrush
import app.wanki.ink.LineStyle
import app.wanki.ink.Smoothing
import app.wanki.input.PenSize
import app.wanki.input.PenTraits
import app.wanki.input.ToolKind
import app.wanki.input.ToolSelection
import app.wanki.ui.theme.AppTheme
import app.wanki.ui.toolbar.QuickColors
import java.util.Locale
import kotlin.math.roundToInt

internal fun BrushKind.label() = when (this) {
    BrushKind.PEN -> "Перьевая"
    BrushKind.BALLPOINT -> "Шариковая"
    BrushKind.BRUSH -> "Кисть"
    BrushKind.PENCIL -> "Карандаш"
    BrushKind.CALLIGRAPHY -> "Каллиграфия"
    BrushKind.MARKER -> "Маркер"
    BrushKind.HIGHLIGHTER -> "Выделитель"
}

internal fun BrushKind.icon() = when (this) {
    BrushKind.PEN -> R.drawable.ic_stylus
    BrushKind.BALLPOINT -> R.drawable.ic_ballpoint
    BrushKind.BRUSH -> R.drawable.ic_brush
    BrushKind.PENCIL -> R.drawable.ic_edit
    BrushKind.CALLIGRAPHY -> R.drawable.ic_history_edu
    BrushKind.MARKER -> R.drawable.ic_ink_marker
    BrushKind.HIGHLIGHTER -> R.drawable.ic_ink_highlighter
}

/** The button of [this] with [tool] in hand: the pen tool shows which pen it is. */
internal fun ToolKind.icon(tool: ToolSelection): Int = if (this == ToolKind.PEN) tool.pen.icon() else icon()

private fun LineStyle.label() = when (this) {
    LineStyle.SOLID -> "Сплошная"
    LineStyle.DASHED -> "Пунктир"
    LineStyle.DOTTED -> "Точки"
}

private fun Smoothing.label() = when (this) {
    Smoothing.OFF -> "Выкл"
    Smoothing.WEAK -> "Слабое"
    Smoothing.MEDIUM -> "Среднее"
    Smoothing.STRONG -> "Сильное"
}

/** "2,5" */
internal fun sizeText(size: Float): String = String.format(Locale.ROOT, "%.1f", size).replace('.', ',')

private val WIDTH = 300.dp

/**
 * The selected tool: which pen, its colours, width, opacity, kind of line, and how it answers the hand. A tool that leaves no
 * ink has only the colour. [onPipette] and [onFavorite] where there are such.
 */
@Composable
internal fun ToolOptionsContent(
    tool: ToolSelection, onTool: (ToolSelection) -> Unit, onCustom: () -> Unit, onPipette: (() -> Unit)? = null, onFavorite: (() -> Unit)? = null,
) {
    Column(Modifier.testTag("tool-options").padding(horizontal = 8.dp).width(WIDTH), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (tool.kind == ToolKind.PEN) Chips(ToolSelection.PENS, tool.pen, { it.label() }, "pen") { onTool(tool.pick(ToolKind.PEN, it)) }
        if (tool.kind.draws) Slots(tool, onTool)
        ColorChoices(tool.color, onPick = { onTool(tool.copy(color = it)) }, onCustom = onCustom, onPipette = onPipette)
        if (tool.kind.draws) {
            Widths(tool, onTool)
            val percent = (tool.opacity * 100).roundToInt()
            Text("Непрозрачность: $percent %", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp))
            Slider(
                tool.opacity, { onTool(tool.withOpacity((it * 20).roundToInt() / 20f)) }, valueRange = ToolSelection.MIN_OPACITY..tool.maxOpacity,
                modifier = Modifier.padding(horizontal = 8.dp).semantics { contentDescription = "Непрозрачность" }.testTag("tool-opacity"),
            )
            if (tool.kind == ToolKind.PEN) Chips(LineStyle.entries, tool.traits.style, { it.label() }, "line") { v -> onTool(tool.with { it.copy(style = v) }) }
            if (tool.kind == ToolKind.HIGHLIGHTER) Chips(listOf(InkBrush.AUTO_ANGLE, STRAIGHT), tool.traits.angle, { if (it == STRAIGHT) "Прямой" else "Скошенный" }, "tip") { v ->
                onTool(tool.with { it.copy(angle = v) })
            }
            PenFeel(tool, onTool)
            if (onFavorite != null) TextButton(onClick = onFavorite, modifier = Modifier.heightIn(min = 48.dp).testTag("pen-favorite")) {
                Icon(painterResource(R.drawable.ic_star), contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
                Text("В избранное")
            }
        }
    }
}

/** A highlighter's tip stands upright: an even band along a line of text. */
private const val STRAIGHT = 90

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(all: List<T>, selected: T, label: (T) -> String, tag: String, onPick: (T) -> Unit) {
    FlowRow(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        all.forEachIndexed { i, v ->
            FilterChip(v == selected, { onPick(v) }, { Text(label(v)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("$tag-$i"))
        }
    }
}

/** The quick colours of this pen: a long press puts the colour in use there. */
@Composable
private fun Slots(tool: ToolSelection, onTool: (ToolSelection) -> Unit) {
    val common = LocalContext.current.graph.settings.quickColors
    val slots = tool.traits.slots ?: common
    fun put(colors: List<Int>?) = onTool(tool.with { it.copy(slots = colors) })
    Text("Быстрые цвета этого пера (долгое нажатие — заменить текущим)", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        slots.forEachIndexed { i, c ->
            Swatch(
                c, selected = tool.color == c, description = "Быстрый цвет ${i + 1}", tag = "slot-$i",
                onLongClick = { put(QuickColors.replace(slots, i, tool.color)) }, longLabel = "Заменить текущим",
            ) { onTool(tool.withColor(c)) }
        }
        if (slots.size < QuickColors.MAX && tool.color !in slots) IconButton(onClick = { put(slots + tool.color) }, modifier = Modifier.testTag("slot-add")) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = "Добавить текущий цвет")
        }
    }
    if (tool.traits.slots != null) TextButton(onClick = { put(null) }, modifier = Modifier.heightIn(min = 48.dp).testTag("slots-reset")) { Text("Общие цвета панели") }
}

@Composable
private fun Widths(tool: ToolSelection, onTool: (ToolSelection) -> Unit) {
    Row {
        ToolSelection.SIZES.forEachIndexed { i, s ->
            val selected = tool.size == s
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .semantics { contentDescription = "Толщина ${i + 1} из ${ToolSelection.SIZES.size}" }
                    .clickable { onTool(tool.copy(size = s)) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size((s * 2f + 4f).dp).background(
                        if (selected) AppTheme.tokens.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        CircleShape,
                    ),
                )
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onTool(tool.withSize(tool.size - 0.1f)) }, modifier = Modifier.testTag("size-less")) {
            Icon(painterResource(R.drawable.ic_remove), contentDescription = "Тоньше на 0,1")
        }
        Text(sizeText(tool.size), style = MaterialTheme.typography.labelLarge, modifier = Modifier.widthIn(min = 36.dp).testTag("size-value"))
        IconButton(onClick = { onTool(tool.withSize(tool.size + 0.1f)) }, modifier = Modifier.testTag("size-more")) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = "Толще на 0,1")
        }
        Slider(
            tool.size, { onTool(tool.withSize(it)) }, valueRange = PenSize.MIN..PenSize.MAX,
            modifier = Modifier.weight(1f).padding(end = 8.dp).semantics { contentDescription = "Толщина" }.testTag("tool-size"),
        )
    }
}

/** How the pen answers the hand; folded until asked for. */
@Composable
private fun PenFeel(tool: ToolSelection, onTool: (ToolSelection) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = !open }, modifier = Modifier.heightIn(min = 48.dp).testTag("pen-feel")) { Text(if (open) "Скрыть настройки пера" else "Настройки пера") }
    if (!open) return
    val t = tool.traits
    fun set(change: (PenTraits) -> PenTraits) = onTool(tool.with(change))
    val pen = tool.kind == ToolKind.PEN
    if (pen && tool.pen == BrushKind.CALLIGRAPHY) {
        val shown = Math.floorMod(180 - t.angle, 180)
        Labeled("Угол пера: $shown°", shown.toFloat(), 0f..175f, "pen-angle") { v -> set { it.copy(angle = Math.floorMod(180 - (v / 5).roundToInt() * 5, 180)) } }
    }
    if (pen && tool.pen.feelsPressure) Labeled("Чувствительность к нажиму: ${(t.pressure * 100).roundToInt()} %", t.pressure, 0f..1f, "pen-pressure") { v -> set { it.copy(pressure = step(v)) } }
    if (pen && tool.pen.hasSharpness) Labeled("Острота: ${(t.sharpness * 100).roundToInt()} %", t.sharpness, 0f..1f, "pen-sharpness") { v -> set { it.copy(sharpness = step(v)) } }
    Text("Сглаживание", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp))
    Chips(Smoothing.entries, t.smoothing, { it.label() }, "smoothing") { v -> set { it.copy(smoothing = v) } }
    Box(Modifier.fillMaxWidth()) {
        TextButton(
            onClick = { set { PenTraits.usual(tool.brushKind).copy(color = it.color, size = it.size, slots = it.slots) } },
            modifier = Modifier.heightIn(min = 48.dp).testTag("pen-reset"),
        ) { Text("Вернуть как было") }
    }
}

private fun step(v: Float): Float = (v * 20).roundToInt() / 20f

@Composable
private fun Labeled(label: String, value: Float, range: ClosedFloatingPointRange<Float>, tag: String, onChange: (Float) -> Unit) {
    Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp))
    Slider(value, onChange, valueRange = range, modifier = Modifier.padding(horizontal = 8.dp).semantics { contentDescription = label.substringBefore(':') }.testTag(tag))
}
