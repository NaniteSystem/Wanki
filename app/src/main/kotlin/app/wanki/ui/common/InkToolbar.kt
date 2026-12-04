package app.wanki.ui.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wanki.R
import app.wanki.input.EraserMode
import app.wanki.input.EraserSettings
import app.wanki.input.EraserSize
import app.wanki.input.EraserTarget
import app.wanki.input.HexColor
import app.wanki.input.ColorPalette
import app.wanki.input.Palettes
import app.wanki.graph
import app.wanki.input.InkLayer
import app.wanki.input.LassoMode
import app.wanki.input.LassoSettings
import app.wanki.input.LassoTarget
import app.wanki.input.ToolKind
import app.wanki.input.ToolSelection
import app.wanki.ui.theme.AppTheme
import kotlin.math.roundToInt

internal val COLOR_NAMES = listOf("чёрный", "серый", "синий", "красный", "зелёный", "жёлтый", "фиолетовый", "оранжевый")

internal fun ToolKind.icon() = when (this) {
    ToolKind.PEN -> R.drawable.ic_stylus
    ToolKind.MARKER -> R.drawable.ic_ink_marker
    ToolKind.HIGHLIGHTER -> R.drawable.ic_ink_highlighter
    ToolKind.ERASER -> R.drawable.ic_ink_eraser
    ToolKind.LASSO -> R.drawable.ic_lasso_select
    ToolKind.MASK -> R.drawable.ic_tape
    ToolKind.TEXT -> R.drawable.ic_text_fields
    ToolKind.SPACE -> R.drawable.ic_expand
}

internal fun ToolKind.label() = when (this) {
    ToolKind.PEN -> "Перо"
    ToolKind.MARKER -> "Маркер"
    ToolKind.HIGHLIGHTER -> "Выделитель"
    ToolKind.ERASER -> "Ластик"
    ToolKind.LASSO -> "Лассо"
    ToolKind.MASK -> "Скотч"
    ToolKind.TEXT -> "Текст"
    ToolKind.SPACE -> "Вставить место"
}

internal val ToolKind.hasOptions get() = hasColor || this == ToolKind.ERASER

/** The undo and redo of a canvas of several pages. */
interface UndoRedo {
    val canUndo: Boolean
    val canRedo: Boolean
    fun undo()
    fun redo()
}

/**
 * One row of icon buttons (handwriting blocks of notes; pages have the floating toolbar): tools, undo, redo. Tapping the
 * selected pen / marker / highlighter opens a popup with colours and sizes; the selected tool shows its colour as a dot.
 */
@Composable
fun InkToolbar(
    tool: ToolSelection,
    onTool: (ToolSelection) -> Unit,
    layer: InkLayer,
    eraser: EraserSettings,
    onEraser: (EraserSettings) -> Unit,
    modifier: Modifier = Modifier,
    tools: List<ToolKind>,
) {
    AppBar(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tools.forEach { kind ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    ToolButton(kind, tool, onTool, eraser, onEraser)
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                IconButton(onClick = { layer.undo() }, enabled = layer.canUndo, modifier = Modifier.testTag("undo")) {
                    Icon(painterResource(R.drawable.ic_undo), contentDescription = "Отменить")
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                IconButton(onClick = { layer.redo() }, enabled = layer.canRedo, modifier = Modifier.testTag("redo")) {
                    Icon(painterResource(R.drawable.ic_redo), contentDescription = "Повторить")
                }
            }
        }
    }
}

@Composable
private fun ToolButton(
    kind: ToolKind, tool: ToolSelection, onTool: (ToolSelection) -> Unit, eraser: EraserSettings, onEraser: (EraserSettings) -> Unit,
) {
    val selected = tool.kind == kind
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { if (selected && kind.hasOptions) open = true else onTool(tool.pick(kind)) },
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else LocalContentColor.current,
            ),
            modifier = Modifier.testTag("tool-${kind.name}"),
        ) {
            Icon(painterResource(kind.icon(tool)), contentDescription = kind.label())
            if (selected && kind.hasColor) ToolColorDot(tool.color, Modifier.align(Alignment.BottomCenter))
        }
        if (open) {
            if (kind == ToolKind.ERASER) EraserOptions(eraser, onEraser) { open = false }
            else ToolOptions(tool, onTool) { open = false }
        }
    }
}

