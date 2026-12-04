package app.wanki.ui.notebooks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import app.wanki.R
import app.wanki.data.LessonSchedule
import app.wanki.data.LessonSlot
import app.wanki.data.SectionEntity
import app.wanki.ui.common.AppDialog
import app.wanki.ui.common.AppMenu
import java.time.DayOfWeek

/** One row of the timetable dialog, as typed. */
private class SlotRow(day: DayOfWeek, start: String, end: String, sectionId: String?) {
    var day by mutableStateOf(day)
    var start by mutableStateOf(start)
    var end by mutableStateOf(end)
    var sectionId by mutableStateOf(sectionId)
    val slot: LessonSlot? get() = LessonSchedule.parseSlot(day, start, end, sectionId)
}

/**
 * «Расписание пар» of a subject: weekly lessons (day, start, end, the section «Начать пару» writes to; «Лекции» by default).
 * 5 minutes before each one comes «Начать пару: <предмет>». Saving an empty list removes the timetable.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScheduleDialog(
    stored: List<LessonSlot>,
    sections: List<SectionEntity>,
    onDismiss: () -> Unit,
    onSave: (List<LessonSlot>) -> Unit,
) {
    val rows = remember {
        mutableStateListOf<SlotRow>().apply {
            stored.forEach { add(SlotRow(it.day, LessonSchedule.time(it.start), LessonSchedule.time(it.end), it.sectionId)) }
        }
    }
    val valid = rows.all { it.slot != null }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Расписание пар") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "За ${LessonSchedule.LEAD_MINUTES} минут до начала придёт уведомление «Начать пару»; оно откроет новую запись.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                rows.forEachIndexed { i, row ->
                    if (i > 0) HorizontalDivider()
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DayOfWeek.entries.forEach { d ->
                            FilterChip(row.day == d, { row.day = d }, { Text(LessonSchedule.dayShort(d)) }, modifier = Modifier.testTag("slot-$i-day-${d.value}"))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val startBad = LessonSchedule.parseTime(row.start) == null
                        OutlinedTextField(
                            row.start, { row.start = it }, label = { Text("Начало") }, singleLine = true, isError = startBad,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(104.dp).testTag("slot-$i-start"),
                        )
                        OutlinedTextField(
                            row.end, { row.end = it }, label = { Text("Конец") }, singleLine = true, isError = !startBad && row.slot == null,
                            placeholder = { Text("+${LessonSchedule.DEFAULT_LENGTH} мин") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(104.dp).testTag("slot-$i-end"),
                        )
                        IconButton(onClick = { rows.removeAt(i) }, modifier = Modifier.testTag("slot-$i-delete")) {
                            Icon(painterResource(R.drawable.ic_delete), contentDescription = "Убрать пару")
                        }
                    }
                    SectionChoice(row.sectionId, sections, Modifier.testTag("slot-$i-section")) { row.sectionId = it }
                }
                TextButton(
                    onClick = {
                        // the next lesson is usually on another day at the same time
                        val last = rows.lastOrNull()
                        rows += if (last == null) SlotRow(DayOfWeek.MONDAY, "09:00", "10:30", null)
                        else SlotRow(last.day.plus(1), last.start, last.end, last.sectionId)
                    },
                    modifier = Modifier.testTag("slot-add"),
                ) { Text("+ Пара") }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(rows.mapNotNull { it.slot }) }, enabled = valid, modifier = Modifier.testTag("schedule-save")) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** The section a lesson goes to: «Лекции» (or the first) unless one is chosen. */
@Composable
private fun SectionChoice(sectionId: String?, sections: List<SectionEntity>, modifier: Modifier, onChoose: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = sections.firstOrNull { it.id == sectionId }
    TextButton(onClick = { open = true }, modifier = modifier) {
        Text("Раздел: " + (current?.title ?: "как «Начать пару»"))
        AppMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Как «Начать пару»") }, onClick = { open = false; onChoose(null) })
            sections.forEach { s -> DropdownMenuItem(text = { Text(s.title) }, onClick = { open = false; onChoose(s.id) }) }
        }
    }
}
