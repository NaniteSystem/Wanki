package app.wanki.ui.toolbar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wanki.R
import app.wanki.data.Settings
import app.wanki.input.PenButton
import app.wanki.ui.common.AppDialog
import app.wanki.ui.common.ColorPickDialog
import app.wanki.ui.common.icon
import app.wanki.ui.common.label
import sh.calvin.reorderable.ReorderableColumn

private fun BarItem.label(): String = tool?.label() ?: when (this) {
    BarItem.UNDO -> "Отменить"
    BarItem.REDO -> "Повторить"
    BarItem.FAVORITES -> "Избранные перья"
    BarItem.ZOOM -> "Лупа письма"
    else -> "Быстрые цвета"
}

private fun BarItem.icon(): Int = tool?.icon() ?: when (this) {
    BarItem.UNDO -> R.drawable.ic_undo
    BarItem.REDO -> R.drawable.ic_redo
    BarItem.FAVORITES -> R.drawable.ic_star
    BarItem.ZOOM -> R.drawable.ic_zoom_in
    else -> R.drawable.ic_palette
}

private fun PenButton.label() = when (this) {
    PenButton.ERASER -> "Ластик"
    PenButton.LASSO -> "Лассо"
    PenButton.PREVIOUS -> "Прошлый инструмент"
    PenButton.UNDO -> "Отмена"
}

/** «Панель и перо»: what is on the floating toolbar and in which order, its side, the pen's double tap and button, the fingers, the screen. Applied at once. */
@Composable
fun EditorSettingsDialog(settings: Settings, onDismiss: () -> Unit) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Панель и перо") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()).testTag("editor-settings")) { EditorSettings(settings) } },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("editor-settings-done")) { Text("Готово") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorSettings(s: Settings) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Option("Двойной тап пером вызывает панель", "Панель появляется там, где перо дважды коснулось страницы; точки не остаются", s.penDoubleTap, "set-pen-double-tap") { s.penDoubleTap = it }
        Option("Зачеркнуть — стереть", "Быстрый зигзаг пером поверх написанного стирает то, что под ним", s.scratchOut, "set-scratch-out") { s.scratchOut = it }
        Option("Фигуры удержанием", "Нарисуйте и задержите перо — линия, стрелка, круг или многоугольник станут ровными", s.heldShapes, "set-held-shapes") { s.heldShapes = it }
        Option("Умный выделитель", "Выделитель поверх текста PDF ложится ровно по строкам", s.smartHighlight, "set-smart-highlight") { s.smartHighlight = it }
        Option("Закрепить текстовый инструмент", "Каждый тап инструментом «Текст» начинает новый блок; без этого после блока возвращается прежний инструмент", s.textPinned, "set-text-pinned") { s.textPinned = it }
        Option("Не гасить экран", "Пока открыта страница", s.keepScreenOn, "set-keep-screen-on") { s.keepScreenOn = it }
        Option("Писать пальцем", "Пока на экране не появилось перо; иначе палец только листает страницу", s.fingerWrites, "set-finger-writes") { s.fingerWrites = it }
        Option("Толщина следует за масштабом", "Линия одинаковой толщины на экране при любом увеличении", s.sizeOnScreen, "set-size-on-screen") { s.sizeOnScreen = it }
        Text("Кнопка стилуса, пока нажата", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (b in PenButton.entries) FilterChip(
                s.penButton == b, { s.penButton = b }, { Text(b.label()) }, modifier = Modifier.heightIn(min = 48.dp).testTag("set-pen-button-${b.name}"),
            )
        }
        Text(
            if (s.penButton == PenButton.UNDO) "Нажатие кнопки отменяет последнее действие" else "Отпустили кнопку — снова прежнее перо. Обратный конец стилуса всегда стирает",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Пишущая рука", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((left, name) in listOf(false to "Правая", true to "Левая")) FilterChip(
                s.leftHanded == left,
                {
                    // the bar goes to the side the hand does not cover
                    s.leftHanded = left
                    s.barSpot = BarSpot.forHand(left)
                },
                { Text(name) },
                modifier = Modifier.heightIn(min = 48.dp).testTag(if (left) "set-left-handed" else "set-right-handed"),
            )
        }
        Text(
            "Панель встаёт с другой стороны, а ладонь под пером не листает и не рисует",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Быстрые цвета", style = MaterialTheme.typography.labelLarge)
        QuickColorsEditor(s)
        Text("Инструменты на панели", style = MaterialTheme.typography.labelLarge)
        val config = s.barConfig
        ReorderableColumn(config.order, onSettle = { from, to -> s.barConfig = s.barConfig.move(from, to) }, modifier = Modifier.fillMaxWidth()) { _, item, _ ->
            key(item) {
                val shown = item !in config.hidden
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("bar-item-${item.name}"), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).heightIn(min = 48.dp)
                            .toggleable(shown, role = Role.Checkbox) { s.barConfig = s.barConfig.show(item, it) }
                            .testTag("bar-show-${item.name}"),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Checkbox(shown, onCheckedChange = null)
                        Icon(painterResource(item.icon()), contentDescription = null)
                        Text(item.label(), style = MaterialTheme.typography.bodyLarge)
                    }
                    IconButton(onClick = {}, modifier = Modifier.draggableHandle().testTag("bar-drag-${item.name}")) {
                        Icon(painterResource(R.drawable.ic_drag_indicator), contentDescription = "Переставить: ${item.label()}")
                    }
                }
            }
        }
        TextButton(
            onClick = { s.barConfig = BarConfig(); s.quickColors = QuickColors.Default; s.barSpot = BarSpot.Default },
            modifier = Modifier.heightIn(min = 48.dp).testTag("bar-reset"),
        ) { Text("Вернуть как было") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickColorsEditor(s: Settings) {
    var picking by remember { mutableStateOf<Int?>(null) }
    val colors = s.quickColors
    FlowRow(verticalArrangement = Arrangement.Center) {
        colors.forEachIndexed { i, c ->
            Box(
                Modifier.size(48.dp).clip(CircleShape).semantics { contentDescription = "Быстрый цвет ${i + 1}" }.clickable { picking = i }.testTag("quick-edit-$i"),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(30.dp).background(Color(c), CircleShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)) }
        }
        IconButton(onClick = { s.quickColors = QuickColors.fewer(colors) }, enabled = colors.size > QuickColors.MIN, modifier = Modifier.testTag("quick-fewer")) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = "Убрать последний цвет")
        }
        IconButton(onClick = { s.quickColors = QuickColors.more(colors) }, enabled = colors.size < QuickColors.MAX, modifier = Modifier.testTag("quick-more")) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = "Добавить цвет")
        }
    }
    picking?.let { i ->
        ColorPickDialog(onPick = { picking = null; s.quickColors = QuickColors.replace(s.quickColors, i, it) }, onDismiss = { picking = null })
    }
}

@Composable
private fun Option(title: String, subtitle: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange).testTag(tag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onCheckedChange = null)
    }
}