/** The colour of the selected tool, on its button. */
@Composable
internal fun ToolColorDot(color: Int, modifier: Modifier) {
    Box(
        modifier.padding(bottom = 3.dp).size(7.dp)
            .background(Color(color), CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
    )
}

@Composable
private fun ToolOptions(tool: ToolSelection, onTool: (ToolSelection) -> Unit, onDismiss: () -> Unit) {
    var custom by remember { mutableStateOf(false) }
    AppMenu(expanded = !custom, onDismissRequest = onDismiss) {
        ToolOptionsContent(tool, onTool, onCustom = { custom = true })
    }
    if (custom) CustomColorDialog(
        initial = tool.color,
        onPick = { onTool(tool.withArgb(it)); onDismiss() },
        onDismiss = { custom = false; onDismiss() },
    )
}

private fun EraserMode.label() = when (this) {
    EraserMode.WHOLE -> "Целиком"
    EraserMode.PARTIAL -> "Частично"
    EraserMode.AREA -> "Обвести и стереть"
}

private fun EraserTarget.label() = when (this) {
    EraserTarget.INK -> "Всё написанное"
    EraserTarget.HIGHLIGHTER -> "Только выделитель"
    EraserTarget.TAPE -> "Только скотч"
    EraserTarget.PICTURES -> "Только картинки"
}

private fun LassoTarget.label() = when (this) {
    LassoTarget.WRITING -> "Почерк"
    LassoTarget.TEXT -> "Текст"
    LassoTarget.PICTURES -> "Картинки"
    LassoTarget.SHAPES -> "Фигуры"
    LassoTarget.TAPE -> "Скотч"
}

/** How the lasso is drawn and what it takes ([objects]: the page has text blocks, pictures and tape). */
@Composable
internal fun LassoOptionsContent(lasso: LassoSettings, onLasso: (LassoSettings) -> Unit, objects: Boolean) {
    Column(Modifier.testTag("lasso-options").padding(horizontal = 8.dp).width(IntrinsicSize.Max)) {
        for ((m, name) in listOf(LassoMode.FREE to "Свободное лассо", LassoMode.RECT to "Прямоугольник")) {
            EraserChoice("lasso-${m.name}", name, lasso.mode == m, null) { onLasso(lasso.copy(mode = m)) }
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text("Что выделять", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
        for (t in LassoTarget.entries) if (objects || t == LassoTarget.WRITING || t == LassoTarget.SHAPES) {
            val on = t in lasso.targets
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, role = Role.Checkbox) { onLasso(lasso.with(t, it)) }.testTag("lasso-target-${t.name}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(on, onCheckedChange = null)
                Text(t.label(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}

private fun EraserSize.label() = when (this) {
    EraserSize.S -> "Маленький"
    EraserSize.M -> "Средний"
    EraserSize.L -> "Большой"
}

/** Popup of the eraser (notes have no tape or pictures to erase). */
@Composable
private fun EraserOptions(eraser: EraserSettings, onEraser: (EraserSettings) -> Unit, onDismiss: () -> Unit) {
    AppMenu(expanded = true, onDismissRequest = onDismiss) { EraserOptionsContent(eraser, onEraser) }
}

/** How the eraser erases; on a page ([onClear]) also what, «Очистить страницу» and whether the tool before comes back. */
@Composable
internal fun EraserOptionsContent(eraser: EraserSettings, onEraser: (EraserSettings) -> Unit, objects: Boolean = false, onClear: (() -> Unit)? = null) {
    Column(Modifier.testTag("eraser-options").padding(horizontal = 8.dp).width(IntrinsicSize.Max)) {
        EraserMode.entries.forEach { m ->
            EraserChoice("eraser-${m.name}", m.label(), eraser.mode == m, null) { onEraser(eraser.copy(mode = m)) }
        }
        if (eraser.mode != EraserMode.AREA) {
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            EraserSize.entries.forEach { sz ->
                EraserChoice("eraser-size-${sz.name}", sz.label(), eraser.size == sz, sz.radiusDp) { onEraser(eraser.copy(size = sz)) }
            }
        }
        if (onClear == null) return@Column
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        EraserTarget.entries.filter { objects || it.takesInk }.forEach { t ->
            EraserChoice("eraser-target-${t.name}", t.label(), eraser.target == t, null) { onEraser(eraser.copy(target = t)) }
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(eraser.back, role = Role.Switch) { onEraser(eraser.copy(back = it)) }.testTag("eraser-back"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Стёр — прежний инструмент", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f, fill = false).padding(end = 12.dp))
            Switch(eraser.back, onCheckedChange = null)
        }
        TextButton(onClick = onClear, modifier = Modifier.heightIn(min = 48.dp).testTag("eraser-clear")) {
            Text(if (eraser.target == EraserTarget.INK) "Очистить страницу" else "Стереть на всей странице")
        }
    }
}

/** One radio row (at least 48 dp high); [radiusDp] draws the eraser circle of that size. */
@Composable
private fun EraserChoice(tag: String, label: String, selected: Boolean, radiusDp: Float?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp).weight(1f, fill = false))
        if (radiusDp != null) {
            Spacer(Modifier.width(12.dp))
            // the circle is drawn at half scale so the largest still fits next to the label
            Box(Modifier.size((radiusDp / 2).dp).border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Swatch(color: Int, selected: Boolean, description: String, tag: String, onLongClick: (() -> Unit)? = null, longLabel: String = "Убрать", onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).semantics { contentDescription = description; this.selected = selected }
            .combinedClickable(onLongClickLabel = longLabel.takeIf { onLongClick != null }, onLongClick = onLongClick, onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(30.dp).background(Color(color), CircleShape)
                .border(
                    if (selected) AppTheme.tokens.lines.focus + 1.dp else 1.dp,
                    if (selected) AppTheme.tokens.accent else MaterialTheme.colorScheme.outlineVariant,
                    CircleShape,
                ),
        )
    }
}

/**
 * The colours shared by the pen popup and the lasso's «Цвет…»: a palette of the user's choice (swatches tagged
 * `color-<index>`), «Свой цвет» ([onCustom]) and, where there is a page to take it from, the pipette. A long press on a
 * colour of an own palette takes it out.
 */
@Composable
fun ColorChoices(selected: Int?, onPick: (Int) -> Unit, onCustom: () -> Unit, onPipette: (() -> Unit)? = null) {
    val settings = LocalContext.current.graph.settings
    val own = settings.palettes
    val all = Palettes.BuiltIn + own
    val shown = settings.palette.coerceIn(0, all.lastIndex)
    val ownIndex = shown - Palettes.BuiltIn.size
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PaletteChoice(all, shown, onShow = { settings.palette = it }) {
            settings.palettes = Palettes.added(own, selected ?: ToolSelection.DEFAULT_INK)
            settings.palette = Palettes.BuiltIn.size + settings.palettes.lastIndex
        }
        val colors = all[shown].colors
        colors.indices.chunked(PALETTE_ROW).forEach { row ->
            Row {
                for (i in row) {
                    val name = if (shown == 0) COLOR_NAMES.getOrElse(i) { "" } else HexColor.format(colors[i])
                    Swatch(
                        colors[i], selected = selected == colors[i], description = "Цвет: $name", tag = "color-$i",
                        onLongClick = if (ownIndex < 0) null else ({ settings.palettes = Palettes.without(own, ownIndex, i) }),
                    ) { onPick(colors[i]) }
                }
            }
        }
        if (ownIndex >= 0 && selected != null && selected !in colors && colors.size < Palettes.MAX_COLORS) TextButton(
            onClick = { settings.palettes = Palettes.with(own, ownIndex, selected) }, modifier = Modifier.heightIn(min = 48.dp).testTag("palette-add"),
        ) { Text("Добавить текущий цвет в набор") }
        Row {
            TextButton(onClick = onCustom, modifier = Modifier.heightIn(min = 48.dp).testTag("color-custom")) { Text("Свой цвет") }
            if (onPipette != null) TextButton(onClick = onPipette, modifier = Modifier.heightIn(min = 48.dp).testTag("color-pipette")) {
                Icon(painterResource(R.drawable.ic_colorize), contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
                Text("Пипетка")
            }
        }
    }
}

private const val PALETTE_ROW = 4

@Composable
private fun PaletteChoice(all: List<ColorPalette>, shown: Int, onShow: (Int) -> Unit, onNew: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("palette")) {
            Text(all[shown].name)
            Icon(painterResource(R.drawable.ic_expand_more), contentDescription = "Выбрать набор цветов", modifier = Modifier.padding(start = 4.dp).size(20.dp))
        }
        AppMenu(expanded = open, onDismissRequest = { open = false }) {
            all.forEachIndexed { i, p ->
                DropdownMenuItem(
                    text = { Text(p.name) }, onClick = { open = false; onShow(i) }, modifier = Modifier.testTag("palette-$i"),
                    trailingIcon = if (i == shown) ({ Icon(painterResource(R.drawable.ic_check), contentDescription = "Выбран") }) else null,
                )
            }
            if (all.size < Palettes.BuiltIn.size + Palettes.MAX_OWN) DropdownMenuItem(
                text = { Text("Новый набор") }, onClick = { open = false; onNew() }, modifier = Modifier.testTag("palette-new"),
                leadingIcon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
            )
        }
    }
}

/** Picks a colour for the lasso selection: the shared colour row, «Свой цвет» opens [CustomColorDialog]. */
@Composable
fun ColorPickDialog(onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    var custom by remember { mutableStateOf(false) }
    if (!custom) AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Цвет") },
        text = { ColorChoices(null, onPick = onPick, onCustom = { custom = true }) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
    else CustomColorDialog(ToolSelection.DEFAULT_INK, onPick = { onPick(it or 0xFF000000.toInt()) }, onDismiss = onDismiss)
}

/** Hue, saturation and brightness, so any colour can be picked, grey and white too (saturation 0), or its HEX code (with alpha: its transparency). */
@Composable
fun CustomColorDialog(initial: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial, it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    val slid = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))
    // while null the sliders say; a code that cannot be read yet is kept as typed
    var hex by remember { mutableStateOf<String?>(null) }
    val typed = hex?.let(HexColor::parse)
    val color = typed ?: slid
    val slide = { change: () -> Unit -> hex = null; change() }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Свой цвет") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Box(
                    Modifier.fillMaxWidth().size(40.dp).background(Color(color), MaterialTheme.shapes.small)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small),
                )
                Text("Оттенок", style = MaterialTheme.typography.labelMedium)
                // at full saturation and brightness, so the rainbow stays readable for a grey or dark current colour
                val hueStops = remember { (0..6).map { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) } }
                GradientSlider(hue, { slide { hue = it } }, 0f..360f, hueStops, "Оттенок", "custom-hue")
                Text("Насыщенность", style = MaterialTheme.typography.labelMedium)
                val satStops = listOf(0f, 1f).map { Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, it, value.coerceAtLeast(0.5f)))) }
                GradientSlider(sat, { slide { sat = it } }, 0f..1f, satStops, "Насыщенность", "custom-saturation")
                Text("Яркость", style = MaterialTheme.typography.labelMedium)
                val valueStops = listOf(0f, 1f).map { Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, it))) }
                GradientSlider(value, { slide { value = it } }, 0f..1f, valueStops, "Яркость", "custom-value")
                OutlinedTextField(
                    value = hex ?: HexColor.format(color),
                    onValueChange = { text ->
                        hex = text.take(9)
                        HexColor.parse(text)?.let { c ->
                            val v = FloatArray(3).also { android.graphics.Color.colorToHSV(c, it) }
                            hue = v[0]; sat = v[1]; value = v[2]
                        }
                    },
                    label = { Text("HEX") }, singleLine = true, isError = hex != null && typed == null,
                    supportingText = { Text("#RRGGBB или #AARRGGBB с прозрачностью") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("custom-hex"),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onPick(color) }, enabled = hex == null || typed != null) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** A slider whose track shows the colours it selects. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun GradientSlider(
    value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, stops: List<Color>, description: String, tag: String,
) {
    Slider(
        value, onChange, valueRange = range,
        modifier = Modifier.semantics { contentDescription = description }.testTag(tag),
        track = {
            Box(
                Modifier.fillMaxWidth().height(14.dp)
                    .background(Brush.horizontalGradient(stops), CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
        },
    )
}
